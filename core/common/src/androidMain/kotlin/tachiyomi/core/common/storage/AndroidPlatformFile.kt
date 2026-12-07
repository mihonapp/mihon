package tachiyomi.core.common.storage

import android.content.Context
import androidx.core.net.toUri
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import okio.Sink
import okio.Source
import okio.sink
import okio.source
import java.io.FileOutputStream

class AndroidPlatformFile(
    val uniFile: UniFile,
    val context: Context,
) : PlatformFile {

    override val name: String?
        get() = uniFile.name

    override val uriString: String
        get() = uniFile.uri.toString()

    override val isDirectory: Boolean
        get() = uniFile.isDirectory

    override val isFile: Boolean
        get() = uniFile.isFile

    override fun exists(): Boolean = uniFile.exists()

    override fun listFiles(): List<PlatformFile> =
        uniFile.listFiles().orEmpty().map { AndroidPlatformFile(it, context) }

    override fun findFile(name: String): PlatformFile? =
        uniFile.findFile(name)?.let { AndroidPlatformFile(it, context) }

    override fun createDirectory(name: String): PlatformFile? =
        uniFile.createDirectory(name)?.let { AndroidPlatformFile(it, context) }

    override fun createFile(name: String): PlatformFile? =
        uniFile.createFile(name)?.let { AndroidPlatformFile(it, context) }

    override fun delete(): Boolean = uniFile.delete()

    override fun renameTo(name: String): Boolean = uniFile.renameTo(name)

    override fun openSource(): Source = uniFile.openInputStream().source()

    override fun openSink(): Sink = uniFile.openOutputStream()
        .also { (it as? FileOutputStream)?.channel?.truncate(0) }
        .sink()

    override fun lastModified(): Long = uniFile.lastModified()
}

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class AndroidPlatformFileFactory(
    private val context: Context,
) : PlatformFileFactory {

    override fun fromUri(uri: String): PlatformFile? =
        UniFile.fromUri(context, uri.toUri())?.let { AndroidPlatformFile(it, context) }
}

fun PlatformFile.asUniFile(): UniFile =
    (this as? AndroidPlatformFile)?.uniFile
        ?: error("Expected AndroidPlatformFile, got ${this::class.simpleName}")

fun UniFile.asPlatformFile(context: Context): PlatformFile = AndroidPlatformFile(this, context)
