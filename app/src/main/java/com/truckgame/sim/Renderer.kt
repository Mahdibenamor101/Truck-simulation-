package com.truckgame.sim

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

private val GRASS = col(0xFF7FB24A)
private val SHOULDER = col(0xFFB7A57A)
private val ASPHALT = col(0xFF4A4D52)
private val SIDEWALK = col(0xFFBDBDBD)
private val EDGE_LINE = col(0xFFE8E8E8)

class Renderer(private val game: Game) {
    var camX = 0f
    var camY = 0f
    var camRot = 0f
    var zoom = 1f
    var scale = 10f
    private var inited = false
    private var time = 0f
    val matrix = Matrix()
    private val pt = FloatArray(2)
    private var viewR = 100f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.35f
        color = col(0xFFF5F5F5)
        pathEffect = DashPathEffect(floatArrayOf(4f, 6f), 0f)
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val beam = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            0f, 0f, 40f,
            intArrayOf(Color.argb(150, 255, 244, 200), Color.argb(0, 255, 244, 200)),
            null, Shader.TileMode.CLAMP
        )
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(Color.argb(120, 255, 210, 140), Color.argb(0, 255, 210, 140)),
            null, Shader.TileMode.CLAMP
        )
    }
    private val rect = RectF()
    private val beamPath = Path().apply {
        moveTo(0f, -0.8f)
        lineTo(40f, -12f)
        lineTo(40f, 12f)
        lineTo(0f, 0.8f)
        close()
    }

    fun update(dt: Float, w: Int, h: Int, u: Float) {
        time += dt
        val t = game.truck
        val fx = cos(t.h)
        val fy = sin(t.h)
        val look = t.v * 0.6f
        val tx = t.x + fx * (3f + look)
        val ty = t.y + fy * (3f + look)
        val targetRot = if (game.camMode == 1) 0f else -90f - t.h * RAD2DEG
        if (!inited) {
            camX = tx
            camY = ty
            camRot = targetRot
            inited = true
        }
        val k = min(1f, dt * 4f)
        camX = lerpF(camX, tx, k)
        camY = lerpF(camY, ty, k)
        camRot += wrapDeg(targetRot - camRot) * min(1f, dt * 3f)
        val base = if (game.camMode == 2) 0.55f else 1f
        val tz = base / (1f + abs(t.v) / 40f)
        zoom = lerpF(zoom, tz, min(1f, dt * 1.5f))
        scale = u * 5.0f * zoom
        viewR = hypot(w.toFloat(), h.toFloat()) / scale * 0.75f + 20f
    }

    private fun vis(x: Float, y: Float, r: Float) = abs(x - camX) < viewR + r && abs(y - camY) < viewR + r

    private fun visRect(l: Float, t: Float, r: Float, b: Float) =
        r > camX - viewR && l < camX + viewR && b > camY - viewR && t < camY + viewR

    fun darkness(minutes: Float): Float {
        val hr = (minutes % 1440f) / 60f
        return when {
            hr < 5f -> 0.62f
            hr < 7f -> 0.62f * (7f - hr) / 2f
            hr < 18.5f -> 0f
            hr < 21f -> 0.62f * (hr - 18.5f) / 2.5f
            else -> 0.62f
        }
    }

    fun draw(c: Canvas, w: Int, h: Int, u: Float) {
        val world = game.world
        c.drawColor(GRASS)

        val sh = game.shake
        val sx = if (sh > 0f) (Math.random().toFloat() - 0.5f) * sh * 8f * u else 0f
        val sy = if (sh > 0f) (Math.random().toFloat() - 0.5f) * sh * 8f * u else 0f
        matrix.reset()
        matrix.postTranslate(-camX, -camY)
        matrix.postScale(scale, scale)
        matrix.postRotate(camRot)
        matrix.postTranslate(w / 2f + sx, h * 0.42f + sy)

        c.save()
        c.concat(matrix)

        // Farmland.
        for (f in world.fields) {
            val r = f.rect
            if (!visRect(r.left, r.top, r.right, r.bottom)) continue
            fill.color = f.color
            c.drawRect(r, fill)
        }

        // Roads: shoulder, edge lines, asphalt, center dashes.
        stroke.color = SHOULDER
        stroke.strokeWidth = ROAD_HALF * 2f + 3f
        for (r in world.roads) if (visRect(r.minX, r.minY, r.maxX, r.maxY)) c.drawPath(r.path, stroke)
        for (city in world.cities) {
            if (!vis(city.x, city.y, PLAZA_HALF)) continue
            fill.color = SIDEWALK
            c.drawRect(city.x - PLAZA_HALF - 4f, city.y - PLAZA_HALF - 4f, city.x + PLAZA_HALF + 4f, city.y + PLAZA_HALF + 4f, fill)
        }
        stroke.color = EDGE_LINE
        stroke.strokeWidth = ROAD_HALF * 2f
        for (r in world.roads) if (visRect(r.minX, r.minY, r.maxX, r.maxY)) c.drawPath(r.path, stroke)
        stroke.color = ASPHALT
        stroke.strokeWidth = ROAD_HALF * 2f - 0.8f
        for (r in world.roads) if (visRect(r.minX, r.minY, r.maxX, r.maxY)) c.drawPath(r.path, stroke)
        for (r in world.roads) if (visRect(r.minX, r.minY, r.maxX, r.maxY)) c.drawPath(r.path, dash)

        // City squares with depot and fuel station.
        val job = game.job
        for (city in world.cities) {
            if (!vis(city.x, city.y, PLAZA_HALF)) continue
            fill.color = ASPHALT
            c.drawRect(city.x - PLAZA_HALF, city.y - PLAZA_HALF, city.x + PLAZA_HALF, city.y + PLAZA_HALF, fill)
            drawZone(c, city.depot, col(0xFFFFC107), job?.to === city)
            drawZone(c, city.fuel, col(0xFF4CAF50), false)
            // fuel pumps
            fill.color = col(0xFFECEFF1)
            val fz = city.fuel
            for (i in 0..2) {
                val px = fz.left + 8f + i * 15f
                c.drawRect(px, fz.top + 2f, px + 3f, fz.top + 5f, fill)
            }
            // fuel station canopy outline
            stroke.color = col(0x88FFFFFF)
            stroke.strokeWidth = 0.4f
            c.drawRect(fz.left + 3f, fz.top + 6f, fz.right - 3f, fz.bottom - 6f, stroke)
            // depot loading docks
            fill.color = col(0xFF757575)
            val dz = city.depot
            c.drawRect(dz.left, dz.top - 6f, dz.right, dz.top - 1f, fill)
            fill.color = col(0xFF424242)
            var dx = dz.left + 4f
            while (dx < dz.right - 6f) {
                c.drawRect(dx, dz.top - 2f, dx + 4f, dz.top - 1f, fill)
                dx += 9f
            }
        }

        drawYard(c)

        // GPS route.
        if (game.route.isNotEmpty()) {
            stroke.color = col(0x8800E5FF)
            stroke.strokeWidth = 2.4f
            for (r in game.route) if (visRect(r.minX, r.minY, r.maxX, r.maxY)) c.drawPath(r.path, stroke)
        }

        // Shadows then trees/buildings.
        fill.color = col(0x33000000)
        for (o in world.obstacles) {
            if (!vis(o.x, o.y, 20f)) continue
            if (o.tree) c.drawCircle(o.x + o.r * 0.5f, o.y + o.r * 0.6f, o.r, fill)
            else c.drawRect(o.x - o.hw + 2.5f, o.y - o.hh + 3f, o.x + o.hw + 2.5f, o.y + o.hh + 3f, fill)
        }
        for (o in world.obstacles) {
            if (!vis(o.x, o.y, 20f)) continue
            if (o.tree) {
                fill.color = o.color
                c.drawCircle(o.x, o.y, o.r, fill)
                fill.color = col(0x3366BB6A)
                c.drawCircle(o.x - o.r * 0.25f, o.y - o.r * 0.3f, o.r * 0.6f, fill)
            } else {
                fill.color = o.color
                c.drawRect(o.x - o.hw, o.y - o.hh, o.x + o.hw, o.y + o.hh, fill)
                fill.color = col(0x22FFFFFF)
                c.drawRect(o.x - o.hw + 1.2f, o.y - o.hh + 1.2f, o.x + o.hw - 1.2f, o.y + o.hh - 1.2f, fill)
                fill.color = col(0x55000000)
                c.drawRect(o.x - 1.5f, o.y - 1f, o.x + 1.5f, o.y + 1f, fill)
            }
        }

        // Vehicles.
        for (car in game.traffic.cars) if (vis(car.x, car.y, 5f)) drawCar(c, car)
        drawTruck(c)

        // Night.
        val dark = if (game.lesson != null) 0f else darkness(game.timeMin)
        if (dark > 0.01f) {
            c.drawColor(Color.argb((dark * 255).toInt(), 8, 12, 35))
            for (city in world.cities) {
                if (!vis(city.x, city.y, PLAZA_HALF)) continue
                for (ix in -1..1 step 2) for (iy in -1..1 step 2) {
                    drawGlow(c, city.x + ix * (PLAZA_HALF - 6f), city.y + iy * (PLAZA_HALF - 6f), 26f)
                }
                drawGlow(c, city.depot.centerX(), city.depot.centerY(), 30f)
                drawGlow(c, city.fuel.centerX(), city.fuel.centerY(), 26f)
            }
            for (car in game.traffic.cars) {
                if (!vis(car.x, car.y, 30f)) continue
                c.save()
                c.translate(car.x, car.y)
                c.rotate(car.h * RAD2DEG)
                c.translate(2.2f, 0f)
                c.scale(0.6f, 0.6f)
                c.drawPath(beamPath, beam)
                c.restore()
            }
            if (game.lights) {
                val t = game.truck
                c.save()
                c.translate(t.x, t.y)
                c.rotate(t.h * RAD2DEG)
                c.translate(5.4f, 0f)
                c.drawPath(beamPath, beam)
                c.restore()
            }
        }
        c.restore()

        // City names (screen space, always upright).
        text.textSize = 13f * u
        for (city in world.cities) {
            if (!vis(city.x, city.y, PLAZA_HALF + 40f)) continue
            pt[0] = city.x
            pt[1] = city.y
            matrix.mapPoints(pt)
            text.color = col(0xAA000000)
            c.drawText(city.name.uppercase(), pt[0] + 1.5f * u, pt[1] + 1.5f * u, text)
            text.color = Color.WHITE
            c.drawText(city.name.uppercase(), pt[0], pt[1], text)
        }
    }

    private fun drawYard(c: Canvas) {
        if (!visRect(YARD_X, YARD_Y, YARD_X + YARD_W, YARD_Y + YARD_H)) return
        fill.color = SIDEWALK
        c.drawRect(YARD_X - 4f, YARD_Y - 4f, YARD_X + YARD_W + 4f, YARD_Y + YARD_H + 4f, fill)
        fill.color = col(0xFF55595E)
        c.drawRect(YARD_X, YARD_Y, YARD_X + YARD_W, YARD_Y + YARD_H, fill)
        val active = game.lesson
        for (les in LESSONS) {
            val isActive = les === active
            // Lane markings for every exercise; cones only for the active one.
            stroke.color = if (isActive) col(0xFFF5F5F5) else col(0x66F5F5F5)
            stroke.strokeWidth = 0.3f
            for (a in les.areas) c.drawRect(a, stroke)
            drawZone(c, les.goal, col(0xFF66BB6A), isActive)
            if (!isActive) continue
            fill.color = col(0xFFFF6D00)
            for (a in les.areas) {
                var x = a.left
                while (x <= a.right) {
                    cone(c, x, a.top, les)
                    cone(c, x, a.bottom, les)
                    x += 5f
                }
                var y = a.top
                while (y <= a.bottom) {
                    cone(c, a.left, y, les)
                    cone(c, a.right, y, les)
                    y += 5f
                }
            }
            // Ideal path of the trailer axle (dotted).
            fill.color = col(0x8800E5FF)
            val wps = les.waypoints
            val t = game.truck
            var lx = t.hitchX() - cos(t.ta) * Truck.TRAILER_LEN
            var ly = t.hitchY() - sin(t.ta) * Truck.TRAILER_LEN
            for (k in game.coach.waypoint until wps.size / 2) {
                val nx = wps[2 * k]
                val ny = wps[2 * k + 1]
                val d = hypot(nx - lx, ny - ly)
                var s = 2f
                while (s < d) {
                    c.drawCircle(lx + (nx - lx) * s / d, ly + (ny - ly) * s / d, 0.35f, fill)
                    s += 3f
                }
                lx = nx
                ly = ny
            }
        }
    }

    private fun cone(c: Canvas, x: Float, y: Float, les: Lesson) {
        // Skip cones where two areas join (e.g. the dock entrance).
        for (a in les.areas) if (x > a.left + 0.5f && x < a.right - 0.5f && y > a.top + 0.5f && y < a.bottom - 0.5f) return
        c.drawCircle(x, y, 0.45f, fill)
    }

    private fun drawGlow(c: Canvas, x: Float, y: Float, r: Float) {
        c.save()
        c.translate(x, y)
        c.scale(r, r)
        c.drawCircle(0f, 0f, 1f, glow)
        c.restore()
    }

    private fun drawZone(c: Canvas, z: RectF, color: Int, highlight: Boolean) {
        fill.color = (color and 0x00FFFFFF) or (0x40 shl 24)
        c.drawRect(z, fill)
        stroke.color = color
        stroke.strokeWidth = if (highlight) 0.6f + 0.5f * (0.5f + 0.5f * sin(time * 5f)) else 0.6f
        c.drawRect(z, stroke)
        // hatch corners
        stroke.strokeWidth = 0.4f
        c.drawLine(z.left, z.top + 4f, z.left + 4f, z.top, stroke)
        c.drawLine(z.right - 4f, z.bottom, z.right, z.bottom - 4f, stroke)
    }

    private fun drawCar(c: Canvas, car: Car) {
        c.save()
        c.translate(car.x + 0.4f, car.y + 0.5f)
        c.rotate(car.h * RAD2DEG)
        fill.color = col(0x40000000)
        rect.set(-2.2f, -0.92f, 2.2f, 0.92f)
        c.drawRoundRect(rect, 0.5f, 0.5f, fill)
        c.restore()

        c.save()
        c.translate(car.x, car.y)
        c.rotate(car.h * RAD2DEG)
        fill.color = car.color
        rect.set(-2.2f, -0.92f, 2.2f, 0.92f)
        c.drawRoundRect(rect, 0.5f, 0.5f, fill)
        fill.color = car.roofColor
        c.drawRect(-1.1f, -0.75f, 0.5f, 0.75f, fill)
        fill.color = col(0xFF263238)
        c.drawRect(0.5f, -0.78f, 1.15f, 0.78f, fill)
        c.drawRect(-1.6f, -0.72f, -1.1f, 0.72f, fill)
        fill.color = col(0xFFFFF59D)
        c.drawRect(2.05f, -0.8f, 2.2f, -0.45f, fill)
        c.drawRect(2.05f, 0.45f, 2.2f, 0.8f, fill)
        fill.color = col(0xFFC62828)
        c.drawRect(-2.2f, -0.8f, -2.05f, -0.45f, fill)
        c.drawRect(-2.2f, 0.45f, -2.05f, 0.8f, fill)
        c.restore()
    }

    private fun drawTruck(c: Canvas) {
        val t = game.truck
        val job = game.job
        val hx = t.hitchX()
        val hy = t.hitchY()
        val taDeg = t.ta * RAD2DEG
        val hDeg = t.h * RAD2DEG

        // Shadows.
        fill.color = col(0x40000000)
        c.save()
        c.translate(hx + 0.6f, hy + 0.7f)
        c.rotate(taDeg)
        c.drawRect(-12.4f, -1.27f, 1.2f, 1.27f, fill)
        c.restore()
        c.save()
        c.translate(t.x + 0.6f, t.y + 0.7f)
        c.rotate(hDeg)
        c.drawRect(-1.7f, -1.25f, 5.45f, 1.25f, fill)
        c.restore()

        // Tractor (drawn first; the trailer nose sits over the fifth wheel).
        c.save()
        c.translate(t.x, t.y)
        c.rotate(hDeg)
        fill.color = col(0xFF1A1A1A)
        for (ax in floatArrayOf(0f, -1.3f)) {
            c.drawRect(ax - 0.55f, -1.32f, ax + 0.55f, -0.85f, fill)
            c.drawRect(ax - 0.55f, 0.85f, ax + 0.55f, 1.32f, fill)
        }
        for (side in -1..1 step 2) {
            c.save()
            c.translate(4.0f, side * 1.1f)
            c.rotate(t.steer * RAD2DEG)
            c.drawRect(-0.5f, -0.2f, 0.5f, 0.2f, fill)
            c.restore()
        }
        fill.color = col(0xFF37474F)
        c.drawRect(-1.7f, -0.85f, 4.6f, 0.85f, fill)
        fill.color = col(0xFFB0BEC5)
        c.drawRect(1.0f, -1.2f, 2.5f, -0.88f, fill)
        c.drawRect(1.0f, 0.88f, 2.5f, 1.2f, fill)
        fill.color = col(0xFF212121)
        c.drawCircle(0.4f, 0f, 0.75f, fill)
        fill.color = col(0xFFD32F2F)
        rect.set(2.7f, -1.25f, 5.45f, 1.25f)
        c.drawRoundRect(rect, 0.4f, 0.4f, fill)
        fill.color = col(0xFFE57373)
        c.drawRect(2.9f, -1.0f, 4.6f, 1.0f, fill)
        fill.color = col(0xFF263238)
        c.drawRect(4.75f, -1.1f, 5.25f, 1.1f, fill)
        fill.color = col(0xFF111111)
        c.drawRect(4.55f, -1.55f, 4.8f, -1.25f, fill)
        c.drawRect(4.55f, 1.25f, 4.8f, 1.55f, fill)
        fill.color = col(0xFFFFF8E1)
        c.drawRect(5.3f, -1.15f, 5.5f, -0.75f, fill)
        c.drawRect(5.3f, 0.75f, 5.5f, 1.15f, fill)
        fill.color = col(0xFFCFD8DC)
        c.drawCircle(2.55f, -1.05f, 0.18f, fill)
        c.drawCircle(2.55f, 1.05f, 0.18f, fill)
        c.restore()

        // Trailer.
        c.save()
        c.translate(hx, hy)
        c.rotate(taDeg)
        fill.color = col(0xFF1A1A1A)
        for (ax in floatArrayOf(-8.6f, -9.9f, -11.2f)) {
            c.drawRect(ax - 0.55f, -1.32f, ax + 0.55f, -0.9f, fill)
            c.drawRect(ax - 0.55f, 0.9f, ax + 0.55f, 1.32f, fill)
        }
        fill.color = job?.color ?: col(0xFFCFD8DC)
        rect.set(-12.4f, -1.27f, 1.2f, 1.27f)
        c.drawRoundRect(rect, 0.25f, 0.25f, fill)
        stroke.color = col(0x30000000)
        stroke.strokeWidth = 0.12f
        var rx = -11.6f
        while (rx < 0.8f) {
            c.drawLine(rx, -1.2f, rx, 1.2f, stroke)
            rx += 1.4f
        }
        if (job == null) {
            text.textSize = 1.1f
            text.color = col(0x66000000)
            c.save()
            c.rotate(0f)
            c.drawText("EMPTY", -5.6f, 0.4f, text)
            c.restore()
        }
        fill.color = if (t.braking) col(0xFFFF1744) else col(0xFF8E0000)
        c.drawRect(-12.55f, -1.2f, -12.35f, -0.7f, fill)
        c.drawRect(-12.55f, 0.7f, -12.35f, 1.2f, fill)
        if (t.reverse) {
            fill.color = Color.WHITE
            c.drawRect(-12.55f, -0.6f, -12.35f, -0.35f, fill)
            c.drawRect(-12.55f, 0.35f, -12.35f, 0.6f, fill)
        }
        c.restore()
    }
}
