package app.chobkhat.speech

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Captures microphone audio as 16 kHz mono PCM16 and streams it to TinyASR.
 * Recording and inference stay on background threads.
 */
class TinyAsrRecorder(private val engine: TinyAsrEngine) : AutoCloseable {
    private val stopping = AtomicBoolean(true)
    private var audioRecord: AudioRecord? = null
    private var recordingJob: Job? = null

    suspend fun start(
        scope: CoroutineScope,
        onText: (String) -> Unit,
        onProgress: (String, Long, Long) -> Unit,
        onError: (Throwable) -> Unit
    ) {
        check(recordingJob == null) { "ضبط صدا از قبل فعال است." }
        engine.load(onProgress)
        engine.start()

        val recorder = try {
            withContext(Dispatchers.IO) {
            val minimum = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            check(minimum > 0) { "ضبط صدا در این دستگاه پشتیبانی نمی‌شود." }
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minimum * 2, CHUNK_BYTES * 2)
            ).also {
                check(it.state == AudioRecord.STATE_INITIALIZED) {
                    it.release()
                    "راه‌اندازی میکروفون ناموفق بود."
                }
                it.startRecording()
                check(it.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    it.release()
                    "شروع ضبط صدا ناموفق بود."
                }
            }
            }
        } catch (error: Throwable) {
            runCatching { engine.finish() }
            throw error
        }

        audioRecord = recorder
        stopping.set(false)
        recordingJob = scope.launch(Dispatchers.IO) {
            val buffer = ByteArray(CHUNK_BYTES)
            try {
                while (!stopping.get()) {
                    val count = recorder.read(buffer, 0, buffer.size, AudioRecord.READ_BLOCKING)
                    if (count > 0) {
                        val transcript = engine.push(buffer, count)
                        withContext(Dispatchers.Main) { onText(transcript) }
                    } else if (!stopping.get() && count != AudioRecord.ERROR_DEAD_OBJECT) {
                        throw IllegalStateException("خواندن صدای میکروفون ناموفق بود: $count")
                    } else if (count == AudioRecord.ERROR_DEAD_OBJECT) {
                        throw IllegalStateException("ارتباط با میکروفون قطع شد.")
                    }
                }
            } catch (error: Throwable) {
                if (!stopping.get()) {
                    stopping.set(true)
                    runCatching { recorder.stop() }
                    recorder.release()
                    audioRecord = null
                    recordingJob = null
                    runCatching { engine.finish() }
                    withContext(Dispatchers.Main) { onError(error) }
                }
            }
        }
    }

    suspend fun stop(): String = withContext(Dispatchers.IO) {
        stopping.set(true)
        runCatching { audioRecord?.stop() }
        recordingJob?.join()
        recordingJob = null
        audioRecord?.release()
        audioRecord = null
        engine.finish()
    }

    override fun close() {
        stopping.set(true)
        runCatching { audioRecord?.stop() }
        val activeJob = recordingJob
        recordingJob = null
        if (activeJob != null) {
            activeJob.invokeOnCompletion {
                audioRecord?.release()
                audioRecord = null
                engine.cancelSession()
            }
            activeJob.cancel()
        } else {
            audioRecord?.release()
            audioRecord = null
            engine.cancelSession()
        }
    }

    private companion object {
        const val SAMPLE_RATE = 16_000
        const val CHUNK_BYTES = 3_200 // 100 ms of mono PCM16
    }
}
