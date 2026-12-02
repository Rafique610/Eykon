package com.eykon.memory.video

import java.util.Locale
import kotlin.math.roundToLong

/** A frame's second as m:ss.s, the form the frame sheet shows (for example 1:03.4). */
fun frameTime(tS: Double): String {
    val tenths = (tS * 10).roundToLong().coerceAtLeast(0)
    val minutes = tenths / 600
    val seconds = (tenths % 600) / 10
    return String.format(Locale.ENGLISH, "%d:%02d.%d", minutes, seconds, tenths % 10)
}
