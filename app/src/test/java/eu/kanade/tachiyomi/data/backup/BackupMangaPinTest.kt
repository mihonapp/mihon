package eu.kanade.tachiyomi.data.backup

import eu.kanade.tachiyomi.data.backup.models.BackupManga
import io.kotest.matchers.shouldBe
import kotlinx.serialization.protobuf.ProtoBuf
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode

@Execution(ExecutionMode.CONCURRENT)
class BackupMangaPinTest {

    private val parser = ProtoBuf

    @Test
    fun `backup keeps a pinned library entry pinned`() {
        val backupManga = BackupManga(
            source = 1L,
            url = "/manga/1",
            title = "Pinned",
            pinned = true,
        )

        val restored = parser.decodeFromByteArray(
            BackupManga.serializer(),
            parser.encodeToByteArray(BackupManga.serializer(), backupManga),
        )

        restored.pinned shouldBe true
        restored.getMangaImpl().pinned shouldBe true
    }

    @Test
    fun `backup without a pin field restores as unpinned`() {
        val restored = BackupManga(
            source = 1L,
            url = "/manga/1",
            title = "Old backup",
        )

        restored.pinned shouldBe false
        restored.getMangaImpl().pinned shouldBe false
    }
}
