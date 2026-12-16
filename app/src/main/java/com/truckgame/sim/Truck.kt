package com.truckgame.sim

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.tan

/**
 * Semi truck (tractor + trailer) using a kinematic bicycle model for the tractor
 * and the classic off-axle hitch model for the trailer. Position (x, y) is the
 * tractor's rear axle; heading h points along +x in local coordinates.
 */
class Truck {
    var x = 0f
    var y = 0f
    var h = 0f
    var v = 0f
    var steer = 0f
    var ta = 0f
    var reverse = false
    var gearNum = 1
    var rpm = 650f
    var fuel = FUEL_CAP
    var damage = 0f
    var cargoMass = 0f
    var braking = false
    var throttleUsed = 0f
    /** Reverse speed limit (lowered during reversing lessons). */
    var revMax = REV_MAX

    companion object {
        const val FUEL_CAP = 400f
        const val WHEELBASE = 4.0f
        const val HITCH = 0.4f
        const val TRAILER_LEN = 10.5f
        const val MAX_STEER = 0.62f
        const val GOVERNOR = 25f      // 90 km/h speed limiter
        const val REV_MAX = 5f        // 18 km/h in reverse
        const val POWER = 330000f     // ~450 hp
        const val MAX_FORCE = 85000f
        const val TRACTOR_MASS = 8500f
        const val TRAILER_MASS = 6500f
        const val MAX_ARTIC = 1.35f   // ~77 degrees before jackknife
        val GEAR_TOP = floatArrayOf(2.5f, 4f, 5.5f, 7.5f, 9.5f, 12f, 14.5f, 17.5f, 21f, 26f)
    }

    val mass: Float get() = TRACTOR_MASS + TRAILER_MASS + cargoMass
    val speedKmh: Float get() = abs(v) * 3.6f

    fun hitchX() = x + cos(h) * HITCH
    fun hitchY() = y + sin(h) * HITCH

    /** Advances the simulation. Returns true if the trailer hit the jackknife limit. */
    fun step(dt: Float, throttleIn: Float, brakeIn: Float, steerIn: Float, offroad: Boolean): Boolean {
        val m = mass
        val speed = abs(v)

        // Steering: less lock at speed, finite steering rate.
        val maxSt = MAX_STEER / (1f + speed / 11f)
        val target = clampF(steerIn, -1f, 1f) * maxSt
        val rate = 1.6f * dt
        steer += clampF(target - steer, -rate, rate)

        // Engine / drivetrain.
        val engineDead = fuel <= 0f || damage >= 100f
        val thr = if (engineDead) 0f else clampF(throttleIn, 0f, 1f)
        throttleUsed = thr
        val engineEff = 1f - damage * 0.004f
        var drive = thr * min(MAX_FORCE, POWER * engineEff / max(speed, 1f))
        if (!reverse && v > GOVERNOR) drive = 0f
        if (reverse && v < -revMax) drive = 0f
        if (reverse) drive = -drive

        // Resistances.
        val crr = if (offroad) 0.07f else 0.009f
        val roll = crr * m * 9.81f
        val aero = 3.4f * v * v + if (offroad) 120f * v * v else 0f
        val engBrake = if (thr < 0.05f) 0.25f * m else 0f
        val brakeF = clampF(brakeIn, 0f, 1f) * m * 6.5f
        braking = brakeIn > 0.05f
        val resist = roll + aero + engBrake + brakeF

        val vFree = v + drive / m * dt
        val dv = resist / m * dt
        v = when {
            vFree > 0f -> max(0f, vFree - dv)
            vFree < 0f -> min(0f, vFree + dv)
            else -> 0f
        }

        // Fuel (scaled up for gameplay).
        val powerFrac = abs(drive * v) / POWER
        fuel = max(0f, fuel - (0.003f + 0.75f * powerFrac + 0.03f * thr) * dt)

        // Kinematics with a lateral-acceleration cap (understeer).
        var hd = v / WHEELBASE * tan(steer)
        val maxLat = 4.5f
        if (speed > 0.1f && abs(v * hd) > maxLat) hd = sign(hd) * maxLat / speed
        x += cos(h) * v * dt
        y += sin(h) * v * dt
        h = wrapAngle(h + hd * dt)

        // Trailer follows the hitch point.
        val hvx = v * cos(h) - hd * HITCH * sin(h)
        val hvy = v * sin(h) + hd * HITCH * cos(h)
        val td = (-hvx * sin(ta) + hvy * cos(ta)) / TRAILER_LEN
        ta = wrapAngle(ta + td * dt)
        var jack = false
        val art = wrapAngle(h - ta)
        if (abs(art) > MAX_ARTIC) {
            ta = wrapAngle(h - sign(art) * MAX_ARTIC)
            jack = true
        }

        // Automatic gearbox + rpm for the gauge and engine sound.
        val targetRpm: Float
        if (reverse) {
            gearNum = -1
            targetRpm = 650f + speed / REV_MAX * 1300f + if (speed < 0.5f) thr * 500f else 0f
        } else {
            var g = 0
            while (g < GEAR_TOP.size - 1 && speed > GEAR_TOP[g]) g++
            gearNum = g + 1
            targetRpm = max(650f + if (speed < 0.5f) thr * 500f else 0f, 2000f * speed / GEAR_TOP[g])
        }
        rpm += (targetRpm - rpm) * min(1f, dt * 8f)
        if (engineDead) rpm += (0f - rpm) * min(1f, dt * 3f)
        return jack
    }

    fun placeAt(px: Float, py: Float, heading: Float) {
        x = px
        y = py
        h = heading
        ta = heading
        v = 0f
        steer = 0f
        reverse = false
    }
}
