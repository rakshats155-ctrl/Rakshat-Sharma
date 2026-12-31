package com.example.media

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.min

data class RecordedVoiceNote(
    val file: File,
    val bytes: ByteArray,
    val durationMs: Long,
    val waveform: List<Long>,
)

data class PlaybackState(
    val messageId: String? = null,
    val isPlaying: Boolean = false,
    val progressFraction: Float = 0f,
    val currentPositionMs: Long = 0L,
    val totalDurationMs: Long = 0L,
)

class VoiceNoteManager(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var recordingFile: File? = null
    private var recordingStartMs: Long = 0L
    private var amplitudeJob: Job? = null
    private val rawSamples = mutableListOf<Int>()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _recordingDurationMs = MutableStateFlow(0L)
    val recordingDurationMs: StateFlow<Long> = _recordingDurationMs.asStateFlow()

    private val _liveAmplitudes = MutableStateFlow<List<Float>>(emptyList())
    val liveAmplitudes: StateFlow<List<Float>> = _liveAmplitudes.asStateFlow()

    private var player: MediaPlayer? = null
    private var progressJob: Job? = null
    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    fun startRecording(scope: CoroutineScope): Result<Unit> {
        if (_isRecording.value) return Result.success(Unit)
        stopPlayback()
        return try {
            val dir = File(context.cacheDir, "voice_notes").apply { mkdirs() }
            val outFile = File(dir, "vn_${System.currentTimeMillis()}.m4a")
            val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            r.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(16000)
                setAudioEncodingBitRate(28000)
                setOutputFile(outFile.absolutePath)
                setMaxDuration(120_000) // 2 minutes max keeps files compact for cloud sync
                prepare()
                start()
            }
            recorder = r
            recordingFile = outFile
            recordingStartMs = System.currentTimeMillis()
            rawSamples.clear()
            _isRecording.value = true
            _recordingDurationMs.value = 0L
            _liveAmplitudes.value = emptyList()

            amplitudeJob?.cancel()
            amplitudeJob = scope.launch {
                while (_isRecording.value) {
                    val elapsed = System.currentTimeMillis() - recordingStartMs
                    _recordingDurationMs.value = elapsed
                    val amp = try {
                        recorder?.maxAmplitude ?: 0
                    } catch (_: Exception) {
                        0
                    }
                    rawSamples.add(amp)
                    val normalized = min(1f, (amp / 18000f).coerceAtLeast(0.08f))
                    _liveAmplitudes.value = (_liveAmplitudes.value + normalized).takeLast(32)
                    delay(90)
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            releaseRecorder()
            _isRecording.value = false
            Result.failure(e)
        }
    }

    fun cancelRecording() {
        amplitudeJob?.cancel()
        amplitudeJob = null
        val file = recordingFile
        releaseRecorder()
        recordingFile = null
        _isRecording.value = false
        _recordingDurationMs.value = 0L
        _liveAmplitudes.value = emptyList()
        file?.delete()
    }

    fun stopAndFinishRecording(): Result<RecordedVoiceNote> {
        if (!_isRecording.value) {
            return Result.failure(IllegalStateException("Not currently recording."))
        }
        amplitudeJob?.cancel()
        amplitudeJob = null
        val elapsed = (System.currentTimeMillis() - recordingStartMs).coerceAtLeast(0L)
        val file = recordingFile
        val stopError = try {
            recorder?.stop()
            null
        } catch (e: Exception) {
            e
        } finally {
            releaseRecorder()
            _isRecording.value = false
            _recordingDurationMs.value = 0L
            _liveAmplitudes.value = emptyList()
        }
        recordingFile = null

        if (stopError != null || file == null || !file.exists() || elapsed < 600L) {
            file?.delete()
            return Result.failure(IllegalArgumentException("Hold a little longer to record a voice note."))
        }

        val bytes = file.readBytes()
        if (bytes.isEmpty()) {
            file.delete()
            return Result.failure(IllegalStateException("Recorded audio is empty."))
        }

        val waveform = downsampleWaveform(rawSamples, targetBars = 28)
        return Result.success(
            RecordedVoiceNote(
                file = file,
                bytes = bytes,
                durationMs = elapsed,
                waveform = waveform,
            )
        )
    }

    private fun downsampleWaveform(samples: List<Int>, targetBars: Int): List<Long> {
        if (samples.isEmpty()) return List(targetBars) { 20L }
        val peak = (samples.maxOrNull() ?: 1).coerceAtLeast(1)
        val result = mutableListOf<Long>()
        val step = samples.size.toFloat() / targetBars.toFloat()
        for (i in 0 until targetBars) {
            val start = (i * step).toInt().coerceIn(0, samples.lastIndex)
            val end = ((i + 1) * step).toInt().coerceIn(start + 1, samples.size)
            val sliceMax = samples.subList(start, end).maxOrNull() ?: 0
            val bar = ((sliceMax.toFloat() / peak.toFloat()) * 88f + 12f).toLong().coerceIn(10L, 100L)
            result.add(bar)
        }
        return result
    }

    fun togglePlay(
        scope: CoroutineScope,
        messageId: String,
        audioFile: File,
        expectedDurationMs: Long,
    ) {
        val current = _playbackState.value
        if (current.messageId == messageId && player != null) {
            if (current.isPlaying) {
                player?.pause()
                progressJob?.cancel()
                _playbackState.value = current.copy(isPlaying = false)
            } else {
                player?.start()
                startProgressLoop(scope, messageId, expectedDurationMs)
            }
            return
        }

        stopPlayback()
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(audioFile.absolutePath)
                setOnCompletionListener {
                    progressJob?.cancel()
                    _playbackState.value = PlaybackState(
                        messageId = messageId,
                        isPlaying = false,
                        progressFraction = 0f,
                        currentPositionMs = 0L,
                        totalDurationMs = it.duration.toLong().coerceAtLeast(expectedDurationMs),
                    )
                }
                prepare()
                start()
            }
            player = mp
            val total = mp.duration.toLong().coerceAtLeast(expectedDurationMs).coerceAtLeast(1L)
            _playbackState.value = PlaybackState(
                messageId = messageId,
                isPlaying = true,
                progressFraction = 0f,
                currentPositionMs = 0L,
                totalDurationMs = total,
            )
            startProgressLoop(scope, messageId, total)
        } catch (_: Exception) {
            stopPlayback()
        }
    }

    private fun startProgressLoop(scope: CoroutineScope, messageId: String, fallbackDuration: Long) {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (player != null) {
                val mp = player ?: break
                val playing = try { mp.isPlaying } catch (_: Exception) { false }
                if (!playing) break
                val pos = try { mp.currentPosition.toLong() } catch (_: Exception) { 0L }
                val total = try { mp.duration.toLong().coerceAtLeast(fallbackDuration).coerceAtLeast(1L) } catch (_: Exception) { fallbackDuration.coerceAtLeast(1L) }
                _playbackState.value = PlaybackState(
                    messageId = messageId,
                    isPlaying = true,
                    progressFraction = (pos.toFloat() / total.toFloat()).coerceIn(0f, 1f),
                    currentPositionMs = pos,
                    totalDurationMs = total,
                )
                delay(60)
            }
        }
    }

    fun stopPlayback() {
        progressJob?.cancel()
        progressJob = null
        try {
            player?.stop()
        } catch (_: Exception) {}
        try {
            player?.release()
        } catch (_: Exception) {}
        player = null
        _playbackState.value = PlaybackState()
    }

    private fun releaseRecorder() {
        try {
            recorder?.reset()
        } catch (_: Exception) {}
        try {
            recorder?.release()
        } catch (_: Exception) {}
        recorder = null
    }

    fun releaseAll() {
        cancelRecording()
        stopPlayback()
    }
}
