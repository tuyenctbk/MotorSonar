package com.soloprono.motorsonar.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class SpectrumFrame(
    val bands: List<Float>,
    val dominantFrequencyHz: Float,
    val lowBandRatio: Float,
    val midBandRatio: Float,
    val highBandRatio: Float
)

/**
 * Pure-Kotlin real-time radix-2 FFT acoustic analyzer for engine audio.
 * Converts raw 16-bit PCM frames into 32 perceptually spaced frequency bands
 * (40 Hz .. 7500 Hz), dominant spectral peak frequency, and low/mid/high band ratios.
 */
object AcousticSpectrumAnalyzer {
    const val FFT_SIZE = 512
    const val BAND_COUNT = 32

    private val hannWindow = DoubleArray(FFT_SIZE) { i ->
        0.5 * (1.0 - cos(2.0 * PI * i / (FFT_SIZE - 1)))
    }

    fun analyze(
        samples: ShortArray,
        length: Int,
        sampleRate: Int = 16000,
        bandCount: Int = BAND_COUNT
    ): SpectrumFrame {
        if (length <= 0) {
            return SpectrumFrame(
                bands = List(bandCount) { 0.05f },
                dominantFrequencyHz = 0f,
                lowBandRatio = 0f,
                midBandRatio = 0f,
                highBandRatio = 0f
            )
        }

        val real = DoubleArray(FFT_SIZE)
        val imag = DoubleArray(FFT_SIZE)
        val copyLen = minOf(length, FFT_SIZE)
        val startOffset = (length - copyLen).coerceAtLeast(0)

        for (i in 0 until copyLen) {
            val normalized = samples[startOffset + i].toDouble() / 32768.0
            real[i] = normalized * hannWindow[i]
        }

        fftInPlace(real, imag)

        val halfBins = FFT_SIZE / 2
        val binResolutionHz = sampleRate.toDouble() / FFT_SIZE
        val magnitudes = DoubleArray(halfBins)
        var maxMag = 0.0
        var peakBin = 0

        var lowEnergy = 0.0
        var midEnergy = 0.0
        var highEnergy = 0.0

        for (bin in 1 until halfBins) {
            val re = real[bin]
            val im = imag[bin]
            val mag = sqrt(re * re + im * im)
            magnitudes[bin] = mag

            val freqHz = bin * binResolutionHz
            if (freqHz in 40.0..6000.0 && mag > maxMag) {
                maxMag = mag
                peakBin = bin
            }

            val power = mag * mag
            when {
                freqHz in 40.0..300.0 -> lowEnergy += power
                freqHz > 300.0 && freqHz <= 2000.0 -> midEnergy += power
                freqHz > 2000.0 && freqHz <= 7500.0 -> highEnergy += power
            }
        }

        val totalEnergy = lowEnergy + midEnergy + highEnergy
        val lowRatio = if (totalEnergy > 1e-9) (lowEnergy / totalEnergy).toFloat() else 0f
        val midRatio = if (totalEnergy > 1e-9) (midEnergy / totalEnergy).toFloat() else 0f
        val highRatio = if (totalEnergy > 1e-9) (highEnergy / totalEnergy).toFloat() else 0f

        val dominantFreq = if (maxMag > 0.01 && peakBin > 0) {
            (peakBin * binResolutionHz).toFloat()
        } else {
            0f
        }

        // Map linear FFT bins to logarithmically spaced perceptual bands (40 Hz -> 7500 Hz)
        val minFreq = 40.0
        val maxFreq = minOf(7500.0, (sampleRate / 2.0) - binResolutionHz)
        val logMin = ln(minFreq)
        val logMax = ln(maxFreq.coerceAtLeast(minFreq + 1.0))

        val bands = MutableList(bandCount) { 0.05f }
        for (b in 0 until bandCount) {
            val fStart = kotlin.math.exp(logMin + (logMax - logMin) * b / bandCount)
            val fEnd = kotlin.math.exp(logMin + (logMax - logMin) * (b + 1) / bandCount)
            val startBin = (fStart / binResolutionHz).toInt().coerceIn(1, halfBins - 1)
            val endBin = (fEnd / binResolutionHz).toInt().coerceIn(startBin, halfBins - 1)

            var peakInBand = 0.0
            for (bin in startBin..endBin) {
                if (magnitudes[bin] > peakInBand) {
                    peakInBand = magnitudes[bin]
                }
            }
            // Convert magnitude to perceptually compressed dB scale [0.05 .. 1.0]
            val db = 20.0 * log10(peakInBand.coerceAtLeast(1e-5))
            val normalized = ((db + 55.0) / 55.0).toFloat().coerceIn(0.05f, 1.0f)
            bands[b] = normalized
        }

        return SpectrumFrame(
            bands = bands,
            dominantFrequencyHz = dominantFreq,
            lowBandRatio = lowRatio,
            midBandRatio = midRatio,
            highBandRatio = highRatio
        )
    }

    private fun fftInPlace(real: DoubleArray, imag: DoubleArray) {
        val n = real.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tmpR = real[i]
                real[i] = real[j]
                real[j] = tmpR
                val tmpI = imag[i]
                imag[i] = imag[j]
                imag[j] = tmpI
            }
        }

        var len = 2
        while (len <= n) {
            val halfLen = len shr 1
            val angle = -2.0 * PI / len
            val wLenR = cos(angle)
            val wLenI = sin(angle)

            var i = 0
            while (i < n) {
                var wR = 1.0
                var wI = 0.0
                for (k in 0 until halfLen) {
                    val uR = real[i + k]
                    val uI = imag[i + k]
                    val vR = real[i + k + halfLen] * wR - imag[i + k + halfLen] * wI
                    val vI = real[i + k + halfLen] * wI + imag[i + k + halfLen] * wR

                    real[i + k] = uR + vR
                    imag[i + k] = uI + vI
                    real[i + k + halfLen] = uR - vR
                    imag[i + k + halfLen] = uI - vI

                    val nextWR = wR * wLenR - wI * wLenI
                    wI = wR * wLenI + wI * wLenR
                    wR = nextWR
                }
                i += len
            }
            len = len shl 1
        }
    }
}
