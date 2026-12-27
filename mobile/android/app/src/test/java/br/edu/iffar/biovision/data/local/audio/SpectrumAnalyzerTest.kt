package br.edu.iffar.biovision.data.local.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertTrue
import org.junit.Test

class SpectrumAnalyzerTest {
    @Test
    fun `sine wave is placed in the expected frequency band`() {
        val targetFrequency = 2_000
        val samples = ShortArray(SpectrumAnalyzer.FFT_SIZE) { index ->
            (sin(2.0 * PI * targetFrequency * index / SpectrumAnalyzer.SAMPLE_RATE) * 20_000)
                .toInt()
                .toShort()
        }

        val column = SpectrumAnalyzer.column(samples, samples.size)
        val peakBand = column.indices.maxBy { column[it] }
        val expectedBand = targetFrequency * SpectrumAnalyzer.DISPLAY_BINS /
            SpectrumAnalyzer.MAX_FREQUENCY_HZ

        assertTrue(abs(peakBand - expectedBand) <= 1)
    }
}
