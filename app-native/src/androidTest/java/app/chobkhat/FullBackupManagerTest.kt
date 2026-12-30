package app.chobkhat

import app.chobkhat.data.local.DatabaseProvider
import app.chobkhat.data.local.FullBackupManager
import app.chobkhat.goals.data.GoalsDatabase
import app.chobkhat.vehicles.VehicleDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FullBackupManagerTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun fullBackupInspectAndRestoreRoundTripPrivateFilesAndAllDatabases() {
        val app = context.applicationContext

        // Force creation/opening of every Room database before the backup.
        DatabaseProvider.get(app).openHelper.writableDatabase
        GoalsDatabase.get(app).openHelper.writableDatabase
        VehicleDatabase.get(app).openHelper.writableDatabase

        val marker = File(app.filesDir, "backup-instrumentation/round-trip.txt")
        assertTrue(marker.parentFile?.mkdirs() == true || marker.parentFile?.isDirectory == true)
        marker.writeText("before-backup", Charsets.UTF_8)

        val archive = File(app.cacheDir, "full-backup-round-trip-test.zip")
        archive.delete()
        try {
            val created = FullBackupManager.create(app, archive)
            assertTrue(archive.isFile)
            assertTrue(archive.length() > 0L)
            assertTrue(created.mainDatabaseBytes > 0L)
            assertTrue(created.goalsDatabaseBytes > 0L)

            val inspected = FullBackupManager.inspect(app, archive)
            assertEquals(created.createdAt, inspected.createdAt)
            assertTrue(inspected.fileCount >= 4)

            marker.writeText("mutated-after-backup", Charsets.UTF_8)
            val restored = FullBackupManager.restore(app, archive)
            assertEquals(created.createdAt, restored.createdAt)
            assertEquals("before-backup", marker.readText(Charsets.UTF_8))

            // The restore closes Room pools; reopening them verifies the installed files.
            assertTrue(DatabaseProvider.get(app).openHelper.writableDatabase.isOpen)
            assertTrue(GoalsDatabase.get(app).openHelper.writableDatabase.isOpen)
            assertTrue(VehicleDatabase.get(app).openHelper.writableDatabase.isOpen)
        } finally {
            archive.delete()
            marker.delete()
        }
    }

    @Test
    fun inspectRejectsCorruptArchiveWithoutChangingAppFiles() {
        val app = context.applicationContext
        val marker = File(app.filesDir, "backup-corruption-test.txt")
        marker.writeText("must-survive", Charsets.UTF_8)
        val corrupt = File(app.cacheDir, "corrupt-full-backup-test.zip")
        try {
            corrupt.writeBytes(byteArrayOf(0x43, 0x48, 0x4F, 0x42, 0x4B, 0x48, 0x41, 0x54))
            var rejected = false
            try {
                FullBackupManager.inspect(app, corrupt)
            } catch (_: Exception) {
                rejected = true
            }
            assertTrue("Corrupt archive must be rejected", rejected)
            assertEquals("must-survive", marker.readText(Charsets.UTF_8))
        } finally {
            marker.delete()
            corrupt.delete()
        }
    }
}
