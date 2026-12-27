package br.edu.iffar.biovision.data.local.audio

import org.jtransforms.fft.FloatFFT_1D
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

/**
 * Calcula uma coluna do espectrograma usando FFT real, com frequencias
 * agrupadas em bandas visiveis de 0 a 12 kHz.
 */
object SpectrumAnalyzer {
    const val SAMPLE_RATE = 48_000
    const val FFT_SIZE = 2_048
    const val DISPLAY_BINS = 96
    const val MAX_FREQUENCY_HZ = 12_000

    private const val MIN_DB = -90f
    private const val MAX_DB = -10f
    private val fft = FloatFFT_1D(FFT_SIZE.toLong())
    private val hannWindow = FloatArray(FFT_SIZE) { index ->
        (0.5 - 0.5 * kotlin.math.cos(2.0 * Math.PI * index / (FFT_SIZE - 1))).toFloat()
    }

    /**
     * Retorna uma coluna normalizada do espectrograma. O indice do valor nao
     * e uma frequencia arbitraria: ele representa uma banda real em Hz.
     */
    @Synchronized
    fun column(samples: ShortArray, count: Int): FloatArray {
        if (count <= 0) return FloatArray(DISPLAY_BINS)

        val transform = FloatArray(FFT_SIZE * 2)
        val start = max(0, count - FFT_SIZE)
        val available = min(count - start, FFT_SIZE)
        for (index in 0 until available) {
            transform[index] = samples[start + index] / 32768f * hannWindow[index]
        }

        fft.realForwardFull(transform)

        val maxBin = min(FFT_SIZE / 2, (MAX_FREQUENCY_HZ * FFT_SIZE) / SAMPLE_RATE)
        val values = FloatArray(DISPLAY_BINS)
        for (displayBin in values.indices) {
            val bandStart = (displayBin * (maxBin + 1) / DISPLAY_BINS).coerceAtMost(maxBin)
            val bandEnd = (((displayBin + 1) * (maxBin + 1) / DISPLAY_BINS) - 1)
                .coerceIn(bandStart, maxBin)

            var strongestDb = MIN_DB
            for (bin in bandStart..bandEnd) {
                val real = transform[bin * 2].toDouble()
                val imaginary = transform[bin * 2 + 1].toDouble()
                val magnitude = hypot(real, imaginary).toFloat() / (FFT_SIZE / 2f)
                val decibels = (20f * log10(magnitude.coerceAtLeast(1e-6f)))
                    .coerceIn(MIN_DB, MAX_DB)
                if (decibels > strongestDb) strongestDb = decibels
            }
            values[displayBin] = ((strongestDb - MIN_DB) / (MAX_DB - MIN_DB))
                .coerceIn(0f, 1f)
        }
        return values
    }
}
