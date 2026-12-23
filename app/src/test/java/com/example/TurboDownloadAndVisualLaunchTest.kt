package com.example

import com.example.domain.download.ParallelRangeDownloader
import com.example.platform.accessibility.FreefallAccessibilityService
import com.example.platform.applications.InstalledAppsHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TurboDownloadAndVisualLaunchTest {

    @Test
    fun `chunk ranges cover entire file contiguously with zero gaps or overlaps`() {
        val total = 500_000_123L
        val ranges = ParallelRangeDownloader.computeChunkRanges(total, parallelStreams = 8)
        assertEquals(8, ranges.size)
        assertEquals(0L, ranges.first().start)
        assertEquals(total - 1L, ranges.last().end)
        for (i in 1 until ranges.size) {
            assertEquals(ranges[i - 1].end + 1L, ranges[i].start)
        }
        assertEquals(total, ranges.sumOf { it.length })
    }

    @Test
    fun `recommended stream count scales with file size`() {
        assertEquals(1, ParallelRangeDownloader.recommendedStreams(2_000_000L))
        assertEquals(4, ParallelRangeDownloader.recommendedStreams(36_000_000L))
        assertEquals(8, ParallelRangeDownloader.recommendedStreams(480_000_000L))
    }

    @Test
    fun `speed and eta formatter outputs clear human readable labels`() {
        assertEquals("12.5 MB/s", ParallelRangeDownloader.formatSpeed((12.5 * 1024 * 1024).toLong()))
        assertEquals("512 KB/s", ParallelRangeDownloader.formatSpeed(512L * 1024L))
        assertEquals("40s left", ParallelRangeDownloader.formatEta(400_000_000L, 10_000_000L))
        val label = ParallelRangeDownloader.buildSpeedLabel(10_485_760L, 104_857_600L, streams = 8)
        assertTrue(label.contains("8x turbo"))
        assertTrue(label.contains("10.0 MB/s"))
        assertTrue(label.contains("10s left"))
    }

    @Test
    fun `app search terms resolve hindi and english aliases cleanly`() {
        val ytTerms = InstalledAppsHelper.resolveAppSearchTerms("यूट्यूब")
        assertTrue(ytTerms.any { it.equals("YouTube", ignoreCase = true) })
        assertTrue(ytTerms.contains("यूट्यूब"))

        assertTrue(InstalledAppsHelper.isSettingsSubPanel("wifi settings"))
        assertTrue(InstalledAppsHelper.isSettingsSubPanel("ब्लूटूथ"))
        assertFalse(InstalledAppsHelper.isSettingsSubPanel("YouTube"))
    }

    @Test
    fun `visual app icon scorer ranks exact match above prefix word and substring`() {
        val terms = listOf("YouTube", "यूट्यूब")
        assertEquals(100, FreefallAccessibilityService.scoreAppLabelMatch("YouTube", terms))
        assertEquals(80, FreefallAccessibilityService.scoreAppLabelMatch("YouTube Music", terms))
        assertEquals(70, FreefallAccessibilityService.scoreAppLabelMatch("Play YouTube", terms))
        assertEquals(50, FreefallAccessibilityService.scoreAppLabelMatch("MyYouTubeApp", terms))
        assertEquals(0, FreefallAccessibilityService.scoreAppLabelMatch("Calculator", terms))
    }
}
