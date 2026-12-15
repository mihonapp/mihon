package mihon.data.lansync

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import mihon.data.remote.RemoteStorage
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-Kotlin `relay-storage/1` encrypted NAS journal carrier
 * (`docs/protocol/capabilities/relay-storage-1.md`).
 *
 * Uses `SHA-256("tachimana-relay-storage-v1:" + linkKey)` + AES-256-GCM (`TMS1` envelope)
 * with AAD `"<profileId>/<deviceId>"`, verified against the shared golden vectors in
 * `docs/protocol/vectors/relay-storage-1/`. Zero Android framework imports.
 */
object RelayCrypto {

    val MAGIC: ByteArray = byteArrayOf('T'.code.toByte(), 'M'.code.toByte(), 'S'.code.toByte(), '1'.code.toByte())
    const val NONCE_LEN: Int = 12
    private const val GCM_TAG_BITS: Int = 128
    private const val KEY_DOMAIN_PREFIX: String = "tachimana-relay-storage-v1:"

    private val secureRandom = SecureRandom()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** Derives the 32-byte AES-256-GCM relay key from a shared `X-Link-Key`. */
    fun deriveKey(linkKey: String): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(KEY_DOMAIN_PREFIX.toByteArray(Charsets.UTF_8))
        md.update(linkKey.toByteArray(Charsets.UTF_8))
        return md.digest()
    }

    fun aadFor(profileId: String, deviceId: String): String = "$profileId/$deviceId"

    fun segmentFilename(fromSeq: Long, toSeq: Long): String =
        "seg-${fromSeq.toString().padStart(12, '0')}-${toSeq.toString().padStart(12, '0')}.enc"

    fun parseSegmentFilename(name: String): Pair<Long, Long>? {
        if (!name.startsWith("seg-") || !name.endsWith(".enc")) return null
        val stem = name.removePrefix("seg-").removeSuffix(".enc")
        val parts = stem.split('-')
        if (parts.size != 2) return null
        val from = parts[0].toLongOrNull() ?: return null
        val to = parts[1].toLongOrNull() ?: return null
        return if (from >= 0L && to >= from) from to to else null
    }

    fun peerDirSegments(profileId: String, deviceId: String): List<String> =
        listOf(".tachimana", "sync", profileId, deviceId)

    /** Seals [plaintext] with an explicit 12-byte [nonce] (used by deterministic golden vectors). */
    fun sealBytesWithNonce(
        linkKey: String,
        profileId: String,
        deviceId: String,
        nonce: ByteArray,
        plaintext: ByteArray,
    ): ByteArray {
        require(nonce.size == NONCE_LEN) { "Nonce must be $NONCE_LEN bytes" }
        val keySpec = SecretKeySpec(deriveKey(linkKey), "AES")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, nonce))
        cipher.updateAAD(aadFor(profileId, deviceId).toByteArray(Charsets.UTF_8))
        val ciphertext = cipher.doFinal(plaintext)

        val out = ByteArray(MAGIC.size + NONCE_LEN + ciphertext.size)
        MAGIC.copyInto(out, 0)
        nonce.copyInto(out, MAGIC.size)
        ciphertext.copyInto(out, MAGIC.size + NONCE_LEN)
        return out
    }

    /** Unseals a `TMS1` binary envelope and verifies AAD matches `(profileId, deviceId)`. */
    fun unsealBytes(
        linkKey: String,
        profileId: String,
        deviceId: String,
        envelope: ByteArray,
    ): Result<ByteArray> = runCatching {
        val minLen = MAGIC.size + NONCE_LEN + 16
        if (envelope.size < minLen) throw IOException("Relay segment is too short")
        for (i in MAGIC.indices) {
            if (envelope[i] != MAGIC[i]) throw IOException("Relay segment missing TMS1 magic")
        }
        val nonce = envelope.copyOfRange(4, 16)
        val ciphertext = envelope.copyOfRange(16, envelope.size)
        val keySpec = SecretKeySpec(deriveKey(linkKey), "AES")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, nonce))
        cipher.updateAAD(aadFor(profileId, deviceId).toByteArray(Charsets.UTF_8))
        cipher.doFinal(ciphertext)
    }

    fun sealSegment(linkKey: String, segment: RelaySegment): ByteArray {
        val nonce = ByteArray(NONCE_LEN).also { secureRandom.nextBytes(it) }
        val plaintext = json.encodeToString(segment).toByteArray(Charsets.UTF_8)
        return sealBytesWithNonce(linkKey, segment.profileId, segment.deviceId, nonce, plaintext)
    }

    fun unsealSegment(
        linkKey: String,
        profileId: String,
        deviceId: String,
        envelope: ByteArray,
    ): Result<RelaySegment> = runCatching {
        val plain = unsealBytes(linkKey, profileId, deviceId, envelope).getOrThrow()
        val seg = json.decodeFromString<RelaySegment>(String(plain, Charsets.UTF_8))
        if (seg.version != 1) throw IOException("Unsupported relay segment version ${seg.version}")
        if (seg.profileId != profileId || seg.deviceId != deviceId) {
            throw IOException("Relay segment identity mismatch")
        }
        seg
    }
}

@Serializable
data class RelayEntry(
    val changeId: String,
    val deviceId: String,
    val at: Long,
    val seq: Long = 0L,
    val kind: String,
    val target: JsonElement,
    val value: JsonElement,
)

@Serializable
data class RelaySegment(
    val version: Int = 1,
    val profileId: String,
    val deviceId: String,
    val fromSeq: Long,
    val toSeq: Long,
    val writtenAt: Long,
    val entries: List<RelayEntry>,
)

data class RelayPullResult(
    val segmentsRead: Int,
    val entries: List<RelayEntry>,
    val newCursor: Long,
)

/**
 * Stateless async relay carrier over any [RemoteStorage] (WebDAV or future `tachimana-server`).
 */
class RelayCarrier(private val storage: RemoteStorage) {

    /**
     * Seals and uploads [entries] into `.tachimana/sync/<profileId>/<myDeviceId>/seg-<from>-<to>.enc`.
     * Returns the new `lastPushedSeq` on success.
     */
    fun pushSegment(
        profileId: String,
        myDeviceId: String,
        linkKey: String,
        entries: List<RelayEntry>,
        writtenAt: Long = System.currentTimeMillis(),
        afterSeq: Long = 0L,
    ): Result<Long> = runCatching {
        require(linkKey.isNotEmpty()) { "relay linkKey must not be empty" }
        require(profileId.isNotEmpty() && !profileId.contains('/') && !profileId.contains('\\')) { "invalid profileId" }
        require(myDeviceId.isNotEmpty() && !myDeviceId.contains('/') && !myDeviceId.contains('\\')) { "invalid deviceId" }
        if (entries.isEmpty()) return@runCatching afterSeq
        val fromSeq = entries.minOf { it.seq }
        val toSeq = entries.maxOf { it.seq }
        val seg = RelaySegment(
            version = 1,
            profileId = profileId,
            deviceId = myDeviceId,
            fromSeq = fromSeq,
            toSeq = toSeq,
            writtenAt = writtenAt,
            entries = entries,
        )
        val sealed = RelayCrypto.sealSegment(linkKey, seg)
        val path = RelayCrypto.peerDirSegments(profileId, myDeviceId) + RelayCrypto.segmentFilename(fromSeq, toSeq)
        storage.put(path, sealed.size.toLong()) { ByteArrayInputStream(sealed) }.getOrThrow()
        toSeq
    }

    /**
     * Lists `.tachimana/sync/<profileId>/<peerDeviceId>/`, downloads segments with `toSeq > cursor`,
     * decrypts and verifies each one, and returns the ordered entries plus the advanced cursor.
     */
    fun pullFromPeer(
        profileId: String,
        peerDeviceId: String,
        linkKey: String,
        cursor: Long,
        tempDir: File,
    ): Result<RelayPullResult> = runCatching {
        require(linkKey.isNotEmpty()) { "relay linkKey must not be empty" }
        require(profileId.isNotEmpty() && !profileId.contains('/') && !profileId.contains('\\')) { "invalid profileId" }
        require(peerDeviceId.isNotEmpty() && !peerDeviceId.contains('/') && !peerDeviceId.contains('\\')) { "invalid peerDeviceId" }
        val dirSegs = RelayCrypto.peerDirSegments(profileId, peerDeviceId)
        val listing = storage.list(dirSegs) ?: throw IOException("Could not list relay directory")
        val pending = listing
            .asSequence()
            .filter { !it.isDirectory }
            .mapNotNull { entry ->
                val bounds = RelayCrypto.parseSegmentFilename(entry.name) ?: return@mapNotNull null
                if (bounds.second > cursor) Triple(bounds.first, bounds.second, entry.name) else null
            }
            .sortedWith(compareBy({ it.first }, { it.second }))
            .toList()

        tempDir.mkdirs()
        val collected = mutableListOf<RelayEntry>()
        var nextCursor = cursor
        var segmentsRead = 0
        for ((fromSeq, toSeq, name) in pending) {
            val tmp = File(tempDir, name)
            try {
                val remoteSize = storage.sizeOf(dirSegs + name)
                if (remoteSize != null && remoteSize > MAX_SEGMENT_BYTES) {
                    throw IOException("Relay segment $name exceeds $MAX_SEGMENT_BYTES bytes ($remoteSize)")
                }
                storage.get(dirSegs + name, tmp).getOrThrow()
                if (tmp.length() > MAX_SEGMENT_BYTES) {
                    throw IOException("Relay segment $name exceeds $MAX_SEGMENT_BYTES bytes (${tmp.length()})")
                }
                val seg = RelayCrypto.unsealSegment(linkKey, profileId, peerDeviceId, tmp.readBytes()).getOrThrow()
                if (seg.fromSeq != fromSeq || seg.toSeq != toSeq) {
                    throw IOException(
                        "Relay segment sequence mismatch: filename $fromSeq..$toSeq != payload ${seg.fromSeq}..${seg.toSeq}",
                    )
                }
                collected += seg.entries
                nextCursor = maxOf(nextCursor, seg.toSeq)
                segmentsRead++
            } finally {
                tmp.delete()
            }
        }
        RelayPullResult(segmentsRead = segmentsRead, entries = collected, newCursor = nextCursor)
    }

    companion object {
        const val MAX_SEGMENT_BYTES = 32L * 1024L * 1024L
    }
}
