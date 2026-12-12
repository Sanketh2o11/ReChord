package com.music.bitchord

import com.music.bitchord.data.stats.Backup
import com.music.bitchord.data.stats.BackupRestoreTransaction
import com.music.bitchord.data.stats.BackupValidation
import com.music.bitchord.data.stats.DirectoryRestoreStage
import com.music.bitchord.data.stats.StoredBucket
import com.music.bitchord.data.stats.TrackEntry
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class BackupRestoreTest {

    @Test
    fun `rejects a backup missing required root fields`() {
        val incomplete = """
            {"app":"bitchord","version":1,"versionName":"1.0","exportedAt":"2026-01-01T00:00:00Z","listening":[]}
        """.trimIndent()

        assertThrows(IllegalArgumentException::class.java) {
            BackupValidation.decode(incomplete.byteInputStream())
        }
    }

    @Test
    fun `rejects unknown and malformed preference types`() {
        val invalidValues = listOf(
            """{"type":"mystery","value":"x"}""",
            """{"type":"int","value":"not-an-int"}""",
            """{"type":"bool","value":"yes"}""",
            """{"type":"float","value":"NaN"}""",
            """{"type":"int","value":7}""",
            """{"type":"stringSet","value":"one"}""",
        )

        invalidValues.forEach { rawValue ->
            val backup = """
                {"app":"bitchord","version":1,"versionName":"1.0","exportedAt":"2026-01-01T00:00:00Z","settings":{"sample":$rawValue},"listening":[]}
            """.trimIndent()
            assertThrows(IllegalArgumentException::class.java) {
                BackupValidation.decode(backup.byteInputStream())
            }
        }
    }

    @Test
    fun `rejects invalid listening months and duplicate buckets`() {
        val invalidMonth = backupWithListening("""[{"month":"2026-13"}]""")
        val duplicateMonths = backupWithListening("""[{"month":"2026-01"},{"month":"2026-01"}]""")

        assertThrows(IllegalArgumentException::class.java) {
            BackupValidation.decode(invalidMonth.byteInputStream())
        }
        assertThrows(IllegalArgumentException::class.java) {
            BackupValidation.decode(duplicateMonths.byteInputStream())
        }
    }

    @Test
    fun `accepts a complete exporter-shaped backup without changing typed values`() {
        val original = Backup.BackupFile(
            versionName = "1.0.0",
            exportedAt = "2026-01-01T00:00:00Z",
            settings = mapOf(
                "enabled" to Backup.PrefValue("bool", "true"),
                "speed" to Backup.PrefValue("float", "0.75"),
                "count" to Backup.PrefValue("int", "4"),
                "total" to Backup.PrefValue("long", "9000000000"),
                "label" to Backup.PrefValue("string", "local value"),
                "history" to Backup.PrefValue("stringSet", values = listOf("one", "two")),
            ),
            listening = listOf(
                StoredBucket(
                    month = "2025-12",
                    tracks = listOf(TrackEntry(id = "track-1", ms = 60_000, plays = 1)),
                ),
            ),
        )
        val exportedJson = Json { encodeDefaults = true }
            .encodeToString(Backup.BackupFile.serializer(), original)

        val decoded = BackupValidation.decode(exportedJson.byteInputStream())

        assertEquals(original, decoded)
        assertEquals(true, decoded.settings.getValue("enabled").decoded())
        assertEquals(0.75f, decoded.settings.getValue("speed").decoded())
        assertEquals(setOf("one", "two"), decoded.settings.getValue("history").decoded())
    }

    @Test
    fun `rolls history and settings back when settings restore fails`() {
        val root = Files.createTempDirectory("backup-restore-test").toFile()
        try {
            val target = File(root, "listening").apply { mkdirs() }
            File(target, "old.json").writeText("old history")
            val staged = File(root, "listening-stage").apply { mkdirs() }
            File(staged, "new.json").writeText("new history")
            val history = DirectoryRestoreStage(target, staged)
            var settings = "old settings"

            val failure = assertThrows(IllegalStateException::class.java) {
                BackupRestoreTransaction.execute(
                    history = history,
                    applySettings = {
                        settings = "new settings"
                        error("settings persistence failed")
                    },
                    rollbackSettings = { settings = "old settings" },
                )
            }

            assertEquals("settings persistence failed", failure.message)
            assertEquals("old settings", settings)
            assertEquals("old history", File(target, "old.json").readText())
            assertFalse(File(target, "new.json").exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `discards staged restore when listening changes before commit`() {
        val root = Files.createTempDirectory("backup-restore-test").toFile()
        try {
            val target = File(root, "listening").apply { mkdirs() }
            File(target, "old.json").writeText("old history")
            val staged = File(root, "listening-stage").apply { mkdirs() }
            File(staged, "new.json").writeText("new history")
            var revision = 4L
            val expectedRevision = revision
            var settings = "old settings"

            val failure = assertThrows(IllegalStateException::class.java) {
                BackupRestoreTransaction.execute(
                    history = DirectoryRestoreStage(target, staged),
                    applySettings = { settings = "new settings" },
                    rollbackSettings = { settings = "old settings" },
                    beforeApply = {
                        revision++ // A record arrives after staging but before the swap.
                        BackupRestoreTransaction.ensureRevisionUnchanged(expectedRevision, revision)
                    },
                )
            }

            assertEquals(BackupRestoreTransaction.RETRY_MESSAGE, failure.message)
            assertEquals("old settings", settings)
            assertEquals("old history", File(target, "old.json").readText())
            assertFalse(File(target, "new.json").exists())
            assertFalse(staged.exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `commits staged history when settings restore succeeds`() {
        val root = Files.createTempDirectory("backup-restore-test").toFile()
        try {
            val target = File(root, "listening").apply { mkdirs() }
            File(target, "old.json").writeText("old history")
            val staged = File(root, "listening-stage").apply { mkdirs() }
            File(staged, "new.json").writeText("new history")
            val history = DirectoryRestoreStage(target, staged)
            var settings = "old settings"

            BackupRestoreTransaction.execute(
                history = history,
                applySettings = { settings = "new settings" },
                rollbackSettings = { settings = "old settings" },
            )

            assertEquals("new settings", settings)
            assertTrue(File(target, "new.json").exists())
            assertFalse(File(target, "old.json").exists())
        } finally {
            root.deleteRecursively()
        }
    }

    private fun backupWithListening(listening: String): String = """
        {"app":"bitchord","version":1,"versionName":"1.0","exportedAt":"2026-01-01T00:00:00Z","settings":{},"listening":$listening}
    """.trimIndent()
}
