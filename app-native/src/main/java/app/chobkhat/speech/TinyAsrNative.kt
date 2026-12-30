package app.chobkhat.speech

/**
 * Thin JNI boundary for the upstream TinyASR C API.
 *
 * The native library is built for Android arm64-v8a by scripts/build-tinyasr-android.sh.
 * Model and session handles are owned by this wrapper and must be released.
 */
internal object TinyAsrNative {
    init {
        System.loadLibrary("tinyasr_jni")
    }

    external fun nativeLoad(asrPath: String, vadPath: String): Long
    external fun nativeLastError(): String
    external fun nativeFreeModels(models: Long)
    external fun nativeNewSession(models: Long, language: String): Long
    external fun nativePushAudio(session: Long, pcm16LittleEndian: ByteArray, offset: Int, length: Int): String?
    external fun nativeFinishSession(session: Long): String?
    external fun nativeFreeSession(session: Long)
}
