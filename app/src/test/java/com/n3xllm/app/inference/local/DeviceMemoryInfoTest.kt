package com.n3xllm.app.inference.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceMemoryInfoTest {

    @Test
    fun `recommendedContextLength caps context on low-RAM devices`() {
        val lowRam = DeviceMemoryInfo(
            totalRamBytes = 3L * 1024 * 1024 * 1024,
            availableRamBytes = 1_500L * 1024 * 1024,
            isLowMemory = false
        )
        assertEquals(2048, lowRam.recommendedContextLength(8192, 500L * 1024 * 1024))
    }

    @Test
    fun `checkModelFitWarning warns when model exceeds available RAM`() {
        val tight = DeviceMemoryInfo(
            totalRamBytes = 4L * 1024 * 1024 * 1024,
            availableRamBytes = 1_000L * 1024 * 1024,
            isLowMemory = false
        )
        assertNotNull(tight.checkModelFitWarning(1_500L * 1024 * 1024))
        assertNull(tight.checkModelFitWarning(400L * 1024 * 1024))
    }
}
