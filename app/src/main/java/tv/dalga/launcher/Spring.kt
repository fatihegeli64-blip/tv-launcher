package tv.dalga.launcher

import kotlin.math.abs
import kotlin.math.exp

/**
 * Kritik sönümlü yay. Süreli animasyonların aksine hedef hareket halindeyken değişebilir, hız korunur;
 * kumandada tuş basılı tutulunca akış takılmadan sürer.
 */
class Spring(@JvmField var value: Float, private val omega: Float = 20f, private val epsilon: Float = 0.002f) {
    @JvmField var target = value
    private var velocity = 0f

    /** Bir kare ilerletir. Hâlâ hareket varsa true döner. */
    fun step(dt: Float): Boolean {
        val d = value - target
        if (d == 0f && velocity == 0f) return false
        val t = (velocity + omega * d) * dt
        val e = exp(-omega * dt)
        velocity = (velocity - omega * t) * e
        value = target + (d + t) * e
        if (abs(value - target) < epsilon && abs(velocity) < epsilon * omega) {
            snap(target)
            return false
        }
        return true
    }

    fun snap(to: Float) {
        value = to
        target = to
        velocity = 0f
    }
}
