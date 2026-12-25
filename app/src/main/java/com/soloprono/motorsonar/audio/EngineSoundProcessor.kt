package com.soloprono.motorsonar.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import com.soloprono.motorsonar.R
import com.soloprono.motorsonar.data.TranslationManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

data class CapturedEngineAudio(
    val wavFile: File,
    val estimatedRpm: Int,
    val averageDb: Float,
    val peakDb: Float,
    val dominantFreqHz: Float,
    val crestFactor: Double,
    val highFreqRatio: Double,
    val dspSummary: String
)

class EngineSoundProcessor {

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning

    private val _scanProgress = MutableStateFlow(0.0f)
    val scanProgress: StateFlow<Float> = _scanProgress

    private val _amplitudeFlow = MutableStateFlow(0.0f)
    val amplitudeFlow: StateFlow<Float> = _amplitudeFlow

    private val _spectrumBands = MutableStateFlow(List(AcousticSpectrumAnalyzer.BAND_COUNT) { 0.06f })
    val spectrumBands: StateFlow<List<Float>> = _spectrumBands

    private val _dominantFreqHz = MutableStateFlow(0f)
    val dominantFreqHz: StateFlow<Float> = _dominantFreqHz

    private val _detectedRpm = MutableStateFlow(0)
    val detectedRpm: StateFlow<Int> = _detectedRpm

    private val _detectedDb = MutableStateFlow(0.0f)
    val detectedDb: StateFlow<Float> = _detectedDb

    private val _statusText = MutableStateFlow("")
    val statusText: StateFlow<String> = _statusText

    private val noiseFilter = AcousticNoiseFilter(sampleRate = 16000)
    private val _isNoiseFilterEnabled = MutableStateFlow(true)
    val isNoiseFilterEnabled: StateFlow<Boolean> = _isNoiseFilterEnabled

    private val _batterySaverMode = MutableStateFlow(false)
    val batterySaverMode: StateFlow<Boolean> = _batterySaverMode

    private val _sensitivity = MutableStateFlow("Standard")
    val sensitivity: StateFlow<String> = _sensitivity

    fun setNoiseFilterEnabled(enabled: Boolean) {
        _isNoiseFilterEnabled.value = enabled
    }

    fun setBatterySaverMode(enabled: Boolean) {
        _batterySaverMode.value = enabled
    }

    fun setSensitivity(level: String) {
        _sensitivity.value = level
    }

    private var scanJob: Job? = null
    private val processorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var scanCancelled = false
    private val sampleRate = 16000
    private val channelConfig = AudioFormat.CHANNEL_IN_MONO
    private val audioFormat = AudioFormat.ENCODING_PCM_16BIT
    private val bufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)

    /**
     * Records real engine audio via Android's AudioRecord API into persistent app storage
     * (`filesDir/engine_scans`), computes live 32-band FFT spectrum & DSP telemetry,
     * and delivers the finalized WAV file to [onAudioCaptured] for Gemini multimodal diagnosis.
     */
    @SuppressLint("MissingPermission")
    fun startScan(
        context: Context,
        vehicleType: String,
        onAudioCaptured: (CapturedEngineAudio) -> Unit,
        onError: (String) -> Unit
    ) {
        if (_isScanning.value) return
        _isScanning.value = true
        _scanProgress.value = 0.0f
        _amplitudeFlow.value = 0.0f
        _spectrumBands.value = List(AcousticSpectrumAnalyzer.BAND_COUNT) { 0.06f }
        _dominantFreqHz.value = 0f
        _detectedRpm.value = 0
        _detectedDb.value = 0.0f
        _statusText.value = TranslationManager.getString(context, R.string.status_init_mic)

        scanCancelled = false
        scanJob = processorScope.launch {
            var audioRecord: AudioRecord? = null
            var wavFile: File? = null
            var fileOutputStream: FileOutputStream? = null
            var rawAudioBytesCount: Long = 0
            var completedSuccessfully = false

            try {
                val scansDir = File(context.filesDir, "engine_scans").apply { mkdirs() }
                wavFile = File(scansDir, "engine_scan_${System.currentTimeMillis()}.wav")
                fileOutputStream = FileOutputStream(wavFile)
                fileOutputStream.write(ByteArray(44)) // Placeholder WAV header

                audioRecord = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val attrContext = context.createAttributionContext("default")
                    AudioRecord.Builder()
                        .setAudioSource(MediaRecorder.AudioSource.MIC)
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(audioFormat)
                                .setSampleRate(sampleRate)
                                .setChannelMask(channelConfig)
                                .build()
                        )
                        .setBufferSizeInBytes(bufferSize.coerceAtLeast(3200))
                        .setContext(attrContext)
                        .build()
                } else {
                    AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        sampleRate,
                        channelConfig,
                        audioFormat,
                        bufferSize.coerceAtLeast(3200)
                    )
                }

                if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                    throw IllegalStateException("Microphone hardware could not be initialized. Please verify microphone access and try again.")
                }

                audioRecord.startRecording()
                _statusText.value = TranslationManager.getString(context, R.string.status_calibrating)

                val buffer = ShortArray(1024)
                val durationMs = SCAN_DURATION_MS
                val startTimeMs = System.currentTimeMillis()
                var elapsedMs = 0L

                noiseFilter.reset()

                val sensitivityGain = when (_sensitivity.value) {
                    "High" -> 1.35f
                    "Low" -> 0.75f
                    else -> 1.0f
                }

                var dbSum = 0.0
                var maxDbObserved = 0.0f
                var rpmSum = 0L
                var rpmSamples = 0
                var crestFactorSum = 0.0
                var highFreqDiffSum = 0.0
                var totalEnergySum = 0.0
                var dominantFreqSum = 0.0
                var dominantFreqSamples = 0
                var lowBandSum = 0.0
                var midBandSum = 0.0
                var highBandSum = 0.0
                var frameCount = 0

                val cylinderMultiplier = when {
                    vehicleType.contains("V8") -> 4.0
                    vehicleType.contains("V6") -> 3.0
                    vehicleType.contains("Single") || vehicleType.contains("50cc") -> 0.5
                    vehicleType.contains("V-Twin") -> 1.0
                    else -> 2.0
                }

                while (elapsedMs < durationMs && _isScanning.value && !scanCancelled) {
                    val readSize = audioRecord.read(buffer, 0, buffer.size)
                    elapsedMs = System.currentTimeMillis() - startTimeMs
                    _scanProgress.value = (elapsedMs.toFloat() / durationMs).coerceIn(0f, 1f)

                    when {
                        elapsedMs < 2000 -> _statusText.value = TranslationManager.getString(context, R.string.status_isolating)
                        elapsedMs < 4500 -> _statusText.value = TranslationManager.getString(context, R.string.status_analyzing)
                        elapsedMs < 6500 -> _statusText.value = TranslationManager.getString(context, R.string.status_evaluating)
                        else -> _statusText.value = TranslationManager.getString(context, R.string.status_computing)
                    }

                    if (readSize > 0) {
                        val cleanSamples = noiseFilter.processBuffer(buffer, readSize, _isNoiseFilterEnabled.value)

                        var sumSq = 0.0
                        var maxVal = 0.0
                        var zeroCrossings = 0
                        var prevSample = 0
                        var highFreqEnergy = 0.0

                        val byteChunk = ByteArray(readSize * 2)
                        for (i in 0 until readSize) {
                            val s = cleanSamples[i].toInt()
                            val value = s.toDouble()
                            sumSq += value * value
                            val absVal = abs(value)
                            if (absVal > maxVal) maxVal = absVal

                            if (i > 0) {
                                if ((s >= 0 && prevSample < 0) || (s < 0 && prevSample >= 0)) {
                                    zeroCrossings++
                                }
                                val diff = (s - prevSample).toDouble()
                                highFreqEnergy += diff * diff
                            }
                            prevSample = s

                            byteChunk[i * 2] = (s and 0xff).toByte()
                            byteChunk[i * 2 + 1] = ((s shr 8) and 0xff).toByte()
                        }

                        fileOutputStream.write(byteChunk)
                        rawAudioBytesCount += byteChunk.size

                        val rms = sqrt(sumSq / readSize)
                        val crestFactor = if (rms > 1.0) maxVal / rms else 1.0

                        val currentDb = ((20.0 * log10(rms.coerceAtLeast(1.0))).toFloat() + 28.0f)
                            .coerceIn(32.0f, 105.0f)
                        _detectedDb.value = currentDb
                        dbSum += currentDb
                        if (currentDb > maxDbObserved) maxDbObserved = currentDb

                        // Real-time 32-band FFT spectrum
                        val spectrum = AcousticSpectrumAnalyzer.analyze(
                            samples = cleanSamples,
                            length = readSize,
                            sampleRate = sampleRate
                        )
                        _spectrumBands.value = spectrum.bands
                        if (spectrum.dominantFrequencyHz > 0f) {
                            _dominantFreqHz.value = spectrum.dominantFrequencyHz
                            dominantFreqSum += spectrum.dominantFrequencyHz
                            dominantFreqSamples++
                        }
                        lowBandSum += spectrum.lowBandRatio
                        midBandSum += spectrum.midBandRatio
                        highBandSum += spectrum.highBandRatio

                        val durationSeconds = readSize.toDouble() / sampleRate
                        val pitchHz = if (durationSeconds > 0.0) zeroCrossings / (2.0 * durationSeconds) else 0.0
                        val currentRpm = if (vehicleType.contains("Electric")) {
                            0
                        } else if (pitchHz in 12.0..260.0) {
                            ((pitchHz * 60.0) / cylinderMultiplier).toInt().coerceIn(550, 6500)
                        } else {
                            0
                        }
                        if (currentRpm > 0) {
                            _detectedRpm.value = currentRpm
                            rpmSum += currentRpm
                            rpmSamples++
                        }

                        crestFactorSum += crestFactor
                        highFreqDiffSum += highFreqEnergy
                        totalEnergySum += sumSq
                        frameCount++

                        val normAmp = ((maxVal / 32768.0).toFloat() * sensitivityGain).coerceIn(0.01f, 1.0f)
                        _amplitudeFlow.value = normAmp
                    }

                    if (_batterySaverMode.value) {
                        delay(45L)
                    }
                }

                try {
                    audioRecord.stop()
                } catch (_: Exception) {}
                audioRecord.release()
                audioRecord = null

                fileOutputStream.flush()
                fileOutputStream.close()
                fileOutputStream = null

                if (scanCancelled) {
                    wavFile.delete()
                    withContext(Dispatchers.Main) {
                        _isScanning.value = false
                        _spectrumBands.value = List(AcousticSpectrumAnalyzer.BAND_COUNT) { 0.06f }
                    }
                    return@launch
                }

                if (rawAudioBytesCount == 0L) {
                    wavFile.delete()
                    throw IllegalStateException("No audio samples were captured from the microphone.")
                }

                writeWavHeaderAtStart(wavFile, rawAudioBytesCount)

                val avgDb = if (frameCount > 0) (dbSum / frameCount).toFloat() else _detectedDb.value
                val avgRpm = if (rpmSamples > 0) (rpmSum / rpmSamples).toInt() else _detectedRpm.value
                val avgCrest = if (frameCount > 0) crestFactorSum / frameCount else 1.0
                val hfRatio = if (totalEnergySum > 1.0) (highFreqDiffSum / totalEnergySum).coerceIn(0.0, 4.0) else 0.0
                val avgDomHz = if (dominantFreqSamples > 0) (dominantFreqSum / dominantFreqSamples).toFloat() else 0f
                val avgLowPct = if (frameCount > 0) ((lowBandSum / frameCount) * 100).toInt() else 0
                val avgMidPct = if (frameCount > 0) ((midBandSum / frameCount) * 100).toInt() else 0
                val avgHighPct = if (frameCount > 0) ((highBandSum / frameCount) * 100).toInt() else 0

                val dspSummary = buildString {
                    append("Avg Sound: ${String.format(Locale.US, "%.1f", avgDb)} dB")
                    append(" | Peak: ${String.format(Locale.US, "%.1f", maxDbObserved)} dB")
                    if (avgRpm > 0) append(" | Est. RPM: $avgRpm RPM")
                    if (avgDomHz > 0f) append(" | Peak Freq: ${avgDomHz.toInt()} Hz")
                    append(" | Spectrum L/M/H: $avgLowPct%/$avgMidPct%/$avgHighPct%")
                    append(" | Crest: ${String.format(Locale.US, "%.2f", avgCrest)}")
                }

                _statusText.value = TranslationManager.getString(context, R.string.status_finalizing)

                val captured = CapturedEngineAudio(
                    wavFile = wavFile,
                    estimatedRpm = avgRpm,
                    averageDb = avgDb,
                    peakDb = maxDbObserved,
                    dominantFreqHz = avgDomHz,
                    crestFactor = avgCrest,
                    highFreqRatio = hfRatio,
                    dspSummary = dspSummary
                )

                completedSuccessfully = true
                withContext(Dispatchers.Main) {
                    _isScanning.value = false
                    _spectrumBands.value = List(AcousticSpectrumAnalyzer.BAND_COUNT) { 0.06f }
                    onAudioCaptured(captured)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("EngineSound", "Scan process failure", e)
                withContext(Dispatchers.Main) {
                    _isScanning.value = false
                    _spectrumBands.value = List(AcousticSpectrumAnalyzer.BAND_COUNT) { 0.06f }
                    onError(e.message ?: "Unable to capture engine audio from microphone.")
                }
            } finally {
                audioRecord?.let { record ->
                    try {
                        if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                            record.stop()
                        }
                    } catch (_: Exception) {}
                    try {
                        record.release()
                    } catch (_: Exception) {}
                }
                audioRecord = null
                try {
                    fileOutputStream?.close()
                } catch (_: Exception) {}
                fileOutputStream = null
                if (!completedSuccessfully) {
                    try {
                        wavFile?.delete()
                    } catch (_: Exception) {}
                }
            }
        }
    }

    fun stopScan(context: Context? = null) {
        if (!_isScanning.value) return
        scanCancelled = true
        _isScanning.value = false
        _amplitudeFlow.value = 0.0f
        _scanProgress.value = 0.0f
        _spectrumBands.value = List(AcousticSpectrumAnalyzer.BAND_COUNT) { 0.06f }
        scanJob?.cancel()
        _statusText.value = context?.let { TranslationManager.getString(it, R.string.status_cancelled) } ?: ""
    }

    private fun writeWavHeaderAtStart(file: File, rawAudioBytesCount: Long) {
        var randomAccessFile: RandomAccessFile? = null
        try {
            randomAccessFile = RandomAccessFile(file, "rw")
            randomAccessFile.seek(0)

            val totalDataLen = rawAudioBytesCount + 36
            val longSampleRate = sampleRate.toLong()
            val channels = 1
            val byteRate = (sampleRate * channels * 16 / 8).toLong()

            val header = ByteArray(44)
            header[0] = 'R'.code.toByte()
            header[1] = 'I'.code.toByte()
            header[2] = 'F'.code.toByte()
            header[3] = 'F'.code.toByte()
            header[4] = (totalDataLen and 0xff).toByte()
            header[5] = ((totalDataLen shr 8) and 0xff).toByte()
            header[6] = ((totalDataLen shr 16) and 0xff).toByte()
            header[7] = ((totalDataLen shr 24) and 0xff).toByte()
            header[8] = 'W'.code.toByte()
            header[9] = 'A'.code.toByte()
            header[10] = 'V'.code.toByte()
            header[11] = 'E'.code.toByte()
            header[12] = 'f'.code.toByte()
            header[13] = 'm'.code.toByte()
            header[14] = 't'.code.toByte()
            header[15] = ' '.code.toByte()
            header[16] = 16
            header[17] = 0
            header[18] = 0
            header[19] = 0
            header[20] = 1
            header[21] = 0
            header[22] = channels.toByte()
            header[23] = 0
            header[24] = (longSampleRate and 0xff).toByte()
            header[25] = ((longSampleRate shr 8) and 0xff).toByte()
            header[26] = ((longSampleRate shr 16) and 0xff).toByte()
            header[27] = ((longSampleRate shr 24) and 0xff).toByte()
            header[28] = (byteRate and 0xff).toByte()
            header[29] = ((byteRate shr 8) and 0xff).toByte()
            header[30] = ((byteRate shr 16) and 0xff).toByte()
            header[31] = ((byteRate shr 24) and 0xff).toByte()
            header[32] = (channels * 2).toByte()
            header[33] = 0
            header[34] = 16
            header[35] = 0
            header[36] = 'd'.code.toByte()
            header[37] = 'a'.code.toByte()
            header[38] = 't'.code.toByte()
            header[39] = 'a'.code.toByte()
            header[40] = (rawAudioBytesCount and 0xff).toByte()
            header[41] = ((rawAudioBytesCount shr 8) and 0xff).toByte()
            header[42] = ((rawAudioBytesCount shr 16) and 0xff).toByte()
            header[43] = ((rawAudioBytesCount shr 24) and 0xff).toByte()

            randomAccessFile.write(header)
        } catch (e: Exception) {
            Log.e("EngineSound", "Error writing WAV header at start of file", e)
        } finally {
            randomAccessFile?.close()
        }
    }

    companion object {
        const val SCAN_DURATION_MS = 8000L
    }
}
