package com.truckgame.sim

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView

@SuppressLint("ViewConstructor")
class GameView(context: Context) : SurfaceView(context), SurfaceHolder.Callback, Runnable, SensorEventListener {
    private val game = Game(context.getSharedPreferences("truck_sim", Context.MODE_PRIVATE))
    private val renderer = Renderer(game)
    private val hud = Hud(game)
    private val sound = EngineSound()

    @Volatile private var running = false
    @Volatile private var surfaceReady = false
    @Volatile private var resumed = false
    private var thread: Thread? = null

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val tiltSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    init {
        holder.addCallback(this)
        isFocusable = true
        isFocusableInTouchMode = true
        game.load()
    }

    // ------------------------------------------------------------- lifecycle

    override fun surfaceCreated(holder: SurfaceHolder) {
        surfaceReady = true
        if (resumed) startLoop()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        synchronized(game) { hud.layout(width, height) }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surfaceReady = false
        stopLoop()
    }

    fun resume() {
        resumed = true
        tiltSensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        if (surfaceReady) startLoop()
        requestFocus()
    }

    fun pause() {
        resumed = false
        stopLoop()
        sensorManager.unregisterListener(this)
        sound.stop()
        synchronized(game) {
            hud.releaseAll()
            game.save()
        }
    }

    fun release() = sound.release()

    private fun startLoop() {
        if (running) return
        running = true
        thread = Thread(this, "GameLoop").also { it.start() }
    }

    private fun stopLoop() {
        running = false
        val t = thread ?: return
        try {
            t.join(1000)
        } catch (_: InterruptedException) {
        }
        thread = null
    }

    // ------------------------------------------------------------- loop

    override fun run() {
        var last = System.nanoTime()
        var acc = 0f
        val step = 1f / 120f
        var saveTimer = 0f
        while (running) {
            val now = System.nanoTime()
            var frame = (now - last) / 1e9f
            last = now
            if (frame > 0.1f) frame = 0.1f

            val canvas = try {
                if (Build.VERSION.SDK_INT >= 26) holder.lockHardwareCanvas() else holder.lockCanvas()
            } catch (e: Exception) {
                null
            }

            synchronized(game) {
                val w = width
                val h = height
                if (w > 0 && h > 0 && (hud.w != w || hud.h != h)) hud.layout(w, h)
                acc += frame
                while (acc >= step) {
                    hud.update(step)
                    game.update(step)
                    acc -= step
                }
                renderer.update(frame, w, h, hud.u)
                val t = game.truck
                sound.update(t.rpm, t.throttleUsed, game.horn, game.soundOn && !game.modal)
                if (canvas != null) {
                    renderer.draw(canvas, w, h, hud.u)
                    hud.draw(canvas)
                }
                saveTimer += frame
                if (saveTimer > 15f) {
                    saveTimer = 0f
                    game.save()
                }
            }

            if (canvas != null) {
                try {
                    holder.unlockCanvasAndPost(canvas)
                } catch (_: Exception) {
                }
            } else {
                try {
                    Thread.sleep(16)
                } catch (_: InterruptedException) {
                }
            }
        }
    }

    // ------------------------------------------------------------- input

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        synchronized(game) { hud.onTouch(event) }
        return true
    }

    private fun setKey(keyCode: Int, down: Boolean): Boolean {
        synchronized(game) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> game.keyUp = down
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_SPACE -> game.keyDown = down
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A -> game.keyLeft = down
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D -> game.keyRight = down
                KeyEvent.KEYCODE_H -> game.keyHorn = down
                else -> return false
            }
        }
        return true
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            synchronized(game) {
                when {
                    game.theoryPage >= 0 -> game.theoryPage = -1
                    game.showMap -> game.showMap = false
                    game.showTraining -> game.showTraining = false
                    game.showJobs -> game.showJobs = false
                    game.paused -> return super.onKeyDown(keyCode, event)
                    else -> {
                        game.paused = true
                        hud.releaseAll()
                    }
                }
            }
            return true
        }
        if (event.repeatCount == 0) {
            synchronized(game) {
                when (keyCode) {
                    KeyEvent.KEYCODE_R -> { game.toggleReverse(); return true }
                    KeyEvent.KEYCODE_M -> { game.showMap = !game.showMap; return true }
                    KeyEvent.KEYCODE_L -> { game.lights = !game.lights; return true }
                    KeyEvent.KEYCODE_C -> { game.camMode = (game.camMode + 1) % 3; return true }
                    KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_ESCAPE -> { game.paused = !game.paused; return true }
                }
            }
        }
        return setKey(keyCode, true) || super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        return setKey(keyCode, false) || super.onKeyUp(keyCode, event)
    }

    // ------------------------------------------------------------- tilt

    override fun onSensorChanged(event: SensorEvent) {
        if (!game.tiltMode) return
        @Suppress("DEPRECATION")
        val rot = display?.rotation ?: Surface.ROTATION_90
        val ay = event.values[1]
        val sign = if (rot == Surface.ROTATION_270) -1f else 1f
        game.tiltValue = clampF(ay / 4.5f * sign, -1f, 1f)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
