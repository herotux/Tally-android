package app.chobkhat

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/** Persists fatal crash details in Downloads/ChobKhat/CrashLogs. */
internal object CrashLog {
    private const val TAG = "ChobKhatCrash"
    private val writing = AtomicBoolean(false)

    fun install(context: Context) {
        val app = context.applicationContext
        val current = Thread.getDefaultUncaughtExceptionHandler()
        if (current is Handler) return
        Thread.setDefaultUncaughtExceptionHandler(Handler(app, current))
    }

    private class Handler(
        private val context: Context,
        private val previous: Thread.UncaughtExceptionHandler?
    ) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, error: Throwable) {
            if (writing.compareAndSet(false, true)) {
                try {
                    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                    val version = runCatching {
                        context.packageManager.getPackageInfo(context.packageName, 0).versionName
                    }.getOrNull() ?: "نامشخص"
                    val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                    val report = buildString {
                        appendLine("گزارش توقف غیرمنتظره چوب‌خط")
                        appendLine("زمان: ${Date()}")
                        appendLine("نسخه: $version")
                        appendLine("رشته: ${thread.name}")
                        appendLine("اندروید: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                        appendLine("دستگاه: ${Build.MANUFACTURER} ${Build.MODEL}")
                        appendLine()
                        appendLine("جزئیات خطا:")
                        append(trace)
                    }
                    val uri = saveToDownloads(context, "ChobKhat-crash-$stamp.txt", report)
                    if (uri == null) saveToAppFolder(context, "ChobKhat-crash-$stamp.txt", report)
                    Log.e(TAG, "Crash report saved: ${uri ?: "app-specific folder"}", error)
                } catch (writeError: Throwable) {
                    Log.e(TAG, "Failed to save crash report", writeError)
                    Log.e(TAG, "Original crash", error)
                } finally {
                    writing.set(false)
                }
            }
            // Keep Android's standard crash handling after saving the report.
            if (previous != null) previous.uncaughtException(thread, error)
            else thread.threadGroup.uncaughtException(thread, error)
        }
    }

    private fun saveToDownloads(context: Context, name: String, report: String): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ChobKhat/CrashLogs")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = context.contentResolver.insert(collection, values) ?: return null
        try {
            context.contentResolver.openOutputStream(uri, "w")!!.bufferedWriter(Charsets.UTF_8).use {
                it.write(report)
            }
            val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            context.contentResolver.update(uri, ready, null, null)
            return uri
        } catch (error: Throwable) {
            runCatching { context.contentResolver.delete(uri, null, null) }
            throw error
        }
    }

    private fun saveToAppFolder(context: Context, name: String, report: String) {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
        val folder = File(base, "ChobKhat/CrashLogs")
        if (!folder.exists() && !folder.mkdirs()) {
            throw IllegalStateException("Cannot create crash log folder: ${folder.absolutePath}")
        }
        File(folder, name).writeText(report, Charsets.UTF_8)
    }
}
