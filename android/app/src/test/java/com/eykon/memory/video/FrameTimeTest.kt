package com.eykon.memory.video

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameTimeTest {

    @Test
    fun formatsMinutesSecondsAndTenths() {
        assertEquals("0:00.0", frameTime(0.0))
        assertEquals("0:01.0", frameTime(1.04))
        assertEquals("1:03.4", frameTime(63.4))
        assertEquals("59:59.9", frameTime(3599.9))
    }
}
