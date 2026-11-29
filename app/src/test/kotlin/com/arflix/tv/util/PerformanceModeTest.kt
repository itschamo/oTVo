package com.arflix.tv.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PerformanceModeTest {
    private fun tier(mem: Long, lowRam: Boolean = false, cores: Int = 4, gpu: String? = "Mali-G31") =
        PerformanceMode.tierForHardware(mem, lowRam, cores) { gpu }

    @Test fun threeTiersFromRamCpuAndGpu() {
        assertEquals(PerformanceTier.LITE, tier(1_500_000_000L))
        assertEquals(PerformanceTier.LITE, tier(3_000_000_000L, lowRam = true))
        assertEquals(PerformanceTier.LITE, tier(2_000_000_000L, gpu = "Mali-450 MP"))
        assertEquals(PerformanceTier.LITE, tier(2_000_000_000L, cores = 2))
        assertEquals(PerformanceTier.BALANCED, tier(2_000_000_000L))
        assertEquals(PerformanceTier.BALANCED, tier(2_500_000_000L, gpu = "Mali-450 MP"))
        assertEquals(PerformanceTier.FULL, tier(2_900_000_000L))
        assertEquals("Unknown size is never throttled", PerformanceTier.FULL, tier(0L))
    }

    @Test fun gpuIsQueriedOnlyForBorderlineDevices() {
        var queried = false
        PerformanceMode.tierForHardware(3_000_000_000L, false, 8) { queried = true; null }
        PerformanceMode.tierForHardware(1_500_000_000L, false, 8) { queried = true; null }
        assertFalse(queried)
    }
}
