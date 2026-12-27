package com.nagi.naminori.watch

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Live state of the wrist detector, for the on-screen hint and the settings test. */
data class GestureStatus(
    val shake: Int = 0,     // swing count of the shake in progress (1..2 before it fires)
    val flick: Float = 0f,  // -1..1: progress and direction of the quick flick
    val fired: String = ""  // last fired gesture: "shake", "flick+", "flick-"
)

/**
 * One-hand wrist gestures for the review screen: only the watch arm is needed.
 *
 *  - shake: a quick shake of the wrist → [onShake] (3 swings over 9 m/s² within 0.8 s).
 *           One shake gives exactly one event: after it fires the detector waits for
 *           the hand to calm down before it can fire again.
 *  - flick: a quick wrist flick down/away or up/toward — the native Wear OS wrist
 *           gesture ("direction and quickness matter, not the range") → [onFlick]:
 *           +1 = the watch face tips down/away (answer = «Снова»), -1 = tips up/toward
 *           the eyes (the most frequent choice, «Знаю»).
 *
 * A wrist turn "like a key" was tried and removed: it tired the hand and was unreliable.
 *
 * Axes of the watch: X right, Y up, Z out of the screen (toward the eyes).
 * The flick is the integral of the X gyroscope, so it measures a real angle, not speed.
 */
class WristGestures(
    context: Context,
    private val onShake: () -> Unit,
    private val onFlick: (Int) -> Unit,
    private val onStatus: (GestureStatus) -> Unit
) : SensorEventListener {

    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val main = Handler(Looper.getMainLooper())
    private val accel: Sensor? = sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val gyro: Sensor? = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    private var lastGyroAt = 0L

    // shake: several strong linear acceleration spikes in a short time
    private var shakeArmed = true
    private var shakeSpikes = 0
    private var shakeFirstAt = 0L
    private var shakeLastSpikeAt = 0L
    private var lastActiveAccAt = 0L

    // flick: quick angle around X (pitch), integrated from the gyroscope
    private var flickStartAt = 0L
    private var flickAngle = 0f
    private var flickPeak = 0f
    private var flickRate = 0f
    private var flickBlockedUntil = 0L

    // on-screen status
    private var firedTag = ""
    private var lastStatus: GestureStatus? = null
    private val clearFired = Runnable {
        if (firedTag.isNotEmpty()) {
            firedTag = ""
            emitStatus()
        }
    }

    fun start() {
        lastGyroAt = 0L
        shakeArmed = true
        shakeSpikes = 0
        shakeFirstAt = 0L
        shakeLastSpikeAt = 0L
        lastActiveAccAt = 0L
        resetFlick()
        flickBlockedUntil = 0L
        firedTag = ""
        main.removeCallbacks(clearFired)
        lastStatus = null
        emitStatus()
        accel?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME, main) }
        gyro?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME, main) }
    }

    fun stop() {
        sm.unregisterListener(this)
        main.removeCallbacks(clearFired)
    }

    override fun onSensorChanged(e: SensorEvent) {
        val now = SystemClock.elapsedRealtime()
        when (e.sensor.type) {
            Sensor.TYPE_LINEAR_ACCELERATION -> onAccel(e.values, now)
            Sensor.TYPE_GYROSCOPE -> onGyro(e.values, now)
        }
        emitStatus()
    }

    private fun onAccel(v: FloatArray, now: Long) {
        val m = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
        // After a shake has fired, the detector re-arms only when the hand is calm
        // for 0.35 s (no swing in between), so one long shake = one event.
        if (m >= ACTIVE_G) lastActiveAccAt = now
        if (!shakeArmed && now - lastActiveAccAt >= 350) {
            shakeArmed = true
            shakeSpikes = 0
        }
        if (!shakeArmed || m < SHAKE_G) return
        if (now - shakeLastSpikeAt < 70) return
        if (shakeSpikes == 0 || now - shakeFirstAt > 800) {
            shakeSpikes = 1
            shakeFirstAt = now
        } else {
            shakeSpikes++
        }
        shakeLastSpikeAt = now
        if (shakeSpikes >= 3) {
            shakeArmed = false
            shakeSpikes = 0
            lastActiveAccAt = now
            flickBlockedUntil = now + 500
            resetFlick()
            markFired("shake")
            main.post { onShake() }
        }
    }

    private fun onGyro(v: FloatArray, now: Long) {
        val dt = if (lastGyroAt == 0L) 0f else ((now - lastGyroAt).coerceAtMost(100L)) / 1000f
        lastGyroAt = now
        val gx = v[0]   // pitch: quick flick down/away or up/toward

        // Flick: a fast pitch rotation, measured over the first ≤ 0.4 s.
        if (now >= flickBlockedUntil) {
            if (flickStartAt == 0L) {
                if (abs(gx) >= FLICK_START) {
                    flickStartAt = now
                    flickAngle = 0f
                    flickPeak = 0f
                    flickRate = abs(gx)
                }
            } else {
                if (abs(gx) > flickRate) flickRate = abs(gx)
                flickAngle += gx * dt
                if (abs(flickAngle) > abs(flickPeak)) flickPeak = flickAngle
                val dur = now - flickStartAt
                if (abs(flickPeak) >= FLICK_RAD && flickRate >= FLICK_START && dur <= FLICK_MAX_MS) {
                    val dir = if (flickPeak > 0f) 1 else -1
                    markFired(if (dir > 0) "flick+" else "flick-")
                    flickBlockedUntil = now + 500
                    resetFlick()
                    main.post { onFlick(dir) }
                } else if (dur > FLICK_MAX_MS || (dur > 120 && abs(gx) < 0.4f)) {
                    resetFlick()
                }
            }
        }
    }

    private fun resetFlick() {
        flickStartAt = 0L
        flickAngle = 0f
        flickPeak = 0f
        flickRate = 0f
    }

    private fun markFired(tag: String) {
        firedTag = tag
        main.removeCallbacks(clearFired)
        main.postDelayed(clearFired, 900)
    }

    /** Sends the live state to the screen when it has changed (10 steps per gesture). */
    private fun emitStatus() {
        val st = GestureStatus(
            shake = shakeSpikes.coerceIn(0, 3),
            flick = step(flickPeak / FLICK_RAD),
            fired = firedTag
        )
        if (st != lastStatus) {
            lastStatus = st
            onStatus(st)
        }
    }

    private fun step(v: Float): Float {
        val r = (v.coerceIn(-1f, 1f) * 10).roundToInt() / 10f
        return if (abs(r) < 0.1f) 0f else r
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private companion object {
        const val SHAKE_G = 9f           // m/s²: one swing of a normal wrist shake
        const val ACTIVE_G = 9f          // m/s²: a shake in progress, blocks re-arming
        const val FLICK_START = 2.2f     // rad/s: start of a quick wrist flick
        const val FLICK_RAD = 0.42f      // ~24° of pitch within 0.4 s
        const val FLICK_MAX_MS = 400L
    }
}
