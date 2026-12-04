package com.truckgame.sim

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private const val MAX_WHEEL = 2.6f // steering wheel rotation (rad) for full lock

class UiButton(val rect: RectF, val label: String, val color: Int, val action: () -> Unit)

private class CtxAction(val label: String, val color: Int, val action: () -> Unit)

class Hud(private val game: Game) {
    var w = 0
    var h = 0
    var u = 1f

    private var wheelCx = 0f
    private var wheelCy = 0f
    private var wheelR = 0f
    private val gasRect = RectF()
    private val brakeRect = RectF()
    private val miniRect = RectF()
    private val gearRect = RectF()
    var wheelRot = 0f
        private set

    private var wheelPointer = -1
    private var wheelLastAng = 0f
    private var gasPointer = -1
    private var brakePointer = -1
    private var hornPointer = -1
    private var confirmNewGame = false
    private var blink = 0f

    private val buttons = ArrayList<UiButton>()
    private val panelButtons = ArrayList<UiButton>()

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val path = Path()
    private val tmpRect = RectF()
    private val miniMatrix = Matrix()
    private val pt = FloatArray(2)

    fun layout(width: Int, height: Int) {
        w = width
        h = height
        u = min(w, h) / 360f
        wheelR = 62f * u
        wheelCx = 20f * u + wheelR
        wheelCy = h - 16f * u - wheelR
        gasRect.set(w - 20f * u - 52f * u, h - 16f * u - 110f * u, w - 20f * u, h - 16f * u)
        brakeRect.set(gasRect.left - 12f * u - 66f * u, h - 16f * u - 68f * u, gasRect.left - 12f * u, h - 16f * u)
        gearRect.set(brakeRect.left, brakeRect.top - 52f * u, brakeRect.right, brakeRect.top - 12f * u)
        miniRect.set(w - 14f * u - 120f * u, 14f * u, w - 14f * u, 14f * u + 120f * u)
    }

    fun update(dt: Float) {
        blink += dt
        if (wheelPointer < 0) {
            val r = 7f * dt
            wheelRot -= clampF(wheelRot, -r, r)
        }
        game.steerInput = clampF(wheelRot / MAX_WHEEL, -1f, 1f)
        game.horn = hornPointer >= 0 || game.keyHorn
    }

    // ------------------------------------------------------------------ input

    fun onTouch(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                down(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) move(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> up(e.getPointerId(e.actionIndex))
            MotionEvent.ACTION_CANCEL -> releaseAll()
        }
    }

    fun releaseAll() {
        wheelPointer = -1
        gasPointer = -1
        brakePointer = -1
        hornPointer = -1
        game.throttle = 0f
        game.brake = 0f
    }

    private fun down(id: Int, x: Float, y: Float) {
        if (game.modal) {
            if (game.showMap) {
                game.showMap = false
                return
            }
            for (b in panelButtons) if (b.rect.contains(x, y)) {
                b.action()
                return
            }
            return
        }
        for (b in buttons) if (b.rect.contains(x, y)) {
            b.action()
            return
        }
        if (miniRect.contains(x, y)) {
            game.showMap = true
            releaseAll()
            return
        }
        val dw = hypot(x - wheelCx, y - wheelCy)
        if (dw < wheelR * 0.28f) {
            hornPointer = id
            return
        }
        if (!game.tiltMode && dw < wheelR * 1.35f && wheelPointer < 0) {
            wheelPointer = id
            wheelLastAng = atan2(y - wheelCy, x - wheelCx)
            return
        }
        if (hit(gasRect, x, y)) {
            gasPointer = id
            game.throttle = pedalValue(gasRect, y)
            return
        }
        if (hit(brakeRect, x, y)) {
            brakePointer = id
            game.brake = pedalValue(brakeRect, y)
            return
        }
    }

    private fun hit(r: RectF, x: Float, y: Float): Boolean {
        val m = 10f * u
        return x > r.left - m && x < r.right + m && y > r.top - m && y < r.bottom + m
    }

    private fun pedalValue(r: RectF, y: Float): Float {
        val f = 1f - (y - r.top) / r.height()
        return clampF(0.35f + f * 0.9f, 0.35f, 1f)
    }

    private fun move(id: Int, x: Float, y: Float) {
        when (id) {
            wheelPointer -> {
                val a = atan2(y - wheelCy, x - wheelCx)
                val d = wrapAngle(a - wheelLastAng)
                wheelLastAng = a
                // Ignore jitter right at the hub.
                if (hypot(x - wheelCx, y - wheelCy) > wheelR * 0.2f) {
                    wheelRot = clampF(wheelRot + d, -MAX_WHEEL, MAX_WHEEL)
                }
            }
            gasPointer -> game.throttle = pedalValue(gasRect, y)
            brakePointer -> game.brake = pedalValue(brakeRect, y)
        }
    }

    private fun up(id: Int) {
        when (id) {
            wheelPointer -> wheelPointer = -1
            gasPointer -> { gasPointer = -1; game.throttle = 0f }
            brakePointer -> { brakePointer = -1; game.brake = 0f }
            hornPointer -> hornPointer = -1
        }
    }

    // ------------------------------------------------------------------ draw

    private fun textPaint(size: Float, color: Int, align: Paint.Align = Paint.Align.LEFT, bold: Boolean = false): Paint {
        text.textSize = size * u
        text.color = color
        text.textAlign = align
        text.isFakeBoldText = bold
        return text
    }

    private fun panel(r: RectF, color: Int = col(0xB0101418), radius: Float = 8f) {
        fill.color = color
        canvasRef?.drawRoundRect(r, radius * u, radius * u, fill)
    }

    private var canvasRef: Canvas? = null

    private fun addButton(list: ArrayList<UiButton>, l: Float, t: Float, r: Float, b: Float, label: String, color: Int, action: () -> Unit) {
        list.add(UiButton(RectF(l, t, r, b), label, color, action))
    }

    private fun drawButtons(c: Canvas, list: List<UiButton>, size: Float = 12f) {
        for (b in list) {
            fill.color = b.color
            c.drawRoundRect(b.rect, 7f * u, 7f * u, fill)
            stroke.color = col(0x66FFFFFF)
            stroke.strokeWidth = 1.2f * u
            c.drawRoundRect(b.rect, 7f * u, 7f * u, stroke)
            val p = textPaint(size, Color.WHITE, Paint.Align.CENTER, true)
            c.drawText(b.label, b.rect.centerX(), b.rect.centerY() + size * u * 0.36f, p)
        }
    }

    fun draw(c: Canvas) {
        canvasRef = c
        if (game.showMap) {
            drawBigMap(c)
            return
        }

        buildButtons()
        drawMinimap(c)
        drawInfo(c)
        drawSpeedo(c)
        if (game.tiltMode) drawTiltIndicator(c) else drawWheel(c)
        drawPedals(c)
        drawButtons(c, buttons)
        drawHints(c)
        drawMessage(c)

        if (game.showJobs) drawJobs(c)
        else if (game.paused) drawPause(c)
        else panelButtons.clear()
    }

    private fun buildButtons() {
        buttons.clear()
        val g = game
        addButton(buttons, 14f * u, 14f * u, 52f * u, 46f * u, "II", col(0xCC37474F)) {
            g.paused = true
            confirmNewGame = false
            releaseAll()
        }
        val by = miniRect.bottom + 8f * u
        addButton(buttons, miniRect.right - 56f * u, by, miniRect.right, by + 30f * u, "CAM", col(0xCC37474F)) {
            g.camMode = (g.camMode + 1) % 3
            g.say(when (g.camMode) { 0 -> "Camera: follow"; 1 -> "Camera: north up"; else -> "Camera: far" }, 1.5f)
        }
        addButton(buttons, miniRect.left, by, miniRect.left + 56f * u, by + 30f * u, "LIGHT",
            if (g.lights) col(0xCCF9A825) else col(0xCC37474F)) { g.lights = !g.lights }

        val rev = g.truck.reverse
        buttons.add(UiButton(RectF(gearRect), if (rev) "R" else "D", if (rev) col(0xCCC62828) else col(0xCC2E7D32)) {
            g.toggleReverse()
        })

        // Context actions.
        val ctx = ArrayList<CtxAction>()
        val city = g.currentCity
        val job = g.job
        if (city != null && g.inDepot && g.stopped) {
            if (job != null && job.to === city) ctx.add(CtxAction("DELIVER", col(0xEE2E7D32)) { g.deliver() })
            else ctx.add(CtxAction("JOBS", col(0xEE1565C0)) { g.showJobs = true; releaseAll() })
            if (g.truck.damage >= 0.5f) ctx.add(CtxAction("REPAIR " + formatMoney(g.repairCost().toFloat()), col(0xEE6D4C41)) { g.repair() })
        }
        if (g.inFuel && g.stopped && g.truck.fuel < Truck.FUEL_CAP - 1f) {
            ctx.add(CtxAction("REFUEL " + formatMoney(g.refuelCost().toFloat()), col(0xEE00838F)) { g.refuel() })
        }
        if (g.truck.fuel <= 0f || g.truck.damage >= 100f) {
            ctx.add(CtxAction("CALL TOW " + formatMoney(g.towCost.toFloat()), col(0xEEC62828)) { g.tow() })
        }
        val bw = 120f * u
        val bh = 36f * u
        val gap = 10f * u
        val total = ctx.size * bw + (ctx.size - 1) * gap
        var x = w / 2f - total / 2f
        val y = h - 168f * u
        for (a in ctx) {
            addButton(buttons, x, y, x + bw, y + bh, a.label, a.color, a.action)
            x += bw + gap
        }
    }

    private fun drawHints(c: Canvas) {
        val g = game
        val city = g.currentCity ?: return
        val hint = when {
            g.inDepot && !g.stopped -> "Stop to use the depot"
            g.inFuel && !g.stopped -> "Stop to refuel"
            g.inDepot || g.inFuel -> null
            g.job?.to === city -> "Park truck and trailer in the flashing yellow DEPOT"
            g.job == null -> "Park in the yellow DEPOT to find jobs  •  Green = fuel"
            else -> null
        } ?: return
        val p = textPaint(11f, col(0xFFFFF59D), Paint.Align.CENTER, true)
        val tw = p.measureText(hint)
        tmpRect.set(w / 2f - tw / 2f - 10f * u, h - 205f * u, w / 2f + tw / 2f + 10f * u, h - 183f * u)
        panel(tmpRect, col(0x99000000), 6f)
        c.drawText(hint, w / 2f, h - 190f * u, p)
    }

    private fun drawMessage(c: Canvas) {
        if (game.messageT <= 0f || game.message.isEmpty()) return
        val alpha = (min(1f, game.messageT) * 255).toInt()
        val p = textPaint(14f, Color.argb(alpha, 255, 255, 255), Paint.Align.CENTER, true)
        val tw = p.measureText(game.message)
        tmpRect.set(w / 2f - tw / 2f - 14f * u, 14f * u, w / 2f + tw / 2f + 14f * u, 44f * u)
        panel(tmpRect, Color.argb(alpha * 2 / 3, 0, 0, 0), 8f)
        c.drawText(game.message, w / 2f, 34f * u, p)
    }

    private fun drawInfo(c: Canvas) {
        val g = game
        val left = 60f * u
        val job = g.job
        val lines = if (job != null) 4 else 3
        tmpRect.set(left, 14f * u, left + 215f * u, 14f * u + (26f + lines * 15f) * u)
        panel(tmpRect)
        var y = 36f * u
        c.drawText(formatMoney(g.money), left + 10f * u, y, textPaint(17f, if (g.money >= 0) col(0xFF81C784) else col(0xFFE57373), bold = true))
        c.drawText(formatClock(g.timeMin), tmpRect.right - 10f * u, y, textPaint(11f, col(0xFFB0BEC5), Paint.Align.RIGHT))
        y += 17f * u
        if (job != null) {
            c.drawText("${job.cargo}  ${(job.mass / 1000f).toInt()} t  →  ${job.to.name}", left + 10f * u, y, textPaint(11f, Color.WHITE, bold = true))
            y += 15f * u
            val remaining = job.deadline - g.timeMin
            val late = remaining < 0f
            val timeStr = if (late) "LATE" else "${(remaining / 60f).toInt()}h ${(remaining % 60f).toInt()}m left"
            c.drawText("Pay ${formatMoney(job.pay.toFloat())}   •   $timeStr", left + 10f * u, y,
                textPaint(11f, if (late) col(0xFFE57373) else col(0xFFFFE082)))
            y += 15f * u
        } else {
            c.drawText("No job — visit a depot", left + 10f * u, y, textPaint(11f, col(0xFFB0BEC5)))
            y += 15f * u
        }
        val tgt = g.routeTarget
        if (tgt != null) {
            val dist = if (g.currentCity === tgt) "here" else String.format("%.1f km", g.routeDist / 1000f)
            c.drawText("GPS: ${tgt.name}  ($dist)", left + 10f * u, y, textPaint(11f, col(0xFF80DEEA)))
        }
    }

    private fun drawSpeedo(c: Canvas) {
        val t = game.truck
        val r = 46f * u
        val cx = w / 2f
        val cy = h - 14f * u - r
        fill.color = col(0xC0101418)
        c.drawCircle(cx, cy, r, fill)
        // ticks 0..120 km/h over 240 degrees
        stroke.color = col(0xFFB0BEC5)
        for (i in 0..12) {
            val a = Math.toRadians(150.0 + i * 20.0).toFloat()
            val inner = if (i % 2 == 0) r * 0.78f else r * 0.84f
            stroke.strokeWidth = (if (i % 2 == 0) 2f else 1.2f) * u
            c.drawLine(cx + cos(a) * inner, cy + sin(a) * inner, cx + cos(a) * r * 0.92f, cy + sin(a) * r * 0.92f, stroke)
        }
        // rpm arc
        stroke.strokeWidth = 3f * u
        stroke.color = col(0x55FFFFFF)
        tmpRect.set(cx - r * 0.62f, cy - r * 0.62f, cx + r * 0.62f, cy + r * 0.62f)
        c.drawArc(tmpRect, 150f, 240f, false, stroke)
        val rpmFrac = clampF(t.rpm / 2400f, 0f, 1f)
        stroke.color = if (t.rpm > 2000f) col(0xFFFF7043) else col(0xFF4FC3F7)
        c.drawArc(tmpRect, 150f, 240f * rpmFrac, false, stroke)
        // needle
        val sp = clampF(t.speedKmh, 0f, 120f)
        val na = Math.toRadians(150.0 + sp / 120.0 * 240.0).toFloat()
        stroke.color = col(0xFFFF5252)
        stroke.strokeWidth = 2.5f * u
        c.drawLine(cx, cy, cx + cos(na) * r * 0.85f, cy + sin(na) * r * 0.85f, stroke)
        fill.color = col(0xFF263238)
        c.drawCircle(cx, cy, 5f * u, fill)
        c.drawText("${t.speedKmh.toInt()}", cx, cy + r * 0.45f, textPaint(16f, Color.WHITE, Paint.Align.CENTER, true))
        val gear = if (t.reverse) "R" else "D${t.gearNum}"
        c.drawText("$gear  km/h", cx, cy + r * 0.72f, textPaint(8f, col(0xFFB0BEC5), Paint.Align.CENTER))

        // fuel & damage bars
        val bw = 9f * u
        val bh = r * 1.7f
        val top = cy - bh / 2f
        drawBar(c, cx - r - 10f * u - bw, top, bw, bh, t.fuel / Truck.FUEL_CAP,
            if (t.fuel < 60f && (blink % 1f) < 0.5f) col(0xFFFF5252) else col(0xFFFFB300), "F")
        drawBar(c, cx + r + 10f * u, top, bw, bh, t.damage / 100f, col(0xFFE53935), "D")
    }

    private fun drawBar(c: Canvas, x: Float, y: Float, bw: Float, bh: Float, frac: Float, color: Int, label: String) {
        tmpRect.set(x, y, x + bw, y + bh)
        fill.color = col(0xC0101418)
        c.drawRoundRect(tmpRect, 3f * u, 3f * u, fill)
        val f = clampF(frac, 0f, 1f)
        tmpRect.set(x + 1.5f * u, y + bh - (bh - 3f * u) * f - 1.5f * u, x + bw - 1.5f * u, y + bh - 1.5f * u)
        fill.color = color
        c.drawRect(tmpRect, fill)
        c.drawText(label, x + bw / 2f, y - 3f * u, textPaint(9f, Color.WHITE, Paint.Align.CENTER, true))
    }

    private fun drawWheel(c: Canvas) {
        c.save()
        c.translate(wheelCx, wheelCy)
        c.rotate(wheelRot * RAD2DEG)
        stroke.color = col(0xD0222222)
        stroke.strokeWidth = 13f * u
        c.drawCircle(0f, 0f, wheelR - 7f * u, stroke)
        stroke.color = col(0x55FFFFFF)
        stroke.strokeWidth = 2f * u
        c.drawCircle(0f, 0f, wheelR - 1f * u, stroke)
        stroke.color = col(0xD0333333)
        stroke.strokeWidth = 9f * u
        for (a in floatArrayOf(PI_F * 0.5f, PI_F * 1.1f, PI_F * -0.1f)) {
            c.drawLine(0f, 0f, cos(a) * (wheelR - 10f * u), sin(a) * (wheelR - 10f * u), stroke)
        }
        fill.color = col(0xFFFF5252)
        c.drawRect(-3f * u, -wheelR, 3f * u, -wheelR + 13f * u, fill)
        c.restore()
        fill.color = if (game.horn) col(0xFFFFB300) else col(0xE0424242)
        c.drawCircle(wheelCx, wheelCy, wheelR * 0.26f, fill)
        c.drawText("HORN", wheelCx, wheelCy + 3.5f * u, textPaint(8.5f, Color.WHITE, Paint.Align.CENTER, true))
    }

    private fun drawTiltIndicator(c: Canvas) {
        val v = game.tiltValue
        val cw = 120f * u
        val left = wheelCx - cw / 2f
        val by = wheelCy - wheelR * 0.6f
        tmpRect.set(left, by - 7f * u, left + cw, by + 7f * u)
        panel(tmpRect, col(0xC0101418), 6f)
        fill.color = col(0xFF4FC3F7)
        c.drawCircle(wheelCx + v * cw / 2f, by, 8f * u, fill)
        c.drawText("TILT TO STEER", wheelCx, by - 13f * u, textPaint(10f, Color.WHITE, Paint.Align.CENTER, true))
        fill.color = if (game.horn) col(0xFFFFB300) else col(0xE0424242)
        c.drawCircle(wheelCx, wheelCy, wheelR * 0.26f, fill)
        c.drawText("HORN", wheelCx, wheelCy + 3.5f * u, textPaint(8.5f, Color.WHITE, Paint.Align.CENTER, true))
    }

    private fun drawPedals(c: Canvas) {
        drawPedal(c, gasRect, "GAS", gasPointer >= 0, col(0xFF388E3C))
        drawPedal(c, brakeRect, "BRAKE", brakePointer >= 0, col(0xFFC62828))
    }

    private fun drawPedal(c: Canvas, r: RectF, label: String, pressed: Boolean, color: Int) {
        fill.color = if (pressed) color else col(0xC0303030)
        c.drawRoundRect(r, 8f * u, 8f * u, fill)
        stroke.color = col(0x60FFFFFF)
        stroke.strokeWidth = 2f * u
        var y = r.top + 12f * u
        while (y < r.bottom - 20f * u) {
            c.drawLine(r.left + 9f * u, y, r.right - 9f * u, y, stroke)
            y += 9f * u
        }
        c.drawText(label, r.centerX(), r.bottom - 7f * u, textPaint(10f, Color.WHITE, Paint.Align.CENTER, true))
    }

    private fun drawMinimap(c: Canvas) {
        val g = game
        val t = g.truck
        val world = g.world
        val ms = miniRect.width() / 800f
        fill.color = col(0xD0243024)
        c.drawRoundRect(miniRect, 8f * u, 8f * u, fill)

        miniMatrix.reset()
        miniMatrix.postTranslate(-t.x, -t.y)
        miniMatrix.postScale(ms, ms)
        if (g.camMode != 1) miniMatrix.postRotate(-90f - t.h * RAD2DEG)
        miniMatrix.postTranslate(miniRect.centerX(), miniRect.centerY())

        c.save()
        c.clipRect(miniRect)
        c.concat(miniMatrix)
        stroke.color = col(0xFF9E9E9E)
        stroke.strokeWidth = 14f
        for (r in world.roads) c.drawPath(r.path, stroke)
        if (g.route.isNotEmpty()) {
            stroke.color = col(0xFF00E5FF)
            stroke.strokeWidth = 12f
            for (r in g.route) c.drawPath(r.path, stroke)
        }
        fill.color = col(0xFF757575)
        for (city in world.cities) c.drawRect(city.x - PLAZA_HALF, city.y - PLAZA_HALF, city.x + PLAZA_HALF, city.y + PLAZA_HALF, fill)
        fill.color = col(0xFFFFC107)
        for (city in world.cities) c.drawRect(city.depot, fill)
        c.restore()

        // Off-screen target arrow.
        val tgt = g.job?.to ?: g.routeTarget
        if (tgt != null) {
            pt[0] = tgt.depot.centerX()
            pt[1] = tgt.depot.centerY()
            miniMatrix.mapPoints(pt)
            val inside = miniRect.contains(pt[0], pt[1])
            val dx = pt[0] - miniRect.centerX()
            val dy = pt[1] - miniRect.centerY()
            if (!inside) {
                val s = min((miniRect.width() / 2f - 8f * u) / max(abs(dx), 1f), (miniRect.height() / 2f - 8f * u) / max(abs(dy), 1f))
                val ax = miniRect.centerX() + dx * s
                val ay = miniRect.centerY() + dy * s
                drawArrow(c, ax, ay, atan2(dy, dx), 7f * u, col(0xFFFFC107))
            } else {
                stroke.color = col(0xFFFFC107)
                stroke.strokeWidth = 2f * u
                c.drawCircle(pt[0], pt[1], (5f + 2f * sin(blink * 6f)) * u, stroke)
            }
        }

        // Player arrow.
        val ang = if (g.camMode != 1) -PI_F / 2f else t.h
        drawArrow(c, miniRect.centerX(), miniRect.centerY(), ang, 7f * u, Color.WHITE)
        stroke.color = col(0x88FFFFFF)
        stroke.strokeWidth = 1.5f * u
        c.drawRoundRect(miniRect, 8f * u, 8f * u, stroke)
        c.drawText("MAP", miniRect.right - 6f * u, miniRect.bottom - 6f * u, textPaint(8f, col(0xAAFFFFFF), Paint.Align.RIGHT, true))
    }

    private fun drawArrow(c: Canvas, x: Float, y: Float, ang: Float, size: Float, color: Int) {
        path.reset()
        path.moveTo(x + cos(ang) * size, y + sin(ang) * size)
        path.lineTo(x + cos(ang + 2.5f) * size, y + sin(ang + 2.5f) * size)
        path.lineTo(x + cos(ang + PI_F) * size * 0.4f, y + sin(ang + PI_F) * size * 0.4f)
        path.lineTo(x + cos(ang - 2.5f) * size, y + sin(ang - 2.5f) * size)
        path.close()
        fill.color = color
        c.drawPath(path, fill)
        stroke.color = col(0xAA000000)
        stroke.strokeWidth = 1f * u
        c.drawPath(path, stroke)
    }

    private fun drawBigMap(c: Canvas) {
        val g = game
        val world = g.world
        c.drawColor(col(0xF010161C))
        val s = min((w - 40f * u) / WORLD_W, (h - 70f * u) / WORLD_H)
        val ox = (w - WORLD_W * s) / 2f
        val oy = (h - WORLD_H * s) / 2f + 14f * u
        c.save()
        c.translate(ox, oy)
        c.scale(s, s)
        fill.color = col(0xFF4E7A35)
        c.drawRect(0f, 0f, WORLD_W, WORLD_H, fill)
        fill.color = col(0xFF3E6B2A)
        for (o in world.obstacles) if (o.tree) c.drawRect(o.x - 6f, o.y - 6f, o.x + 6f, o.y + 6f, fill)
        stroke.color = col(0xFFBDBDBD)
        stroke.strokeWidth = 28f
        for (r in world.roads) c.drawPath(r.path, stroke)
        if (g.route.isNotEmpty()) {
            stroke.color = col(0xFF00E5FF)
            stroke.strokeWidth = 30f
            for (r in g.route) c.drawPath(r.path, stroke)
        }
        for (city in world.cities) {
            fill.color = col(0xFF9E9E9E)
            c.drawRect(city.x - PLAZA_HALF, city.y - PLAZA_HALF, city.x + PLAZA_HALF, city.y + PLAZA_HALF, fill)
        }
        c.restore()

        for (city in world.cities) {
            val x = ox + city.x * s
            val y = oy + city.y * s
            val isTarget = g.job?.to === city
            if (isTarget) {
                stroke.color = col(0xFFFFC107)
                stroke.strokeWidth = 2.5f * u
                c.drawCircle(x, y, (14f + 3f * sin(blink * 5f)) * u, stroke)
            }
            c.drawText(city.name, x, y - 12f * u, textPaint(11f, if (isTarget) col(0xFFFFC107) else Color.WHITE, Paint.Align.CENTER, true))
        }
        val t = g.truck
        drawArrow(c, ox + t.x * s, oy + t.y * s, t.h, 9f * u, col(0xFFFF5252))
        c.drawText("MAP — tap anywhere to close", w / 2f, 24f * u, textPaint(13f, Color.WHITE, Paint.Align.CENTER, true))
        val job = g.job
        val info = if (job != null) "Deliver ${job.cargo} to ${job.to.name}  •  ${String.format("%.1f", g.routeDist / 1000f)} km by road"
        else "No active job — the blue line leads to the nearest city"
        c.drawText(info, w / 2f, h - 10f * u, textPaint(11f, col(0xFF80DEEA), Paint.Align.CENTER))
    }

    private fun drawJobs(c: Canvas) {
        val g = game
        val city = g.currentCity
        panelButtons.clear()
        if (city == null) {
            g.showJobs = false
            return
        }
        c.drawColor(col(0x88000000))
        val pr = RectF(w * 0.12f, h * 0.08f, w * 0.88f, h * 0.92f)
        panel(pr, col(0xF0182026), 12f)
        c.drawText("Freight Market — ${city.name}", pr.centerX(), pr.top + 28f * u, textPaint(16f, Color.WHITE, Paint.Align.CENTER, true))

        val job = g.job
        var y = pr.top + 44f * u
        val cardH = 50f * u
        if (job != null) {
            c.drawText("You already have a job:", pr.left + 18f * u, y + 14f * u, textPaint(12f, col(0xFFB0BEC5)))
            y += 24f * u
            drawJobCard(c, RectF(pr.left + 14f * u, y, pr.right - 14f * u, y + cardH), job)
            y += cardH + 14f * u
            c.drawText("Deliver it to the ${job.to.name} depot, or cancel it for a penalty.", pr.left + 18f * u, y + 8f * u, textPaint(11f, col(0xFFB0BEC5)))
            y += 22f * u
            addButton(panelButtons, pr.centerX() - 110f * u, y, pr.centerX() + 110f * u, y + 34f * u,
                "Cancel job (-${formatMoney(g.abandonPenalty().toFloat())})", col(0xFFC62828)) { g.abandonJob() }
        } else {
            c.drawText("Tap a job to load the cargo:", pr.left + 18f * u, y + 14f * u, textPaint(12f, col(0xFFB0BEC5)))
            y += 24f * u
            for (j in g.offersFor(city)) {
                val r = RectF(pr.left + 14f * u, y, pr.right - 14f * u, y + cardH)
                drawJobCard(c, r, j)
                panelButtons.add(UiButton(r, "", 0) { g.acceptJob(j) })
                y += cardH + 8f * u
            }
        }
        val close = UiButton(RectF(pr.centerX() - 60f * u, pr.bottom - 44f * u, pr.centerX() + 60f * u, pr.bottom - 12f * u),
            "Close", col(0xFF455A64)) { g.showJobs = false }
        panelButtons.add(close)
        drawButtons(c, panelButtons.filter { it.label.isNotEmpty() })
    }

    private fun drawJobCard(c: Canvas, r: RectF, j: Job) {
        fill.color = col(0xFF263238)
        c.drawRoundRect(r, 8f * u, 8f * u, fill)
        fill.color = j.color
        c.drawRoundRect(RectF(r.left + 8f * u, r.top + 8f * u, r.left + 22f * u, r.bottom - 8f * u), 3f * u, 3f * u, fill)
        val x = r.left + 32f * u
        c.drawText("${j.cargo}  •  ${(j.mass / 1000f).toInt()} t", x, r.top + 20f * u, textPaint(13f, Color.WHITE, bold = true))
        val frag = when {
            j.fragile >= 1f -> "very fragile"
            j.fragile >= 0.6f -> "fragile"
            else -> "sturdy"
        }
        c.drawText("${j.from.name} → ${j.to.name}   ${String.format("%.1f", j.distance / 1000f)} km   by ${formatTime(j.deadline)}   ($frag)",
            x, r.top + 38f * u, textPaint(11f, col(0xFFB0BEC5)))
        c.drawText(formatMoney(j.pay.toFloat()), r.right - 12f * u, r.top + 30f * u, textPaint(16f, col(0xFF81C784), Paint.Align.RIGHT, true))
    }

    private fun drawPause(c: Canvas) {
        val g = game
        panelButtons.clear()
        c.drawColor(col(0x99000000))
        val pw = 280f * u
        val pr = RectF(w / 2f - pw / 2f, h * 0.06f, w / 2f + pw / 2f, h * 0.94f)
        panel(pr, col(0xF0182026), 12f)
        c.drawText("PAUSED", pr.centerX(), pr.top + 28f * u, textPaint(18f, Color.WHITE, Paint.Align.CENTER, true))
        c.drawText("Deliveries: ${g.deliveries}   •   Driven: ${String.format("%.1f", g.odometer / 1000f)} km",
            pr.centerX(), pr.top + 46f * u, textPaint(10.5f, col(0xFFB0BEC5), Paint.Align.CENTER))
        val bh = 32f * u
        val gap = 7f * u
        var y = pr.top + 58f * u
        val l = pr.left + 24f * u
        val r = pr.right - 24f * u
        fun add(label: String, color: Int, action: () -> Unit) {
            addButton(panelButtons, l, y, r, y + bh, label, color, action)
            y += bh + gap
        }
        add("Resume", col(0xFF2E7D32)) { g.paused = false }
        add("Steering: " + if (g.tiltMode) "Tilt" else "Wheel", col(0xFF1565C0)) { g.tiltMode = !g.tiltMode }
        add("Sound: " + if (g.soundOn) "On" else "Off", col(0xFF455A64)) { g.soundOn = !g.soundOn }
        add("Call tow to nearest city (-${formatMoney(g.towCost.toFloat())})", col(0xFF6D4C41)) { g.tow() }
        add(if (confirmNewGame) "Tap again to confirm" else "New game", col(0xFFC62828)) {
            if (confirmNewGame) {
                confirmNewGame = false
                g.newGame()
            } else {
                confirmNewGame = true
            }
        }
        drawButtons(c, panelButtons, 11.5f)
    }
}
