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
        if (game.lesson == null && miniRect.contains(x, y)) {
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

        val inLesson = game.lesson != null
        buildButtons()
        if (inLesson) {
            drawLessonHud(c)
        } else {
            drawMinimap(c)
            drawInfo(c)
            if (game.truck.reverse) drawArtGauge(c, false)
        }
        drawSpeedo(c)
        if (game.tiltMode) drawTiltIndicator(c) else drawWheel(c)
        drawPedals(c)
        drawButtons(c, buttons)
        if (!inLesson) drawHints(c)
        drawMessage(c)

        when {
            game.theoryPage >= 0 -> drawTheory(c)
            game.showTraining -> drawTrainingMenu(c)
            game.paused -> drawPause(c)
            inLesson && game.lessonState != 1 -> drawLessonPanel(c)
            game.showJobs -> drawJobs(c)
            else -> panelButtons.clear()
        }
    }

    private fun buildButtons() {
        buttons.clear()
        val g = game
        addButton(buttons, 14f * u, 14f * u, 52f * u, 46f * u, "II", col(0xCC37474F)) {
            g.paused = true
            confirmNewGame = false
            releaseAll()
        }
        if (g.lesson != null) buildLessonButtons()
        val by = if (g.lesson != null) 92f * u else miniRect.bottom + 8f * u
        addButton(buttons, miniRect.right - 56f * u, by, miniRect.right, by + 30f * u, "CAM", col(0xCC37474F)) {
            g.camMode = (g.camMode + 1) % 3
            g.say(when (g.camMode) { 0 -> "Camera: follow"; 1 -> "Camera: north up"; else -> "Camera: far" }, 1.5f)
        }
        if (g.lesson == null) addButton(buttons, miniRect.left, by, miniRect.left + 56f * u, by + 30f * u, "LIGHT",
            if (g.lights) col(0xCCF9A825) else col(0xCC37474F)) { g.lights = !g.lights }

        val rev = g.truck.reverse
        buttons.add(UiButton(RectF(gearRect), if (rev) "R" else "D", if (rev) col(0xCCC62828) else col(0xCC2E7D32)) {
            g.toggleReverse()
        })

        // Context actions.
        if (g.lesson != null) return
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
        if (game.lesson != null && game.lessonState == 1) {
            // Green marker: where the coach wants the wheel.
            c.save()
            c.translate(wheelCx, wheelCy)
            c.rotate(game.coach.desiredSteer * MAX_WHEEL * RAD2DEG)
            fill.color = col(0xDD00E676)
            path.reset()
            path.moveTo(0f, -wheelR - 12f * u)
            path.lineTo(-8f * u, -wheelR - 24f * u)
            path.lineTo(8f * u, -wheelR - 24f * u)
            path.close()
            c.drawPath(path, fill)
            c.restore()
        }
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
        if (g.lesson == null) add("École : apprendre la marche arrière", col(0xFF00838F)) {
            g.paused = false
            g.showTraining = true
        } else add("Quitter la leçon", col(0xFF00838F)) {
            g.paused = false
            g.exitLesson()
        }
        if (g.lesson == null) add("Call tow to nearest city (-${formatMoney(g.towCost.toFloat())})", col(0xFF6D4C41)) { g.tow() }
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

    // ================================================================ reversing school UI

    /** Draws text wrapped to [maxW]; returns the y after the last line. */
    private fun drawWrapped(c: Canvas, s: String, x: Float, y0: Float, maxW: Float, size: Float, color: Int, bold: Boolean = false,
                            align: Paint.Align = Paint.Align.LEFT): Float {
        val p = textPaint(size, color, align, bold)
        var y = y0
        var start = 0
        while (start < s.length) {
            var n = p.breakText(s, start, s.length, true, maxW, null)
            if (n <= 0) break
            if (start + n < s.length) {
                val sp = s.lastIndexOf(' ', start + n - 1)
                if (sp > start) n = sp - start + 1
            }
            c.drawText(s.substring(start, start + n).trim(), x, y, p)
            y += size * u * 1.3f
            start += n
        }
        return y
    }

    /** Fits a single line of text into [maxW] by shrinking it. */
    private fun drawFit(c: Canvas, s: String, x: Float, y: Float, maxW: Float, size: Float, color: Int, align: Paint.Align, bold: Boolean) {
        var sz = size
        var p = textPaint(sz, color, align, bold)
        while (p.measureText(s) > maxW && sz > 7f) {
            sz -= 0.5f
            p = textPaint(sz, color, align, bold)
        }
        c.drawText(s, x, y, p)
    }

    /**
     * Small top view of the rig: tractor pointing up, trailer hanging below at articulation
     * [art] (+ = trailer rear swung to the driver's right). [steer] turns the front wheels.
     */
    private fun drawMiniRig(c: Canvas, cx: Float, cy: Float, s: Float, art: Float, steer: Float, trailerColor: Int, alpha: Int = 255) {
        c.save()
        c.translate(cx, cy)
        // trailer
        c.save()
        c.rotate(-art * RAD2DEG)
        fill.color = (trailerColor and 0x00FFFFFF) or (alpha shl 24)
        tmpRect.set(-1.27f * s, -1.2f * s, 1.27f * s, 12.4f * s)
        c.drawRoundRect(tmpRect, 0.3f * s, 0.3f * s, fill)
        if (alpha == 255) {
            fill.color = col(0xFFB71C1C)
            c.drawRect(-1.2f * s, 12.1f * s, -0.6f * s, 12.4f * s, fill)
            c.drawRect(0.6f * s, 12.1f * s, 1.2f * s, 12.4f * s, fill)
        }
        c.restore()
        if (alpha == 255) {
            // front wheels
            fill.color = col(0xFF111111)
            for (side in -1..1 step 2) {
                c.save()
                c.translate(side * 1.1f * s, -3.6f * s)
                c.rotate(steer * 35f)
                c.drawRect(-0.22f * s, -0.5f * s, 0.22f * s, 0.5f * s, fill)
                c.restore()
            }
            // tractor
            fill.color = col(0xFF37474F)
            c.drawRect(-0.85f * s, -4.6f * s, 0.85f * s, 2.1f * s, fill)
            fill.color = col(0xFFD32F2F)
            tmpRect.set(-1.25f * s, -5.05f * s, 1.25f * s, -2.3f * s)
            c.drawRoundRect(tmpRect, 0.4f * s, 0.4f * s, fill)
            fill.color = col(0xFF263238)
            c.drawRect(-1.1f * s, -4.9f * s, 1.1f * s, -4.4f * s, fill)
        }
        c.restore()
    }

    /** A small steering wheel icon rotated by [rot] (radians, + = right). */
    private fun drawMiniWheel(c: Canvas, cx: Float, cy: Float, r: Float, rot: Float, handDot: Boolean = false) {
        c.save()
        c.translate(cx, cy)
        c.rotate(rot * RAD2DEG)
        stroke.color = col(0xFFECEFF1)
        stroke.strokeWidth = r * 0.22f
        c.drawCircle(0f, 0f, r, stroke)
        stroke.strokeWidth = r * 0.16f
        c.drawLine(0f, 0f, -r, 0f, stroke)
        c.drawLine(0f, 0f, r, 0f, stroke)
        c.drawLine(0f, 0f, 0f, r, stroke)
        fill.color = col(0xFFFF5252)
        c.drawCircle(0f, -r, r * 0.2f, fill)
        if (handDot) {
            fill.color = col(0xFFFFC107)
            c.drawCircle(0f, r, r * 0.28f, fill)
        }
        c.restore()
    }

    private fun drawSideArrow(c: Canvas, x: Float, y: Float, dir: Int, color: Int, size: Float) {
        stroke.color = color
        stroke.strokeWidth = size * 0.22f
        val x2 = x + dir * size
        c.drawLine(x, y, x2, y, stroke)
        c.drawLine(x2, y, x2 - dir * size * 0.4f, y - size * 0.35f, stroke)
        c.drawLine(x2, y, x2 - dir * size * 0.4f, y + size * 0.35f, stroke)
    }

    /** Articulation indicator: current trailer angle, plus the recommended one as a green ghost. */
    private fun drawArtGauge(c: Canvas, showGhost: Boolean) {
        val t = game.truck
        val art = wrapAngle(t.h - t.ta)
        val box = RectF(14f * u, 106f * u, 134f * u, 206f * u)
        panel(box, col(0xC0101418), 8f)
        val deg = abs(art) * RAD2DEG
        val color = when {
            deg < 12f -> col(0xFF66BB6A)
            deg < 35f -> col(0xFFFFCA28)
            else -> col(0xFFEF5350)
        }
        val s = 4.2f * u
        val cx = box.centerX()
        val cy = box.top + 30f * u
        if (showGhost) drawMiniRig(c, cx, cy, s, game.coach.desiredArt, 0f, col(0xFF00E676), 90)
        drawMiniRig(c, cx, cy, s, art, t.steer / Truck.MAX_STEER, color)
        val side = if (art > 0f) "→ à droite" else "← à gauche"
        val label = if (deg < 3f) "Remorque alignée" else "Remorque ${deg.toInt()}° $side"
        drawFit(c, label, cx, box.bottom - 7f * u, box.width() - 8f * u, 9.5f, color, Paint.Align.CENTER, true)
        if (showGhost) c.drawText("ANGLE", box.left + 6f * u, box.top + 12f * u, textPaint(8f, col(0xAAFFFFFF), bold = true))
        else drawFit(c, "Volant G → remorque D", cx, box.top + 12f * u, box.width() - 8f * u, 8.5f, col(0xFFFFE082), Paint.Align.CENTER, true)
    }

    private fun drawLessonHud(c: Canvas) {
        val g = game
        val les = g.lesson ?: return
        // Banner.
        val secs = g.lessonTime.toInt()
        val banner = "Leçon ${les.number} : ${les.title}   ·   ${secs / 60}:${String.format("%02d", secs % 60)}"
        val bl = 60f * u
        val br = w - 200f * u
        tmpRect.set(bl, 14f * u, br, 46f * u)
        panel(tmpRect)
        drawFit(c, banner, tmpRect.centerX(), 35f * u, tmpRect.width() - 16f * u, 13f, Color.WHITE, Paint.Align.CENTER, true)

        if (g.lessonState != 1) return
        // Coach panel.
        val coach = g.coach
        val pw = min(440f * u, w - 300f * u)
        val pr = RectF(w / 2f - pw / 2f, 54f * u, w / 2f + pw / 2f, 104f * u)
        val border = when (coach.level) {
            0 -> col(0xFF66BB6A)
            1 -> col(0xFF4FC3F7)
            else -> col(0xFFEF5350)
        }
        panel(pr, col(0xD0101418), 10f)
        stroke.color = border
        stroke.strokeWidth = 2.5f * u
        c.drawRoundRect(pr, 10f * u, 10f * u, stroke)
        val turnLeft = coach.text.contains("GAUCHE") && coach.text.startsWith("Tournez")
        val turnRight = coach.text.contains("DROITE") && coach.text.startsWith("Tournez")
        val textL = pr.left + 44f * u
        if (turnLeft || turnRight) {
            val pulse = 0.5f + 0.5f * sin(blink * 8f)
            drawSideArrow(c, pr.left + 22f * u - (if (turnRight) 10f * u else -10f * u), pr.centerY(), if (turnRight) 1 else -1,
                Color.argb((150 + 105 * pulse).toInt(), 79, 195, 247), 22f * u)
        } else {
            drawMiniWheel(c, pr.left + 22f * u, pr.centerY(), 11f * u, 0f)
        }
        drawFit(c, coach.text, textL, pr.top + 22f * u, pr.right - textL - 10f * u, 15f, Color.WHITE, Paint.Align.LEFT, true)
        drawFit(c, coach.detail, textL, pr.top + 40f * u, pr.right - textL - 10f * u, 10.5f, col(0xFFB0BEC5), Paint.Align.LEFT, false)

        drawArtGauge(c, true)
    }

    private fun buildLessonButtons() {
        val g = game
        val bw = 88f * u
        addButton(buttons, w - 14f * u - bw, 14f * u, w - 14f * u, 46f * u, "Quitter", col(0xCCC62828)) { g.exitLesson() }
        addButton(buttons, w - 22f * u - 2 * bw, 14f * u, w - 22f * u - bw, 46f * u, "Recommencer", col(0xCC455A64)) {
            g.restartLesson()
            releaseAll()
        }
        addButton(buttons, w - 14f * u - bw, 54f * u, w - 14f * u, 84f * u, "Théorie", col(0xCC1565C0)) {
            g.theoryPage = 0
            releaseAll()
        }
    }

    private fun bigPanel(c: Canvas, title: String): RectF {
        c.drawColor(col(0x99000000))
        val pr = RectF(w * 0.1f, h * 0.06f, w * 0.9f, h * 0.94f)
        panel(pr, col(0xF0182026), 12f)
        drawFit(c, title, pr.centerX(), pr.top + 28f * u, pr.width() - 30f * u, 16f, Color.WHITE, Paint.Align.CENTER, true)
        return pr
    }

    private fun drawTrainingMenu(c: Canvas) {
        val g = game
        panelButtons.clear()
        val pr = bigPanel(c, "École de conduite : la marche arrière")
        var y = pr.top + 42f * u
        val l = pr.left + 20f * u
        val rr = pr.right - 20f * u
        addButton(panelButtons, l, y, rr, y + 34f * u, "Comment reculer avec une remorque (théorie illustrée)", col(0xFF1565C0)) {
            g.theoryPage = 0
        }
        y += 42f * u
        for ((i, les) in LESSONS.withIndex()) {
            val done = (g.lessonsDone and (1 shl i)) != 0
            val best = g.bestTimes[i]
            val label = "${if (done) "✓ " else ""}Leçon ${les.number} : ${les.title}" +
                if (done && best > 0f) "   (record ${best.toInt()} s)" else ""
            addButton(panelButtons, l, y, rr, y + 32f * u, label, if (done) col(0xFF2E7D32) else col(0xFF37474F)) {
                g.startLesson(i)
            }
            y += 38f * u
        }
        addButton(panelButtons, pr.centerX() - 80f * u, pr.bottom - 42f * u, pr.centerX() + 80f * u, pr.bottom - 12f * u,
            "Retour au jeu", col(0xFF455A64)) {
            g.showTraining = false
            g.paused = false
        }
        drawButtons(c, panelButtons, 11.5f)
    }

    private fun drawLessonPanel(c: Canvas) {
        val g = game
        val les = g.lesson ?: return
        panelButtons.clear()
        val idx = LESSONS.indexOf(les)
        val l: Float
        val pr: RectF
        when (g.lessonState) {
            0 -> {
                pr = bigPanel(c, "Leçon ${les.number} : ${les.title}")
                l = pr.left + 22f * u
                var y = pr.top + 52f * u
                y = drawWrapped(c, "Objectif : ${les.objective}", l, y, pr.width() - 44f * u, 12.5f, col(0xFFFFE082), true)
                y += 6f * u
                for (tip in les.tips) {
                    y = drawWrapped(c, "• $tip", l, y, pr.width() - 44f * u, 11.5f, Color.WHITE) + 3f * u
                }
                drawWrapped(c, "Pendant l'exercice, le moniteur en haut vous dit comment tourner le volant. " +
                    "Le repère vert sur le volant montre la position conseillée.", l, y + 4f * u, pr.width() - 44f * u, 10.5f, col(0xFF80DEEA))
                val by = pr.bottom - 46f * u
                addButton(panelButtons, pr.centerX() - 200f * u, by, pr.centerX() - 70f * u, by + 34f * u, "Retour", col(0xFF455A64)) {
                    g.exitLesson()
                }
                addButton(panelButtons, pr.centerX() - 60f * u, by, pr.centerX() + 60f * u, by + 34f * u, "Théorie", col(0xFF1565C0)) {
                    g.theoryPage = 0
                }
                addButton(panelButtons, pr.centerX() + 70f * u, by, pr.centerX() + 200f * u, by + 34f * u, "Commencer", col(0xFF2E7D32)) {
                    g.beginLessonDriving()
                }
            }
            2 -> {
                pr = bigPanel(c, "Bravo ! Leçon ${les.number} réussie")
                l = pr.left + 22f * u
                var y = pr.top + 60f * u
                y = drawWrapped(c, "Temps : ${g.lessonTime.toInt()} s   ·   Record : ${g.bestTimes[idx].toInt()} s", pr.centerX(), y,
                    pr.width() - 44f * u, 13f, col(0xFF81C784), true, Paint.Align.CENTER)
                y += 8f * u
                drawWrapped(c, if (idx + 1 < LESSONS.size) "Prêt pour la suite ? La leçon suivante est un peu plus difficile."
                else "Vous avez terminé toutes les leçons ! Essayez maintenant de vous garer en marche arrière dans les dépôts des villes.",
                    pr.centerX(), y, pr.width() - 44f * u, 11.5f, Color.WHITE, false, Paint.Align.CENTER)
                val by = pr.bottom - 46f * u
                addButton(panelButtons, pr.centerX() - 200f * u, by, pr.centerX() - 70f * u, by + 34f * u, "Menu", col(0xFF455A64)) {
                    g.exitLesson()
                }
                addButton(panelButtons, pr.centerX() - 60f * u, by, pr.centerX() + 60f * u, by + 34f * u, "Recommencer", col(0xFF6D4C41)) {
                    g.restartLesson()
                }
                if (idx + 1 < LESSONS.size) {
                    addButton(panelButtons, pr.centerX() + 70f * u, by, pr.centerX() + 200f * u, by + 34f * u, "Leçon suivante", col(0xFF2E7D32)) {
                        g.startLesson(idx + 1)
                    }
                }
            }
            else -> {
                pr = bigPanel(c, "Raté… on recommence !")
                l = pr.left + 22f * u
                var y = pr.top + 60f * u
                y = drawWrapped(c, g.lessonFail, pr.centerX(), y, pr.width() - 44f * u, 13f, col(0xFFEF9A9A), true, Paint.Align.CENTER)
                y += 8f * u
                val advice = if (g.lessonFail.contains("Portefeuille"))
                    "Astuce : dès que l'angle dépasse 35-40°, arrêtez-vous, passez en D et avancez un peu pour redresser."
                else "Astuce : reculez plus lentement et corrigez plus tôt, par petits coups de volant. Suivez le repère vert du volant."
                drawWrapped(c, advice, pr.centerX(), y, pr.width() - 44f * u, 11.5f, Color.WHITE, false, Paint.Align.CENTER)
                val by = pr.bottom - 46f * u
                addButton(panelButtons, pr.centerX() - 200f * u, by, pr.centerX() - 70f * u, by + 34f * u, "Menu", col(0xFF455A64)) {
                    g.exitLesson()
                }
                addButton(panelButtons, pr.centerX() - 60f * u, by, pr.centerX() + 60f * u, by + 34f * u, "Théorie", col(0xFF1565C0)) {
                    g.theoryPage = 0
                }
                addButton(panelButtons, pr.centerX() + 70f * u, by, pr.centerX() + 200f * u, by + 34f * u, "Réessayer", col(0xFF2E7D32)) {
                    g.restartLesson()
                }
            }
        }
        drawButtons(c, panelButtons, 11.5f)
    }

    private fun drawTheory(c: Canvas) {
        val g = game
        panelButtons.clear()
        val page = THEORY[g.theoryPage.coerceIn(0, THEORY.size - 1)]
        val pr = bigPanel(c, page.title)
        val textW = pr.width() * 0.52f
        val l = pr.left + 22f * u
        var y = pr.top + 58f * u
        for (line in page.lines) y = drawWrapped(c, line, l, y, textW, 12f, Color.WHITE) + 5f * u
        // Diagram area on the right.
        val dx = pr.left + 22f * u + textW + 14f * u
        val dr = RectF(dx, pr.top + 42f * u, pr.right - 16f * u, pr.bottom - 54f * u)
        panel(dr, col(0xFF263238), 8f)
        drawDiagram(c, page.diagram, dr)

        val by = pr.bottom - 44f * u
        drawFit(c, "${g.theoryPage + 1} / ${THEORY.size}", pr.left + 24f * u, by + 22f * u, 60f * u, 11f, col(0xFFB0BEC5), Paint.Align.LEFT, false)
        if (g.theoryPage > 0) {
            addButton(panelButtons, pr.centerX() - 190f * u, by, pr.centerX() - 70f * u, by + 32f * u, "← Précédent", col(0xFF455A64)) {
                g.theoryPage--
            }
        }
        addButton(panelButtons, pr.centerX() - 60f * u, by, pr.centerX() + 60f * u, by + 32f * u, "Fermer", col(0xFF6D4C41)) {
            g.theoryPage = -1
        }
        if (g.theoryPage < THEORY.size - 1) {
            addButton(panelButtons, pr.centerX() + 70f * u, by, pr.centerX() + 190f * u, by + 32f * u, "Suivant →", col(0xFF1565C0)) {
                g.theoryPage++
            }
        }
        drawButtons(c, panelButtons, 11.5f)
    }

    private fun drawDiagram(c: Canvas, id: Int, r: RectF) {
        val green = col(0xFF66BB6A)
        val yellow = col(0xFFFFCA28)
        val red = col(0xFFEF5350)
        val gray = col(0xFFCFD8DC)
        val s = min(r.height() / 26f, r.width() / 18f)
        val cy = r.top + 7f * s
        fun caption(x: Float, text: String, color: Int = Color.WHITE) =
            drawFit(c, text, x, r.bottom - 8f * u, r.width() / 2f - 6f * u, 9.5f, color, Paint.Align.CENTER, true)
        when (id) {
            1 -> {
                val x1 = r.left + r.width() * 0.27f
                val x2 = r.left + r.width() * 0.73f
                drawMiniWheel(c, x1, r.top + 16f * u, 10f * u, -1.2f)
                drawMiniWheel(c, x2, r.top + 16f * u, 10f * u, 1.2f)
                drawMiniRig(c, x1, cy + 22f * u, s * 0.9f, 0.45f, -0.6f, gray)
                drawMiniRig(c, x2, cy + 22f * u, s * 0.9f, -0.45f, 0.6f, gray)
                drawSideArrow(c, x1 + 2f * s, cy + 22f * u + 11f * s, 1, yellow, 3f * s)
                drawSideArrow(c, x2 - 2f * s, cy + 22f * u + 11f * s, -1, yellow, 3f * s)
                caption(x1, "Volant G → remorque D")
                caption(x2, "Volant D → remorque G")
            }
            2 -> {
                val x1 = r.left + r.width() * 0.3f
                val x2 = r.left + r.width() * 0.72f
                val wy = r.centerY() - 8f * u
                drawMiniWheel(c, x1, wy, 26f * u, -1.0f, handDot = true)
                drawSideArrow(c, x1 + 6f * u, wy + 34f * u, 1, yellow, 20f * u)
                drawMiniRig(c, x2, cy, s * 0.9f, 0.45f, -0.6f, gray)
                drawSideArrow(c, x2 + 2f * s, cy + 11f * s, 1, yellow, 3f * s)
                caption(x1, "Main en bas → à droite", yellow)
                caption(x2, "Remorque → à droite")
            }
            3 -> {
                val x1 = r.left + r.width() * 0.27f
                val x2 = r.left + r.width() * 0.73f
                drawMiniRig(c, x1, cy, s * 0.9f, 0.5f, 0.7f, yellow)
                drawMiniWheel(c, x1, r.bottom - 34f * u, 10f * u, 1.2f)
                drawMiniRig(c, x2, cy, s * 0.9f, 0f, 0f, green)
                drawMiniWheel(c, x2, r.bottom - 34f * u, 10f * u, 0f)
                caption(x1, "Penche à D → volant à D", yellow)
                caption(x2, "Aligné → volant au centre", green)
            }
            4 -> {
                val x = r.centerX()
                drawMiniRig(c, x, cy, s, 0.15f, 0f, col(0xFF00E676), 90)
                drawMiniRig(c, x, cy, s, 0.45f, 0f, yellow)
                drawFit(c, "Fantôme vert = angle conseillé", x, r.bottom - 26f * u, r.width() - 12f * u, 9.5f, col(0xFF00E676), Paint.Align.CENTER, true)
                drawFit(c, "Vert < 12°   Jaune < 35°   Rouge = danger", x, r.bottom - 10f * u, r.width() - 12f * u, 9.5f, Color.WHITE, Paint.Align.CENTER, false)
            }
            5 -> {
                val x1 = r.left + r.width() * 0.27f
                val x2 = r.left + r.width() * 0.73f
                drawMiniRig(c, x1, cy, s * 0.9f, 1.05f, 0f, red)
                drawMiniRig(c, x2, cy + 4f * s, s * 0.9f, 0.15f, 0f, green)
                stroke.color = green
                stroke.strokeWidth = 0.5f * s
                c.drawLine(x2 + 3f * s, cy + 2f * s, x2 + 3f * s, cy - 4f * s, stroke)
                c.drawLine(x2 + 3f * s, cy - 4f * s, x2 + 2f * s, cy - 2.6f * s, stroke)
                c.drawLine(x2 + 3f * s, cy - 4f * s, x2 + 4f * s, cy - 2.6f * s, stroke)
                caption(x1, "> 45° : bloqué !", red)
                caption(x2, "D : avancez droit", green)
            }
            else -> {
                val xs = floatArrayOf(r.left + r.width() * 0.18f, r.centerX(), r.right - r.width() * 0.18f)
                val arts = floatArrayOf(-0.12f, -0.6f, 0f)
                val steers = floatArrayOf(0.8f, -0.6f, 0f)
                val labels = arrayOf("1. Volant D", "2. Suivez (G)", "3. Redressez")
                val colors = intArrayOf(yellow, yellow, green)
                for (i in 0..2) {
                    drawMiniRig(c, xs[i], cy, s * 0.75f, arts[i], steers[i], colors[i])
                    drawMiniWheel(c, xs[i], r.bottom - 34f * u, 9f * u, steers[i] * 1.5f)
                    drawFit(c, labels[i], xs[i], r.bottom - 8f * u, r.width() / 3f - 4f * u, 9f, colors[i], Paint.Align.CENTER, true)
                }
                // the dock is on the left, where the trailer rear is heading
                fill.color = col(0x5566BB6A)
                c.drawRect(r.left + 4f * u, cy + 5f * s, r.left + 4f * u + 2.6f * s, cy + 14f * s, fill)
                c.drawText("quai", r.left + 4f * u + 1.3f * s, cy + 4f * s, textPaint(9f, green, Paint.Align.CENTER, true))
            }
        }
    }
}
