package mihon.sync

import eu.kanade.tachiyomi.data.backup.models.BackupManga
import eu.kanade.tachiyomi.data.backup.models.BackupTracking
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import mihon.sync.drive.DriveFile
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode

@Execution(ExecutionMode.CONCURRENT)
class SyncShardStateTest {

    private val hello = "5d41402abc4b2a76b9719d911017c592"
    private val world = "7d793037a0760186574b0282f2f435e7"

    private val known = SyncShardState(fileId = "shard", remoteVersion = "12", remoteMd5 = hello)

    @Test
    fun `a version bumped with the content unchanged is not a change`() {
        known.matches(DriveFile(id = "shard", version = "13", md5Checksum = hello)) shouldBe true
    }

    @Test
    fun `new content is a change`() {
        known.matches(DriveFile(id = "shard", version = "13", md5Checksum = world)) shouldBe false
    }

    @Test
    fun `without a checksum the version decides`() {
        val legacy = known.copy(remoteMd5 = "")
        legacy.matches(DriveFile(id = "shard", version = "12")) shouldBe true
        legacy.matches(DriveFile(id = "shard", version = "13", md5Checksum = hello)) shouldBe false
    }

    @Test
    fun `the checksum is the one Drive reports`() {
        SyncCodec(ProtoBuf).md5("hello".toByteArray()) shouldBe hello
    }

    @Test
    fun `a state written before choices were recorded still reads`() {
        val state = Json.decodeFromString<SyncShardState>("""{"fileId":"shard","remoteVersion":"12","format":3}""")
        state.choices shouldBe null
    }

    @Test
    fun `the choices of an entry survive being stored`() {
        val entry = BackupManga(
            source = 1L,
            url = "/a",
            viewer_flags = 3,
            chapterFlags = 2,
            notes = "Reread",
            categories = listOf(1L shl 41),
            excludedScanlators = listOf("Group"),
            tracking = listOf(BackupTracking(syncId = 2, libraryId = 0, mediaId = 7)),
        )
        val state = known.copy(choices = SyncShardChoices.of(entry))

        Json.decodeFromString<SyncShardState>(Json.encodeToString(state)) shouldBe state
        state.choices?.trackers shouldBe mapOf(2L to 7L)
    }
}
