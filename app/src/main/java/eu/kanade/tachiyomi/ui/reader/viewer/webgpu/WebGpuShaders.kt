package eu.kanade.tachiyomi.ui.reader.viewer.webgpu

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import ca.mpreg.webgpuviewer.renderer.ImageFilterWgsl
import ca.mpreg.webgpuviewer.renderer.Sampler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.util.UUID

/**
 * A user's shader: [file] in [WebGpuShaders.dir], shown as [name], with [values] for the `//!PARAM`s
 * the user moved off their defaults.
 */
data class WebGpuShader(val file: String, val name: String, val values: Map<String, Float> = emptyMap())

/** Picked shaders are copied in, so they outlive the picker's URI permission. */
object WebGpuShaders {
    private const val MAX_BYTES = 1 shl 20

    /** What [import] names files; anything else in a preference is not ours to read or delete. */
    private val FILE = Regex("""[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.wgsl""")

    /** Held while files and the preferences naming them change together. */
    private val lock = Any()

    private fun dir(context: Context) = File(context.filesDir, "webgpu_shaders")

    // Param names are WGSL identifiers, so `=` and `;` can't occur in them.
    fun serialize(shaders: List<WebGpuShader>): String = shaders.joinToString("\n") { shader ->
        val values = shader.values.entries.joinToString(";") { "${it.key}=${it.value}" }
        if (values.isEmpty()) "${shader.file}\t${shader.name}" else "${shader.file}\t${shader.name}\t$values"
    }

    fun deserialize(text: String): List<WebGpuShader> = text.lineSequence()
        .mapNotNull { line ->
            val fields = line.split('\t', limit = 3)
            if (fields.size < 2 || !FILE.matches(fields[0])) return@mapNotNull null
            val values = fields.getOrNull(2).orEmpty().split(';').mapNotNull { entry ->
                val (name, value) = entry.split('=', limit = 2).takeIf { it.size == 2 && it[0].isNotEmpty() }
                    ?: return@mapNotNull null
                value.toFloatOrNull()?.let { name to it }
            }.toMap()
            WebGpuShader(fields[0], fields[1], values)
        }
        .distinctBy { it.file }
        .toList()

    /** Sets [shader]'s [param] in [pref]; null goes back to the default. */
    fun setValue(pref: Preference<List<WebGpuShader>>, shader: WebGpuShader, param: String, value: Float?) {
        synchronized(lock) {
            pref.set(
                pref.get().map {
                    if (it.file != shader.file) {
                        it
                    } else {
                        it.copy(values = if (value == null) it.values - param else it.values + (param to value))
                    }
                },
            )
        }
    }

    fun applyValues(filter: ImageFilterWgsl, shader: WebGpuShader) {
        for (param in filter.params) {
            val value = shader.values[param.name] ?: param.default
            if (filter[param.name] == value) continue
            try {
                filter[param.name] = value
            } catch (e: IllegalArgumentException) {
                logcat(LogPriority.WARN, e) { "${shader.name} ${param.name}" }
            }
        }
    }

    /**
     * Copies [uri] in and appends it to [pref]; with [sampler], replaces what [pref] holds. Throws
     * [IllegalArgumentException], with the reason, if this device can't run it.
     */
    suspend fun import(
        context: Context,
        uri: Uri,
        pref: Preference<List<WebGpuShader>>,
        sampler: Boolean = false,
    ) =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            } ?: uri.lastPathSegment ?: "shader"
            val source = resolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(MAX_BYTES + 1)
                var size = 0
                while (size < buffer.size) {
                    val read = input.read(buffer, size, buffer.size - size)
                    if (read < 0) break
                    size += read
                }
                require(size <= MAX_BYTES) { "$name is over ${MAX_BYTES shr 20} MB" }
                buffer.decodeToString(0, size)
            } ?: throw IllegalArgumentException("cannot open $name")
            if (sampler) Sampler(source, name).validate() else ImageFilterWgsl(source, name).validate()

            val shader = WebGpuShader("${UUID.randomUUID()}.wgsl", name.replace(Regex("""[\t\r\n]"""), " "))
            // Past validation, the copy and its entry land together or not at all.
            withContext(NonCancellable) {
                synchronized(lock) {
                    val dir = dir(context).apply { mkdirs() }
                    val file = File(dir, shader.file)
                    val replaced = if (sampler) pref.get() else emptyList()
                    try {
                        file.writeText(source)
                        pref.set(if (sampler) listOf(shader) else pref.get() + shader)
                    } catch (e: Exception) {
                        file.delete()
                        throw e
                    }
                    replaced.forEach { File(dir, it.file).delete() }
                }
            }
        }

    fun remove(context: Context, pref: Preference<List<WebGpuShader>>, shader: WebGpuShader) {
        synchronized(lock) {
            pref.set(pref.get().filter { it.file != shader.file })
            File(dir(context), shader.file).delete()
        }
    }

    /**
     * Deletes copies neither of [prefs] names, and entries whose copy is gone - left by a restored
     * backup, or a crash between the two.
     */
    suspend fun prune(context: Context, prefs: List<Preference<List<WebGpuShader>>>) =
        withContext(Dispatchers.IO) {
            synchronized(lock) {
                val dir = dir(context)
                val present = dir.list()?.toSet().orEmpty()
                val named = HashSet<String>()
                for (pref in prefs) {
                    val shaders = pref.get()
                    val kept = shaders.filter { it.file in present }
                    if (kept.size != shaders.size) pref.set(kept)
                    kept.mapTo(named) { it.file }
                }
                for (file in present) {
                    if (file !in named) File(dir, file).delete()
                }
            }
        }

    /** Throws if the file is gone or no longer parses. */
    fun load(context: Context, shader: WebGpuShader): ImageFilterWgsl =
        ImageFilterWgsl(File(dir(context), shader.file).readText(), shader.name).also { applyValues(it, shader) }

    /** At its defaults: see [applyValues]. */
    fun loadSampler(context: Context, shader: WebGpuShader): Sampler =
        Sampler(File(dir(context), shader.file).readText(), shader.name)

    /** [sampler], at its defaults, with [shader]'s values. */
    fun applyValues(sampler: Sampler, shader: WebGpuShader): Sampler {
        val names = sampler.params.mapTo(HashSet()) { it.name }
        return try {
            sampler.with(shader.values.filterKeys { it in names })
        } catch (e: IllegalArgumentException) {
            logcat(LogPriority.WARN, e) { shader.name }
            sampler
        }
    }

    // Touches no GPU state.
    suspend fun params(context: Context, shader: WebGpuShader, sampler: Boolean = false): List<ImageFilterWgsl.Param> =
        withContext(Dispatchers.IO) {
            try {
                val source = File(dir(context), shader.file).readText()
                if (sampler) Sampler(source, shader.name).params else ImageFilterWgsl(source, shader.name).params
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { shader.name }
                emptyList()
            }
        }
}
