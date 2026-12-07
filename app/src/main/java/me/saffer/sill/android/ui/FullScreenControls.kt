package me.saffer.sill.android.ui

import android.app.Activity
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.VelocityTracker
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Watches the window's physical left edge, including native stream input views. While deciding,
 * retain the original events: an ordinary tap/scroll is replayed unchanged; a reveal reaches no Mac
 * input view. Coordinates and thresholds use this window's dp, also in DeX and freeform windows.
 */
class FullScreenControls(
    private val activity: Activity,
    private val shakeEnabled: () -> Boolean,
    private val showControls: () -> Unit,
) : SensorEventListener {
    var enabled = false
        set(value) {
            field = value
            if (!value) clear()
            updateSensor()
        }
    private val density = activity.resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())
    private val sensors = activity.getSystemService(SensorManager::class.java)
    private var started = false
    private var listening = false
    private var lastShake = 0L
    private val held = mutableListOf<MotionEvent>()
    private var deliver: ((MotionEvent) -> Boolean)? = null
    private var tracking = false
    private var claimed = false
    private var singleFinger = true
    private var x = 0f
    private var y = 0f
    private var velocity: VelocityTracker? = null
    private val release = Runnable { replay() }

    fun start() { started = true; updateSensor() }
    fun stop() { started = false; updateSensor(); clear() }

    private fun updateSensor() {
        val wanted = started && enabled
        if (wanted == listening) return
        listening = wanted
        if (wanted) sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        } else sensors?.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!enabled || !shakeEnabled()) return
        val a = event.values
        val g = sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]) / SensorManager.GRAVITY_EARTH
        // Deliberate shake, with a cooldown so a single shake cannot trigger more than once.
        if (g > 2.7f && event.timestamp - lastShake > 1_000_000_000L) {
            lastShake = event.timestamp
            showControls()
        }
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    fun dispatch(event: MotionEvent, next: (MotionEvent) -> Boolean): Boolean {
        if (!enabled) return next(event)
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            clear()
            val cutout = ViewCompat.getRootWindowInsets(activity.window.decorView)
                ?.getInsets(WindowInsetsCompat.Type.displayCutout())?.left ?: 0
            if (event.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER) return next(event)
            if (event.x > maxOf(24f * density, cutout.toFloat())) return next(event)
            tracking = true
            x = event.x; y = event.y
            deliver = next
            velocity = VelocityTracker.obtain()
            handler.postDelayed(release, 300)
        }
        if (!tracking) return next(event)
        if (event.pointerCount > 1) singleFinger = false
        velocity?.addMovement(event)
        if (!claimed) held += MotionEvent.obtain(event)
        val dx = event.x - x
        val dy = event.y - y
        if (!claimed) {
            if (event.pointerCount > 1 || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                replay(); return true
            }
            if (maxOf(abs(dx), abs(dy)) >= 8f * density) {
                if (dx > 0 && dx >= abs(dy)) {
                    claimed = true
                    handler.removeCallbacks(release)
                    held.forEach { it.recycle() }; held.clear()
                } else { replay(); return true }
            } else if (event.actionMasked == MotionEvent.ACTION_UP) { replay(); return true }
        }
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            velocity?.computeCurrentVelocity(1000)
            val speed = (velocity?.xVelocity ?: 0f) / density
            val distance = dx / density
            val width = activity.window.decorView.width / density
            val finish = claimed && singleFinger && event.actionMasked == MotionEvent.ACTION_UP && speed > -200 &&
                (distance >= min(width / 3f, 80f) || (distance >= 12 && speed >= 300))
            clear()
            if (finish) showControls()
        }
        return true
    }

    private fun replay() {
        val events = held.toList()
        held.clear()
        val next = deliver
        clear()
        events.forEach { event -> next?.invoke(event); event.recycle() }
    }

    private fun clear() {
        handler.removeCallbacks(release)
        held.forEach { it.recycle() }; held.clear()
        velocity?.recycle(); velocity = null
        tracking = false; claimed = false; singleFinger = true; deliver = null
    }
}
