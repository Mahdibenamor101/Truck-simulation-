package com.truckgame.sim

const val PI_F = 3.1415927f
const val TWO_PI_F = 6.2831855f
const val RAD2DEG = 57.29578f

fun col(v: Long): Int = v.toInt()

fun clampF(v: Float, lo: Float, hi: Float): Float = if (v < lo) lo else if (v > hi) hi else v

fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/** Wrap an angle in radians into [-PI, PI]. */
fun wrapAngle(a: Float): Float {
    var r = a
    while (r > PI_F) r -= TWO_PI_F
    while (r < -PI_F) r += TWO_PI_F
    return r
}

/** Wrap an angle in degrees into [-180, 180]. */
fun wrapDeg(a: Float): Float {
    var r = a
    while (r > 180f) r -= 360f
    while (r < -180f) r += 360f
    return r
}

fun formatClock(totalMinutes: Float): String {
    val m = totalMinutes.toInt()
    val day = m / 1440 + 1
    val hh = (m % 1440) / 60
    val mm = m % 60
    return String.format("Day %d  %02d:%02d", day, hh, mm)
}

fun formatTime(totalMinutes: Float): String {
    val m = totalMinutes.toInt() % 1440
    return String.format("%02d:%02d", m / 60, m % 60)
}

fun formatMoney(v: Float): String = "$" + String.format("%,d", v.toInt())
