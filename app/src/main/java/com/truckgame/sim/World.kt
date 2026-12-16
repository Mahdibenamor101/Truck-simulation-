package com.truckgame.sim

import android.graphics.Path
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

const val WORLD_W = 6000f
const val WORLD_H = 4200f
const val ROAD_HALF = 7f
const val PLAZA_HALF = 90f
private const val CELL = 50f

class City(val id: Int, val name: String, val x: Float, val y: Float) {
    /** Freight depot: park truck AND trailer inside to take or deliver jobs. */
    val depot = RectF(x + 12f, y - 84f, x + 84f, y - 46f)
    /** Fuel station: stop the tractor inside to refuel. */
    val fuel = RectF(x - 84f, y + 48f, x - 38f, y + 84f)
    val roads = ArrayList<Road>()
    fun inPlaza(px: Float, py: Float) = abs(px - x) < PLAZA_HALF && abs(py - y) < PLAZA_HALF
}

class Road(val id: Int, val a: City, val b: City, val xs: FloatArray, val ys: FloatArray) {
    val n = xs.size
    val cum = FloatArray(n)
    val path = Path()
    val minX: Float
    val minY: Float
    val maxX: Float
    val maxY: Float

    init {
        for (i in 1 until n) cum[i] = cum[i - 1] + hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
        path.moveTo(xs[0], ys[0])
        for (i in 1 until n) path.lineTo(xs[i], ys[i])
        minX = xs.min() - 12f
        maxX = xs.max() + 12f
        minY = ys.min() - 12f
        maxY = ys.max() + 12f
    }

    val length: Float get() = cum[n - 1]

    /** out = [x, y, dirX, dirY] at arc length s (measured from city a). */
    fun sample(s: Float, out: FloatArray) {
        val ss = clampF(s, 0f, length)
        var lo = 0
        var hi = n - 2
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (cum[mid] <= ss) lo = mid else hi = mid - 1
        }
        val i = lo
        val seg = cum[i + 1] - cum[i]
        val dx = xs[i + 1] - xs[i]
        val dy = ys[i + 1] - ys[i]
        val t = if (seg > 1e-4f) (ss - cum[i]) / seg else 0f
        out[0] = xs[i] + dx * t
        out[1] = ys[i] + dy * t
        val inv = if (seg > 1e-4f) 1f / seg else 0f
        out[2] = dx * inv
        out[3] = dy * inv
    }

    fun other(c: City): City = if (c === a) b else a
}

class Obstacle(
    val tree: Boolean,
    val x: Float,
    val y: Float,
    val r: Float,
    val hw: Float,
    val hh: Float,
    val color: Int
)

class Field(val rect: RectF, val color: Int)

class World {
    val cities = listOf(
        City(0, "Northport", 1200f, 600f),
        City(1, "Ironvale", 3200f, 520f),
        City(2, "Summit", 5200f, 900f),
        City(3, "Cedar Falls", 700f, 2300f),
        City(4, "Redrock", 2900f, 2100f),
        City(5, "Lakeside", 4900f, 2700f),
        City(6, "Bayview", 1700f, 3650f),
        City(7, "Dustwell", 4000f, 3650f)
    )
    val roads = ArrayList<Road>()
    val obstacles = ArrayList<Obstacle>()
    val fields = ArrayList<Field>()

    private val cols = ceil(WORLD_W / CELL).toInt()
    private val rows = ceil(WORLD_H / CELL).toInt()
    private val grid = Array(cols * rows) { ArrayList<Obstacle>(2) }

    // Spatial hash of road segments for fast "is this near a road" queries.
    private val segCell = 100f
    private val segCols = ceil(WORLD_W / segCell).toInt()
    private val segRows = ceil(WORLD_H / segCell).toInt()
    private val segGrid = Array(segCols * segRows) { IntArray(0) }

    /** Results of the last [nearestRoad] query. */
    var qRoad: Road? = null
    var qS = 0f

    init {
        val rng = Random(1337)
        val edges = arrayOf(
            intArrayOf(0, 1), intArrayOf(1, 2), intArrayOf(0, 3), intArrayOf(1, 4),
            intArrayOf(2, 5), intArrayOf(3, 4), intArrayOf(4, 5), intArrayOf(3, 6),
            intArrayOf(4, 6), intArrayOf(4, 7), intArrayOf(6, 7), intArrayOf(7, 5)
        )
        for ((i, e) in edges.withIndex()) {
            val r = buildRoad(i, cities[e[0]], cities[e[1]], rng)
            roads.add(r)
            r.a.roads.add(r)
            r.b.roads.add(r)
        }
        buildSegGrid()
        genFields(rng)
        genBuildings(rng)
        genTrees(rng)
    }

    private fun buildRoad(id: Int, a: City, b: City, rng: Random): Road {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = hypot(dx, dy)
        val px = -dy / len
        val py = dx / len
        val o1 = (rng.nextFloat() - 0.5f) * 0.36f * len
        val o2 = (rng.nextFloat() - 0.5f) * 0.36f * len
        val c1x = a.x + dx / 3f + px * o1
        val c1y = a.y + dy / 3f + py * o1
        val c2x = a.x + dx * 2f / 3f + px * o2
        val c2y = a.y + dy * 2f / 3f + py * o2
        val count = max(8, (len / 12f).toInt())
        val xs = FloatArray(count + 1)
        val ys = FloatArray(count + 1)
        for (i in 0..count) {
            val t = i.toFloat() / count
            val mt = 1f - t
            val bx = mt * mt * mt * a.x + 3f * mt * mt * t * c1x + 3f * mt * t * t * c2x + t * t * t * b.x
            val by = mt * mt * mt * a.y + 3f * mt * mt * t * c1y + 3f * mt * t * t * c2y + t * t * t * b.y
            xs[i] = clampF(bx, 60f, WORLD_W - 60f)
            ys[i] = clampF(by, 60f, WORLD_H - 60f)
        }
        return Road(id, a, b, xs, ys)
    }

    private fun buildSegGrid() {
        val lists = Array(segCols * segRows) { ArrayList<Int>() }
        val margin = 50f
        for ((ri, r) in roads.withIndex()) {
            for (i in 0 until r.n - 1) {
                val x0 = minOf(r.xs[i], r.xs[i + 1]) - margin
                val x1 = maxOf(r.xs[i], r.xs[i + 1]) + margin
                val y0 = minOf(r.ys[i], r.ys[i + 1]) - margin
                val y1 = maxOf(r.ys[i], r.ys[i + 1]) + margin
                val cx0 = (x0 / segCell).toInt().coerceIn(0, segCols - 1)
                val cx1 = (x1 / segCell).toInt().coerceIn(0, segCols - 1)
                val cy0 = (y0 / segCell).toInt().coerceIn(0, segRows - 1)
                val cy1 = (y1 / segCell).toInt().coerceIn(0, segRows - 1)
                for (gy in cy0..cy1) for (gx in cx0..cx1) lists[gy * segCols + gx].add((ri shl 16) or i)
            }
        }
        for (k in lists.indices) segGrid[k] = lists[k].toIntArray()
    }

    /** Fast check whether (px, py) is within [maxD] (<= 50 m) of a road centerline. */
    fun nearRoad(px: Float, py: Float, maxD: Float): Boolean {
        val gx = (px / segCell).toInt()
        val gy = (py / segCell).toInt()
        if (gx < 0 || gy < 0 || gx >= segCols || gy >= segRows) return false
        val md2 = maxD * maxD
        for (code in segGrid[gy * segCols + gx]) {
            val r = roads[code ushr 16]
            val i = code and 0xFFFF
            val ax = r.xs[i]
            val ay = r.ys[i]
            val vx = r.xs[i + 1] - ax
            val vy = r.ys[i + 1] - ay
            val l2 = vx * vx + vy * vy
            val t = if (l2 > 0f) clampF(((px - ax) * vx + (py - ay) * vy) / l2, 0f, 1f) else 0f
            val dx = ax + vx * t - px
            val dy = ay + vy * t - py
            if (dx * dx + dy * dy < md2) return true
        }
        return false
    }

    private fun genFields(rng: Random) {
        val colors = longArrayOf(0xFF86B84E, 0xFF92C25A, 0xFF76A844, 0xFFA9C97A, 0xFFC9B873, 0xFF9DB862)
        repeat(150) {
            val w = 80f + rng.nextFloat() * 260f
            val h = 80f + rng.nextFloat() * 260f
            val x = rng.nextFloat() * (WORLD_W - w)
            val y = rng.nextFloat() * (WORLD_H - h)
            fields.add(Field(RectF(x, y, x + w, y + h), col(colors[rng.nextInt(colors.size)])))
        }
    }

    private fun genBuildings(rng: Random) {
        val colors = longArrayOf(
            0xFF8D6E63, 0xFF78909C, 0xFFB0BEC5, 0xFFBCAAA4,
            0xFF9E9E9E, 0xFFD7CCC8, 0xFF607D8B, 0xFFA1887F, 0xFFCFD8DC
        )
        for (c in cities) {
            repeat(110) {
                val ang = rng.nextFloat() * TWO_PI_F
                val rad = PLAZA_HALF + 16f + rng.nextFloat() * 180f
                val x = c.x + cos(ang) * rad
                val y = c.y + sin(ang) * rad
                val hw = 6f + rng.nextFloat() * 12f
                val hh = 6f + rng.nextFloat() * 12f
                if (x - hw < 20f || y - hh < 20f || x + hw > WORLD_W - 20f || y + hh > WORLD_H - 20f) return@repeat
                if (inYard(x, y, 30f + hw)) return@repeat
                if (abs(x - c.x) < PLAZA_HALF + hw + 6f && abs(y - c.y) < PLAZA_HALF + hh + 6f) return@repeat
                if (nearRoad(x, y, ROAD_HALF + hypot(hw, hh) + 4f)) return@repeat
                if (overlapsAny(x, y, hw + 4f, hh + 4f)) return@repeat
                addObstacle(Obstacle(false, x, y, 0f, hw, hh, col(colors[rng.nextInt(colors.size)])))
            }
        }
    }

    private fun genTrees(rng: Random) {
        val colors = longArrayOf(0xFF2E7D32, 0xFF33691E, 0xFF388E3C, 0xFF1B5E20, 0xFF558B2F)
        fun tryTree(x: Float, y: Float) {
            if (x < 30f || y < 30f || x > WORLD_W - 30f || y > WORLD_H - 30f) return
            if (inYard(x, y, 25f)) return
            for (c in cities) if (abs(x - c.x) < 280f && abs(y - c.y) < 280f) return
            if (nearRoad(x, y, ROAD_HALF + 9f)) return
            val r = 1.6f + rng.nextFloat() * 1.8f
            if (overlapsAny(x, y, r + 1f, r + 1f)) return
            addObstacle(Obstacle(true, x, y, r, r, r, col(colors[rng.nextInt(colors.size)])))
        }
        // forests
        repeat(28) {
            val fx = rng.nextFloat() * WORLD_W
            val fy = rng.nextFloat() * WORLD_H
            val spread = 50f + rng.nextFloat() * 90f
            repeat(70) {
                val a = rng.nextFloat() * TWO_PI_F
                val d = sqrt(rng.nextFloat()) * spread
                tryTree(fx + cos(a) * d, fy + sin(a) * d)
            }
        }
        // scattered trees
        repeat(1800) { tryTree(rng.nextFloat() * WORLD_W, rng.nextFloat() * WORLD_H) }
    }

    private fun cellRange(lo: Float, hi: Float, count: Int): IntRange {
        val a = (lo / CELL).toInt().coerceIn(0, count - 1)
        val b = (hi / CELL).toInt().coerceIn(0, count - 1)
        return a..b
    }

    private fun addObstacle(o: Obstacle) {
        obstacles.add(o)
        for (gy in cellRange(o.y - o.hh, o.y + o.hh, rows))
            for (gx in cellRange(o.x - o.hw, o.x + o.hw, cols))
                grid[gy * cols + gx].add(o)
    }

    private fun overlapsAny(x: Float, y: Float, ex: Float, ey: Float): Boolean {
        for (gy in cellRange(y - ey, y + ey, rows))
            for (gx in cellRange(x - ex, x + ex, cols))
                for (o in grid[gy * cols + gx])
                    if (abs(o.x - x) < o.hw + ex && abs(o.y - y) < o.hh + ey) return true
        return false
    }

    /** True if a circle overlaps a tree, a building or the world border. */
    fun hitCircle(px: Float, py: Float, rad: Float): Boolean {
        if (px - rad < 0f || py - rad < 0f || px + rad > WORLD_W || py + rad > WORLD_H) return true
        for (gy in cellRange(py - rad, py + rad, rows))
            for (gx in cellRange(px - rad, px + rad, cols))
                for (o in grid[gy * cols + gx]) {
                    if (o.tree) {
                        val dx = px - o.x
                        val dy = py - o.y
                        val rr = rad + o.r * 0.6f
                        if (dx * dx + dy * dy < rr * rr) return true
                    } else {
                        val cx = clampF(px, o.x - o.hw, o.x + o.hw)
                        val cy = clampF(py, o.y - o.hh, o.y + o.hh)
                        val dx = px - cx
                        val dy = py - cy
                        if (dx * dx + dy * dy < rad * rad) return true
                    }
                }
        return false
    }

    /** Distance to the nearest road centerline; also sets [qRoad] and [qS]. */
    fun nearestRoad(px: Float, py: Float): Float {
        var best2 = Float.MAX_VALUE
        qRoad = null
        qS = 0f
        for (r in roads) {
            val bx = max(max(r.minX - px, 0f), px - r.maxX)
            val by = max(max(r.minY - py, 0f), py - r.maxY)
            if (best2 != Float.MAX_VALUE && bx * bx + by * by > best2) continue
            for (i in 0 until r.n - 1) {
                val ax = r.xs[i]
                val ay = r.ys[i]
                val vx = r.xs[i + 1] - ax
                val vy = r.ys[i + 1] - ay
                val l2 = vx * vx + vy * vy
                var t = if (l2 > 0f) ((px - ax) * vx + (py - ay) * vy) / l2 else 0f
                t = clampF(t, 0f, 1f)
                val dx = ax + vx * t - px
                val dy = ay + vy * t - py
                val d2 = dx * dx + dy * dy
                if (d2 < best2) {
                    best2 = d2
                    qRoad = r
                    qS = r.cum[i] + t * (r.cum[i + 1] - r.cum[i])
                }
            }
        }
        return sqrt(best2)
    }

    fun cityAt(px: Float, py: Float): City? {
        for (c in cities) if (c.inPlaza(px, py)) return c
        return null
    }

    fun isPaved(px: Float, py: Float): Boolean {
        if (inYard(px, py)) return true
        if (cityAt(px, py) != null) return true
        return nearRoad(px, py, ROAD_HALF + 1.5f)
    }

    fun nearestCity(px: Float, py: Float): City {
        var best = cities[0]
        var bd = Float.MAX_VALUE
        for (c in cities) {
            val d = hypot(c.x - px, c.y - py)
            if (d < bd) { bd = d; best = c }
        }
        return best
    }

    /**
     * Dijkstra over the city graph. [startCosts] holds the initial cost of each city
     * (Float.MAX_VALUE = not a start). Fills [prevRoad] and returns the cost to [target].
     */
    fun shortest(startCosts: FloatArray, target: City, prevRoad: Array<Road?>): Float {
        val n = cities.size
        val dist = startCosts.copyOf()
        val done = BooleanArray(n)
        for (iter in 0 until n) {
            var u = -1
            var best = Float.MAX_VALUE
            for (i in 0 until n) if (!done[i] && dist[i] < best) { best = dist[i]; u = i }
            if (u < 0) break
            done[u] = true
            for (rd in cities[u].roads) {
                val v = rd.other(cities[u]).id
                val nd = dist[u] + rd.length
                if (nd < dist[v]) { dist[v] = nd; prevRoad[v] = rd }
            }
        }
        return dist[target.id]
    }

    fun routeLength(a: City, b: City): Float {
        val start = FloatArray(cities.size) { Float.MAX_VALUE }
        start[a.id] = 0f
        return shortest(start, b, arrayOfNulls(cities.size))
    }
}
