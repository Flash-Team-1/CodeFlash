package dev.ide.ui.editor

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.round

/**
 * One pinch gesture's font scale, smoothed and coalesced.
 *
 * Every emitted scale relayouts the whole editor (new metrics, every visible line re-shaped), so
 * emitting on every pointer event — up to 120 a second on a high-refresh phone, each a
 * microscopically different size — is the pinch jank. Instead:
 *
 * - **Coalescing.** At most one emission per [EMIT_INTERVAL_MS] (one 60 Hz frame); events inside
 *   the window only move the [target], which the next emission picks up whole. Nothing is lost,
 *   the relayouts are just evenly spaced.
 * - **Smoothing.** An emission moves the displayed scale toward the target by an exponential
 *   step sized by the elapsed time ([SMOOTHING_TAU_MS]), so a fast pinch glides through the
 *   intermediate sizes instead of jumping in uneven steps as events arrive, and a slow pinch
 *   still tracks the fingers closely (the step is most of the remaining distance within a
 *   couple of frames).
 * - **Exact settle.** [finish] (fingers lifted) emits the target itself, so the scale the user
 *   pinched to is the scale they keep — smoothing never leaves it a step short.
 *
 * Emitted scales are quantized to 0.5% steps, as before, so a sub-step wobble costs no relayout.
 * Pure over (factor, timestamp) pairs, so the policy is testable without a gesture.
 */
internal class PinchZoomSmoother(initial: Float) {

    /** Where the fingers have pinched to, clamped to the editor's font-scale range. */
    var target: Float = clampFontScale(initial)
        private set

    /** The smoothed scale the last emission was computed from. */
    private var displayed: Float = target

    /** The last scale handed to the editor, so the same step is never emitted twice. */
    private var lastEmitted: Float = target

    private var lastEmitMs: Long? = null

    /**
     * Fold one pointer event's zoom [factor] (1.0 = no change) in at [nowMs]; returns the scale
     * to apply now, or null when this event is coalesced into the next emission or moves less
     * than a step. A non-finite or non-positive factor (a degenerate two-finger geometry) is
     * ignored rather than poisoning the target for the rest of the gesture.
     */
    fun onZoom(factor: Float, nowMs: Long): Float? {
        if (!factor.isFinite() || factor <= 0f) return null
        target = clampFontScale(target * factor)
        val last = lastEmitMs
        if (last != null && nowMs - last < EMIT_INTERVAL_MS) return null
        val dtMs = if (last == null) EMIT_INTERVAL_MS else (nowMs - last).coerceAtLeast(1L)
        val alpha = 1f - exp(-dtMs.toFloat() / SMOOTHING_TAU_MS)
        var candidate = displayed + (target - displayed) * alpha
        if (abs(target - candidate) < SETTLE_EPSILON) candidate = target
        displayed = candidate
        val stepped = clampFontScale(round(candidate * STEPS_PER_UNIT) / STEPS_PER_UNIT)
        if (stepped == lastEmitted) return null
        lastEmitted = stepped
        lastEmitMs = nowMs
        return stepped
    }

    /** The gesture ended: the exact target, or null when the editor already shows it. */
    fun finish(): Float? {
        displayed = target
        if (target == lastEmitted) return null
        lastEmitted = target
        return target
    }

    private companion object {
        /** One 60 Hz frame: emissions (and the relayouts they cost) are never closer than this. */
        const val EMIT_INTERVAL_MS = 16L

        /** Exponential smoothing time constant: ~63% of the remaining distance per this long. */
        const val SMOOTHING_TAU_MS = 28f

        /** Within this of the target, snap to it instead of trailing a sub-step behind. */
        const val SETTLE_EPSILON = 0.002f

        /** 0.5% quantization steps per unit of scale. */
        const val STEPS_PER_UNIT = 200f
    }
}
