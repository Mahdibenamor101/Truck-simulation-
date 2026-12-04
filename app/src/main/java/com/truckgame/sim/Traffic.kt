package com.truckgame.sim

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

private const val LANE = 3.5f
private const val CAR_R = 1.1f

class Car(var road: Road, var s: Float, var dir: Int, val maxSpeed: Float, val color: Int, val roofColor: Int) {
    var speed = maxSpeed * 0.5f
    var x = 0f
    var y = 0f
    var h = 0f
    /** Seconds spent waiting for the player. */
    var waitT = 0f
    /** While > 0 the car ignores the player (prevents deadlocks at intersections). */
    var ghostT = 0f
}

/** Simple AI traffic that drives on the right-hand lane of the road network. */
class Traffic(private val world: World, count: Int) {
    val cars = ArrayList<Car>()
    private val tmp = FloatArray(4)
    private val rng = Random(7)

    init {
        val colors = longArrayOf(
            0xFFE53935, 0xFF1E88E5, 0xFFFDD835, 0xFF43A047, 0xFFFAFAFA,
            0xFF212121, 0xFF8E24AA, 0xFFFB8C00, 0xFF00ACC1, 0xFF6D4C41
        )
        repeat(count) {
            val r = world.roads[rng.nextInt(world.roads.size)]
            val s = 100f + rng.nextFloat() * max(1f, r.length - 200f)
            val c = col(colors[rng.nextInt(colors.size)])
            val car = Car(r, s, if (rng.nextBoolean()) 1 else -1, 15f + rng.nextFloat() * 8f, c, darken(c))
            place(car)
            cars.add(car)
        }
    }

    private fun darken(c: Int): Int {
        val r = ((c shr 16) and 0xFF) * 3 / 4
        val g = ((c shr 8) and 0xFF) * 3 / 4
        val b = (c and 0xFF) * 3 / 4
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun place(c: Car) {
        val sp = if (c.dir > 0) c.s else c.road.length - c.s
        c.road.sample(sp, tmp)
        val fx = tmp[2] * c.dir
        val fy = tmp[3] * c.dir
        // Lane offset shrinks inside the city square so cars meet at the center.
        val lane = if (c.s < 40f || c.s > c.road.length - 40f) LANE * 0.5f else LANE
        c.x = tmp[0] - fy * lane
        c.y = tmp[1] + fx * lane
        c.h = atan2(fy, fx)
    }

    private fun overlapsPlayer(c: Car, circles: FloatArray, n: Int): Boolean {
        val fx = cos(c.h)
        val fy = sin(c.h)
        for (k in 0 until n) {
            val px = circles[2 * k]
            val py = circles[2 * k + 1]
            if (abs(px - c.x) > 12f || abs(py - c.y) > 12f) continue
            for (o in -1..1 step 2) {
                val dx = px - (c.x + fx * 1.2f * o)
                val dy = py - (c.y + fy * 1.2f * o)
                val rr = CAR_R + PLAYER_R
                if (dx * dx + dy * dy < rr * rr) return true
            }
        }
        return false
    }

    /** True if any car overlaps any of the player's collision circles. */
    fun hitsPlayer(circles: FloatArray, n: Int): Boolean {
        for (c in cars) if (c.ghostT <= 0f && overlapsPlayer(c, circles, n)) return true
        return false
    }

    fun update(dt: Float, circles: FloatArray, n: Int) {
        for (c in cars) {
            var target = c.maxSpeed
            if (c.s < 70f || c.s > c.road.length - 70f) target = min(target, 9f)

            for (o in cars) {
                if (o === c || o.road !== c.road || o.dir != c.dir) continue
                val gap = o.s - c.s
                if (gap > 0f && gap < 35f) target = min(target, max(0f, (gap - 8f) * 0.6f))
            }

            if (c.ghostT > 0f) c.ghostT -= dt
            val ghost = c.ghostT > 0f
            val fx = cos(c.h)
            val fy = sin(c.h)
            var waitingForPlayer = false
            for (k in 0 until n) {
                if (ghost) break
                val dx = circles[2 * k] - c.x
                val dy = circles[2 * k + 1] - c.y
                val along = dx * fx + dy * fy
                val lat = abs(-dx * fy + dy * fx)
                if (along > 0f && along < 10f + c.speed * 1.5f && lat < 3.2f) {
                    target = min(target, max(0f, (along - 6f) * 0.5f))
                    waitingForPlayer = true
                }
            }
            if (waitingForPlayer && c.speed < 0.5f) c.waitT += dt else c.waitT = 0f
            if (c.waitT > 3f) {
                c.waitT = 0f
                c.ghostT = 4f
            }

            c.speed += clampF(target - c.speed, -9f * dt, 3f * dt)
            if (c.speed < 0f) c.speed = 0f

            val wasOverlapping = overlapsPlayer(c, circles, n)
            val oRoad = c.road
            val oS = c.s
            val oDir = c.dir
            val ox = c.x
            val oy = c.y
            val oh = c.h

            c.s += c.speed * dt
            if (c.s >= c.road.length) {
                val city = if (c.dir > 0) c.road.b else c.road.a
                val opts = city.roads
                var nr = opts[rng.nextInt(opts.size)]
                if (nr === c.road && opts.size > 1) nr = opts[(opts.indexOf(nr) + 1) % opts.size]
                c.s -= c.road.length
                c.dir = if (nr.a === city) 1 else -1
                c.road = nr
            }
            place(c)

            // Never drive into the player; wait instead.
            if (!ghost && !wasOverlapping && overlapsPlayer(c, circles, n)) {
                c.road = oRoad
                c.s = oS
                c.dir = oDir
                c.x = ox
                c.y = oy
                c.h = oh
                c.speed = 0f
            }
        }
    }
}
