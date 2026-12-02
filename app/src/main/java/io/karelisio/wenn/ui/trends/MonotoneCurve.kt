package io.karelisio.wenn.ui.trends

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign

/**
 * Pentes aux points d'une courbe « monotone » (curveMonotoneX de d3, celle des
 * lignes `type="monotone"` de recharts) : la courbe passe par chaque point sans
 * dépasser les valeurs voisines (pas de creux ou de bosse inventés).
 * [xs] strictement croissants.
 */
fun monotoneTangents(xs: FloatArray, ys: FloatArray): FloatArray {
    val n = xs.size
    val tangents = FloatArray(n)
    if (n < 2) return tangents
    val secants = FloatArray(n - 1) { (ys[it + 1] - ys[it]) / (xs[it + 1] - xs[it]) }
    if (n == 2) {
        tangents[0] = secants[0]
        tangents[1] = secants[0]
        return tangents
    }
    for (i in 1 until n - 1) {
        val h0 = xs[i] - xs[i - 1]
        val h1 = xs[i + 1] - xs[i]
        val s0 = secants[i - 1]
        val s1 = secants[i]
        val p = (s0 * h1 + s1 * h0) / (h0 + h1)
        tangents[i] = (sign(s0) + sign(s1)) * min(min(abs(s0), abs(s1)), 0.5f * abs(p))
    }
    // Extrémités : (3 × pente du segment − pente voisine) / 2, comme d3.
    tangents[0] = (3 * secants[0] - tangents[1]) / 2
    tangents[n - 1] = (3 * secants[n - 2] - tangents[n - 2]) / 2
    return tangents
}
