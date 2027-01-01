package io.github.cfraz89.slipstream

fun scaleMultiplier(percent: Int) = (percent / 100f).toString().removeSuffix(".0")

/** Up or down to the next multiple of [step], so a typed 130 steps to 125 or 150. */
fun steppedScale(value: Int, by: Int, range: IntRange, step: Int): Int {
    val snapped = if (by > 0) (value / step + 1) * step else (value + step - 1) / step * step - step
    return snapped.coerceIn(range.first, range.last)
}
