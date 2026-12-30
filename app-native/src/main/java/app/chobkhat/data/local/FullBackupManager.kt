package app.chobkhat.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import app.chobkhat.goals.data.GoalsDatabase
import app.chobkhat.vehicles.VehicleDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Portable full backup for the two Room databases, app preferences and app-private files.
 * The archive is intentionally a ZIP so users can keep/copy it outside the app.
 */
object FullBackupManager {
    private const val FORMAT = "chobkhat.full-backup"
    private const val VERSION = 2
    private const val MAIN_DB = "database/chobkhat.db"
    private const val GOALS_DB = "database/chobkhat_goals.db"
    private const val VEHICLES_DB = "database/chobkhat_vehicles.db"
    private const val MANIFEST = "manifest.json"
    private const val MAX_ARCHIVE_BYTES = 1024L * 1024L * 1024L

    data class Report(
        val mainDatabaseBytes: Long,
        val goalsDatabaseBytes: Long,
        val fileCount: Int,
        val createdAt: Long
    ) {
        val totalDatabaseBytes: Long get() = mainDatabaseBytes + goalsDatabaseBytes
    }

    private data class ArchiveFile(val path: String, val file: File)

    fun create(context: Context, destination: File): Report {
        val app = context.applicationContext
        val work = File(app.cacheDir, "full-backup-${System.nanoTime()}").apply {
            check(mkdirs()) { "ساخت پوشه موقت پشتیبان ناموفق بود." }
        }
        try {
            val mainSnapshot = File(work, "chobkhat.db")
            val goalsSnapshot = File(work, "chobkhat_goals.db")
            val vehiclesSnapshot = File(work, "chobkhat_vehicles.db")
            snapshotDatabase(DatabaseProvider.get(app).openHelper.writableDatabase,
                app.getDatabasePath("chobkhat.db"), mainSnapshot)
            snapshotDatabase(GoalsDatabase.get(app).openHelper.writableDatabase,
                app.getDatabasePath("chobkhat_goals.db"), goalsSnapshot)
            snapshotDatabase(VehicleDatabase.get(app).openHelper.writableDatabase,
                app.getDatabasePath("chobkhat_vehicles.db"), vehiclesSnapshot)

            val sources = mutableListOf(
                ArchiveFile(MAIN_DB, mainSnapshot),
                ArchiveFile(GOALS_DB, goalsSnapshot),
                ArchiveFile(VEHICLES_DB, vehiclesSnapshot)
            )
            val prefsDir = File(app.applicationInfo.dataDir, "shared_prefs")
            if (prefsDir.isDirectory) {
                prefsDir.walkTopDown().filter { it.isFile }.forEach { file ->
                    sources += ArchiveFile("preferences/${file.relativeTo(prefsDir).path.replace(File.separatorChar, '/')}", file)
                }
            }
            if (app.filesDir.isDirectory) {
                app.filesDir.walkTopDown().filter { it.isFile }.forEach { file ->
                    sources += ArchiveFile("files/${file.relativeTo(app.filesDir).invariantSeparatorsPath}", file)
                }
            }

            val manifestEntries = JSONArray()
            sources.forEach { source ->
                manifestEntries.put(JSONObject()
                    .put("path", source.path)
                    .put("size", source.file.length())
                    .put("sha256", sha256(source.file)))
            }
            val createdAt = System.currentTimeMillis()
            val manifest = JSONObject()
                .put("format", FORMAT)
                .put("version", VERSION)
                .put("createdAt", createdAt)
                .put("entries", manifestEntries)

            destination.parentFile?.let { check(it.exists() || it.mkdirs()) { "پوشه مقصد قابل ساخت نیست." } }
            ZipOutputStream(FileOutputStream(destination)).use { zip ->
                sources.forEach { source ->
                    zip.putNextEntry(ZipEntry(source.path))
                    FileInputStream(source.file).use { it.copyTo(zip) }
                    zip.closeEntry()
                }
                zip.putNextEntry(ZipEntry(MANIFEST))
                zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            return Report(mainSnapshot.length(), goalsSnapshot.length(), sources.size, createdAt)
        } finally {
            work.deleteRecursively()
        }
    }

    fun inspect(context: Context, archive: File): Report {
        val extracted = extractAndValidate(context, archive)
        return try {
            val main = File(extracted, MAIN_DB)
            val goals = File(extracted, GOALS_DB)
            val vehicles = File(extracted, VEHICLES_DB)
            validateDatabase(main)
            validateDatabase(goals)
            if (vehicles.isFile) validateDatabase(vehicles)
            val manifest = JSONObject(File(extracted, MANIFEST).readText(Charsets.UTF_8))
            Report(main.length(), goals.length(),
                (manifest.getJSONArray("entries").length()), manifest.getLong("createdAt"))
        } finally {
            extracted.deleteRecursively()
        }
    }

    fun restore(context: Context, archive: File): Report {
        val app = context.applicationContext
        val extracted = extractAndValidate(app, archive)
        val rollback = File(app.cacheDir, "full-restore-rollback-${System.nanoTime()}").apply {
            check(mkdirs()) { "ساخت فضای امن بازیابی ناموفق بود." }
        }
        val prefsDir = File(app.applicationInfo.dataDir, "shared_prefs")
        val filesDir = app.filesDir
        val oldDb = File(rollback, "database").apply { check(mkdirs()) }
        val oldPrefs = File(rollback, "shared_prefs")
        val oldFiles = File(rollback, "files")
        val mainTarget = app.getDatabasePath("chobkhat.db")
        val goalsTarget = app.getDatabasePath("chobkhat_goals.db")
        val vehiclesTarget = app.getDatabasePath("chobkhat_vehicles.db")
        val mainSource = File(extracted, MAIN_DB)
        val goalsSource = File(extracted, GOALS_DB)
        val vehiclesSource = File(extracted, VEHICLES_DB)
        val hasVehiclesDatabase = vehiclesSource.isFile
        var databasesClosed = false
        var rollbackReady = false
        var keepRollback = false
        try {
            validateDatabase(mainSource)
            validateDatabase(goalsSource)

            // Close both Room pools before taking the rollback snapshot or replacing files.
            DatabaseProvider.closeForRestore()
            GoalsDatabase.closeForRestore()
            if (hasVehiclesDatabase) VehicleDatabase.closeForRestore()
            databasesClosed = true

            // Finish and verify the complete rollback snapshot BEFORE changing any live data.
            copyDatabaseFamily(mainTarget, oldDb)
            copyDatabaseFamily(goalsTarget, oldDb)
            if (hasVehiclesDatabase) copyDatabaseFamily(vehiclesTarget, oldDb)
            val oldMainDatabase = File(oldDb, "chobkhat.db")
            val oldGoalsDatabase = File(oldDb, "chobkhat_goals.db")
            check(oldMainDatabase.isFile && oldGoalsDatabase.isFile &&
                (!hasVehiclesDatabase || File(oldDb, "chobkhat_vehicles.db").isFile)) {
                "تهیه نسخه نجات از پایگاه‌داده‌های فعلی کامل نشد."
            }
            validateDatabase(oldMainDatabase)
            validateDatabase(oldGoalsDatabase)
            if (hasVehiclesDatabase) validateDatabase(File(oldDb, "chobkhat_vehicles.db"))
            if (prefsDir.exists()) {
                check(prefsDir.copyRecursively(oldPrefs, overwrite = true)) {
                    "تهیه نسخه نجات از تنظیمات ناموفق بود."
                }
            }
            if (filesDir.exists()) {
                check(filesDir.copyRecursively(oldFiles, overwrite = true)) {
                    "تهیه نسخه نجات از فایل‌های داخلی ناموفق بود."
                }
            }
            rollbackReady = true

            check(mainSource.copyTo(mainTarget, overwrite = true).length() == mainSource.length())
            check(goalsSource.copyTo(goalsTarget, overwrite = true).length() == goalsSource.length())
            if (hasVehiclesDatabase) check(vehiclesSource.copyTo(vehiclesTarget, overwrite = true).length() == vehiclesSource.length())
            removeSidecars(mainTarget)
            removeSidecars(goalsTarget)
            if (hasVehiclesDatabase) removeSidecars(vehiclesTarget)

            val stagedPrefs = File(extracted, "preferences")
            prefsDir.deleteRecursively()
            if (stagedPrefs.exists()) {
                check(stagedPrefs.copyRecursively(prefsDir, overwrite = true)) {
                    "بازیابی تنظیمات کامل نشد."
                }
            }

            val stagedFiles = File(extracted, "files")
            filesDir.deleteRecursively()
            if (stagedFiles.exists()) {
                check(stagedFiles.copyRecursively(filesDir, overwrite = true)) {
                    "بازیابی فایل‌های داخلی کامل نشد."
                }
            } else {
                check(filesDir.mkdirs() || filesDir.isDirectory)
            }

            // Validate the installed databases, not only the archive copies.
            validateDatabase(mainTarget)
            validateDatabase(goalsTarget)
            if (hasVehiclesDatabase) validateDatabase(vehiclesTarget)

            val manifest = JSONObject(File(extracted, MANIFEST).readText(Charsets.UTF_8))
            return Report(mainTarget.length(), goalsTarget.length(),
                manifest.getJSONArray("entries").length(), manifest.getLong("createdAt"))
        } catch (error: Exception) {
            if (databasesClosed && rollbackReady) {
                try {
                    restoreDatabaseFamily(File(oldDb, "chobkhat.db"), mainTarget)
                    restoreDatabaseFamily(File(oldDb, "chobkhat_goals.db"), goalsTarget)
                    if (hasVehiclesDatabase) restoreDatabaseFamily(File(oldDb, "chobkhat_vehicles.db"), vehiclesTarget)
                    validateDatabase(mainTarget)
                    validateDatabase(goalsTarget)
                    if (hasVehiclesDatabase) validateDatabase(vehiclesTarget)

                    prefsDir.deleteRecursively()
                    if (oldPrefs.exists()) {
                        check(oldPrefs.copyRecursively(prefsDir, overwrite = true)) {
                            "بازگردانی تنظیمات قبلی ناموفق بود."
                        }
                    }

                    filesDir.deleteRecursively()
                    if (oldFiles.exists()) {
                        check(oldFiles.copyRecursively(filesDir, overwrite = true)) {
                            "بازگردانی فایل‌های قبلی ناموفق بود."
                        }
                    } else {
                        check(filesDir.mkdirs() || filesDir.isDirectory)
                    }

                    DatabaseProvider.closeForRestore()
                    GoalsDatabase.closeForRestore()
                } catch (rollbackError: Exception) {
                    // Never delete the only remaining recovery snapshot after rollback failure.
                    keepRollback = true
                    throw IllegalStateException(
                        "بازیابی و بازگردانی خودکار هر دو با خطا روبه‌رو شدند. نسخه نجات قبلی حذف نشده و در این مسیر باقی مانده است: ${rollback.absolutePath}. خطای بازیابی: ${error.message}. خطای بازگردانی: ${rollbackError.message}",
                        rollbackError
                    )
                }
                throw IllegalStateException(
                    "بازیابی کامل نشد؛ اطلاعات قبلی با موفقیت از نسخه نجات بازگردانده شد: ${error.message}",
                    error
                )
            }

            throw IllegalStateException(
                "بازیابی پیش از جایگزینی اطلاعات متوقف شد؛ نسخه فعلی دست‌کاری نشده است: ${error.message}",
                error
            )
        } finally {
            extracted.deleteRecursively()
            if (!keepRollback) rollback.deleteRecursively()
        }
    }

    private fun snapshotDatabase(database: SupportSQLiteDatabase, source: File, destination: File) {
        check(source.exists()) { "پایگاه داده پیدا نشد: ${source.name}" }
        database.query("PRAGMA wal_checkpoint(TRUNCATE)").use { cursor ->
            if (cursor.moveToFirst()) check(cursor.getInt(0) == 0) {
                "همگام‌سازی پایگاه داده برای پشتیبان‌گیری ناموفق بود."
            }
        }
        database.beginTransaction()
        try {
            source.copyTo(destination, overwrite = true)
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
        check(destination.length() > 0L) { "نسخه پشتیبان پایگاه داده خالی است." }
        validateDatabase(destination)
    }

    private fun extractAndValidate(context: Context, archive: File): File {
        require(archive.isFile && archive.length() > 0L) { "فایل پشتیبان خالی یا ناموجود است." }
        val root = File(context.cacheDir, "full-backup-inspect-${System.nanoTime()}").apply {
            check(mkdirs()) { "ساخت پوشه بررسی پشتیبان ناموفق بود." }
        }
        try {
            require(archive.length() <= MAX_ARCHIVE_BYTES) { "حجم فایل پشتیبان بیش از حد مجاز است." }
            var expandedBytes = 0L
            val extractedEntries = mutableSetOf<String>()
            ZipInputStream(FileInputStream(archive)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name
                    require(!entry.isDirectory && isAllowedPath(name) && extractedEntries.add(name)) {
                        "ساختار فایل پشتیبان معتبر نیست یا مسیر تکراری دارد."
                    }
                    val output = File(root, name)
                    require(output.canonicalPath.startsWith(root.canonicalPath + File.separator)) {
                        "مسیر غیرمجاز در فایل پشتیبان شناسایی شد."
                    }
                    output.parentFile?.let { check(it.exists() || it.mkdirs()) }
                    FileOutputStream(output).use { stream ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            val count = zip.read(buffer)
                            if (count < 0) break
                            expandedBytes += count
                            require(expandedBytes <= MAX_ARCHIVE_BYTES) { "حجم فایل پشتیبان بیش از حد مجاز است." }
                            stream.write(buffer, 0, count)
                        }
                    }
                    zip.closeEntry()
                }
            }
            val manifestFile = File(root, MANIFEST)
            require(manifestFile.isFile) { "فهرست اعتبارسنجی در فایل پشتیبان وجود ندارد." }
            val manifest = JSONObject(manifestFile.readText(Charsets.UTF_8))
            require(manifest.optString("format") == FORMAT && manifest.optInt("version") in 1..VERSION) {
                "این فایل، پشتیبان کامل چوب‌خط نیست یا نسخه آن پشتیبانی نمی‌شود."
            }
            val entries = manifest.getJSONArray("entries")
            val declared = mutableSetOf<String>()
            for (index in 0 until entries.length()) {
                val item = entries.getJSONObject(index)
                val path = item.getString("path")
                require(path != MANIFEST && isAllowedPath(path) && declared.add(path)) {
                    "فهرست فایل‌های پشتیبان معتبر نیست."
                }
                val file = File(root, path)
                require(file.isFile && file.length() == item.getLong("size") &&
                    sha256(file).equals(item.getString("sha256"), ignoreCase = true)) {
                    "اعتبارسنجی فایل پشتیبان ناموفق بود: ${File(path).name}"
                }
            }
            require(declared == (extractedEntries - MANIFEST)) {
                "محتوای فایل پشتیبان با فهرست اعتبارسنجی آن مطابقت ندارد."
            }
            require(MAIN_DB in declared && GOALS_DB in declared &&
                File(root, MAIN_DB).isFile && File(root, GOALS_DB).isFile) {
                "یکی از پایگاه‌داده‌های اصلی در پشتیبان وجود ندارد."
            }
            return root
        } catch (error: Exception) {
            root.deleteRecursively()
            throw error
        }
    }

    private fun isAllowedPath(path: String): Boolean {
        if (path.startsWith("/") || path.contains('\\') || path.split('/').any { it.isBlank() || it == "." || it == ".." }) return false
        return path == MANIFEST || path == MAIN_DB || path == GOALS_DB || path == VEHICLES_DB ||
            path.startsWith("preferences/") || path.startsWith("files/")
    }

    private fun validateDatabase(file: File) {
        val database = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            database.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                check(cursor.moveToFirst() && cursor.getString(0) == "ok") {
                    "سلامت پایگاه داده پشتیبان تأیید نشد: ${file.name}"
                }
            }
            database.rawQuery("SELECT COUNT(*) FROM sqlite_master WHERE type='table'", null).use { cursor ->
                check(cursor.moveToFirst() && cursor.getInt(0) > 0) { "پایگاه داده پشتیبان ساختار ندارد." }
            }
        } finally {
            database.close()
        }
    }

    private fun copyDatabaseFamily(database: File, destination: File) {
        listOf("", "-wal", "-shm").forEach { suffix ->
            val source = File(database.absolutePath + suffix)
            if (source.isFile) source.copyTo(File(destination, database.name + suffix), overwrite = true)
        }
    }

    private fun restoreDatabaseFamily(source: File, destination: File) {
        check(source.isFile) { "نسخه نجات پایگاه‌داده پیدا نشد: ${source.name}" }
        removeSidecars(destination)
        check(source.copyTo(destination, overwrite = true).length() == source.length()) {
            "بازگردانی پایگاه‌داده کامل نشد: ${source.name}"
        }
        listOf("-wal", "-shm").forEach { suffix ->
            val saved = File(source.parentFile, source.name + suffix)
            if (saved.isFile) {
                check(saved.copyTo(File(destination.absolutePath + suffix), overwrite = true).length() == saved.length()) {
                    "بازگردانی فایل جانبی پایگاه‌داده کامل نشد: ${saved.name}"
                }
            }
        }
    }

    private fun removeSidecars(database: File) {
        File(database.absolutePath + "-wal").delete()
        File(database.absolutePath + "-shm").delete()
        File(database.absolutePath + "-journal").delete()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
