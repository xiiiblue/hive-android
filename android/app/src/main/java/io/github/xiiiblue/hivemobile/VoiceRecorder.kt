package io.github.xiiiblue.hivemobile

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.math.min
import kotlin.math.sqrt

internal data class VoiceRecordingResult(
    val wavBase64: String,
    val durationMs: Long,
)

internal object VoiceAudioFormat {
    const val SAMPLE_RATE = 16_000
    const val CHANNELS = 1
    const val BITS_PER_SAMPLE = 16
    const val MIN_DURATION_SECONDS = 5
    const val MAX_DURATION_SECONDS = 60

    fun clampDurationSeconds(seconds: Int): Int =
        seconds.coerceIn(MIN_DURATION_SECONDS, MAX_DURATION_SECONDS)

    fun maxPcmBytes(durationSeconds: Int): Int =
        SAMPLE_RATE * CHANNELS * (BITS_PER_SAMPLE / 8) * clampDurationSeconds(durationSeconds)

    fun computePcm16Level(samples: ShortArray, count: Int): Float {
        if (count <= 0) return 0f
        var sumSquares = 0.0
        for (index in 0 until count) {
            val normalized = samples[index] / 32768.0
            sumSquares += normalized * normalized
        }
        val rms = sqrt(sumSquares / count)
        return min(1.0, rms * 4.5).toFloat()
    }

    fun encodePcm16Wav(pcmBytes: ByteArray, sampleRate: Int = SAMPLE_RATE): ByteArray {
        val dataSize = pcmBytes.size
        val byteRate = sampleRate * CHANNELS * (BITS_PER_SAMPLE / 8)
        val blockAlign = (CHANNELS * (BITS_PER_SAMPLE / 8)).toShort()
        val buffer = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put('R'.code.toByte())
        buffer.put('I'.code.toByte())
        buffer.put('F'.code.toByte())
        buffer.put('F'.code.toByte())
        buffer.putInt(36 + dataSize)
        buffer.put('W'.code.toByte())
        buffer.put('A'.code.toByte())
        buffer.put('V'.code.toByte())
        buffer.put('E'.code.toByte())
        buffer.put('f'.code.toByte())
        buffer.put('m'.code.toByte())
        buffer.put('t'.code.toByte())
        buffer.put(' '.code.toByte())
        buffer.putInt(16)
        buffer.putShort(1)
        buffer.putShort(CHANNELS.toShort())
        buffer.putInt(sampleRate)
        buffer.putInt(byteRate)
        buffer.putShort(blockAlign)
        buffer.putShort(BITS_PER_SAMPLE.toShort())
        buffer.put('d'.code.toByte())
        buffer.put('a'.code.toByte())
        buffer.put('t'.code.toByte())
        buffer.put('a'.code.toByte())
        buffer.putInt(dataSize)
        buffer.put(pcmBytes)
        return buffer.array()
    }

    fun encodePcm16WavBase64(pcmBytes: ByteArray, sampleRate: Int = SAMPLE_RATE): String =
        Base64.getEncoder().encodeToString(encodePcm16Wav(pcmBytes, sampleRate))
}

internal class VoiceRecorder {
    private class ActiveSession(
        val recorder: AudioRecord,
        val pcm: ByteArrayOutputStream,
        val startedAtMs: Long,
        val maxBytes: Int,
        @Volatile var running: Boolean = true,
        @Volatile var canceled: Boolean = false,
        @Volatile var manualStop: Boolean = false,
        @Volatile var finished: Boolean = false,
        var worker: Thread? = null,
    )

    private val lock = Any()
    private var active: ActiveSession? = null

    val isRecording: Boolean
        get() = synchronized(lock) { active != null }

    @SuppressLint("MissingPermission")
    fun start(
        maxDurationSeconds: Int,
        onLevel: (Float) -> Unit,
        onAutoStop: (VoiceRecordingResult) -> Unit,
        onError: (String) -> Unit,
    ): Result<Int> {
        val clampedDuration = VoiceAudioFormat.clampDurationSeconds(maxDurationSeconds)
        val minBuffer = AudioRecord.getMinBufferSize(
            VoiceAudioFormat.SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) {
            return Result.failure(IllegalStateException("VOICE_NO_MICROPHONE"))
        }
        val bufferBytes = maxOf(minBuffer * 2, 4096)
        val recorder = createRecorder(bufferBytes)
            ?: return Result.failure(IllegalStateException("VOICE_MICROPHONE_BUSY"))

        val session = ActiveSession(
            recorder = recorder,
            pcm = ByteArrayOutputStream(minOf(VoiceAudioFormat.maxPcmBytes(clampedDuration), 256 * 1024)),
            startedAtMs = SystemClock.elapsedRealtime(),
            maxBytes = VoiceAudioFormat.maxPcmBytes(clampedDuration),
        )

        synchronized(lock) {
            if (active != null) {
                runCatching { recorder.release() }
                return Result.failure(IllegalStateException("VOICE_BUSY"))
            }
            active = session
        }

        val started = runCatching { recorder.startRecording() }
        if (started.isFailure || recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            synchronized(lock) {
                if (active === session) active = null
            }
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
            return Result.failure(IllegalStateException("VOICE_MICROPHONE_BUSY"))
        }

        val worker = Thread({
            val samples = ShortArray(1024)
            val byteChunk = ByteArray(samples.size * 2)
            var lastLevelAt = 0L
            var hitMaxDuration = false
            var failedCode: String? = null
            try {
                while (session.running && !session.canceled) {
                    val read = recorder.read(samples, 0, samples.size)
                    if (read < 0) {
                        if (session.running && !session.canceled) {
                            failedCode = "VOICE_START_FAILED"
                        }
                        break
                    }
                    if (read == 0) continue

                    val remainingBytes = session.maxBytes - session.pcm.size()
                    if (remainingBytes <= 0) {
                        hitMaxDuration = true
                        break
                    }
                    val allowedSamples = min(read, remainingBytes / 2)
                    var outIndex = 0
                    for (i in 0 until allowedSamples) {
                        val value = samples[i].toInt()
                        byteChunk[outIndex++] = (value and 0xff).toByte()
                        byteChunk[outIndex++] = ((value ushr 8) and 0xff).toByte()
                    }
                    session.pcm.write(byteChunk, 0, outIndex)

                    val now = SystemClock.elapsedRealtime()
                    if (now - lastLevelAt >= 90L) {
                        lastLevelAt = now
                        onLevel(VoiceAudioFormat.computePcm16Level(samples, allowedSamples))
                    }

                    if (session.pcm.size() >= session.maxBytes) {
                        hitMaxDuration = true
                        break
                    }
                }
            } catch (_: Throwable) {
                if (session.running && !session.canceled) {
                    failedCode = "VOICE_START_FAILED"
                }
            } finally {
                session.running = false
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                session.finished = true
                if (!session.manualStop) {
                    synchronized(lock) {
                        if (active === session) active = null
                    }
                }
            }

            if (session.canceled || session.manualStop) return@Thread
            if (failedCode != null) {
                onError(failedCode)
            } else if (hitMaxDuration) {
                val durationMs = (SystemClock.elapsedRealtime() - session.startedAtMs).coerceAtLeast(0L)
                val base64 = VoiceAudioFormat.encodePcm16WavBase64(session.pcm.toByteArray())
                onAutoStop(VoiceRecordingResult(base64, durationMs))
            }
        }, "hive-voice-recorder")
        session.worker = worker
        worker.start()

        return Result.success(clampedDuration)
    }

    fun stop(onComplete: (Result<VoiceRecordingResult>) -> Unit) {
        val session = synchronized(lock) {
            val current = active ?: return@synchronized null
            current.manualStop = true
            current.running = false
            active = null
            current
        }
        if (session == null) {
            onComplete(Result.failure(IllegalStateException("VOICE_NOT_RECORDING")))
            return
        }
        Thread({
            runCatching { session.recorder.stop() }
            runCatching { session.worker?.join(1500) }
            if (session.canceled) {
                onComplete(Result.failure(IllegalStateException("VOICE_INTERRUPTED")))
                return@Thread
            }
            val durationMs = (SystemClock.elapsedRealtime() - session.startedAtMs).coerceAtLeast(0L)
            val pcmBytes = session.pcm.toByteArray()
            val base64 = if (pcmBytes.isEmpty()) "" else VoiceAudioFormat.encodePcm16WavBase64(pcmBytes)
            onComplete(Result.success(VoiceRecordingResult(base64, durationMs)))
        }, "hive-voice-stop").start()
    }

    fun cancel(): Boolean {
        val session = synchronized(lock) {
            val current = active ?: return@synchronized null
            current.canceled = true
            current.running = false
            active = null
            current
        } ?: return false
        runCatching { session.recorder.stop() }
        return true
    }

    @SuppressLint("MissingPermission")
    private fun createRecorder(bufferBytes: Int): AudioRecord? {
        for (source in intArrayOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)) {
            val candidate = runCatching {
                AudioRecord(
                    source,
                    VoiceAudioFormat.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes,
                )
            }.getOrNull() ?: continue
            if (candidate.state == AudioRecord.STATE_INITIALIZED) return candidate
            runCatching { candidate.release() }
        }
        return null
    }
}
