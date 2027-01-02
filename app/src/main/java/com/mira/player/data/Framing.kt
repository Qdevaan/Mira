package com.mira.player.data

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Which frame of a video is a picture one would hang on a wall, and which part of it one looks at. Nothing but numbers, so that it can be
 * tried without a phone. Pictures come as their points, one line after the other, each [wide][score] long.
 */
internal object Framing {
  /** Below this, another frame is worth looking for. */
  const val DULL = 0.24f

  /** From here on, there is no need to look any further. */
  const val GOOD = 0.66f

  private fun step(from: Float, to: Float, at: Float): Float = ((at - from) / (to - from)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

  private fun light(point: Int) = (0.299f * (point shr 16 and 255) + 0.587f * (point shr 8 and 255) + 0.114f * (point and 255)) / 255f

  /** Nothing for a black one, a white one, or one with only letters on it, and about 1 for a bright scene full of colour. */
  fun score(points: IntArray, wide: Int): Float {
    val high = points.size / wide
    if (wide < 2 || high < 2) return 0f
    var sum = 0f
    var squares = 0f
    var colour = 0f
    var black = 0
    var edges = 0f
    points.forEachIndexed { n, point ->
      val now = light(point)
      sum += now
      squares += now * now
      if (now < 0.06f) black++
      val r = point shr 16 and 255
      val g = point shr 8 and 255
      val b = point and 255
      colour += (maxOf(r, g, b) - minOf(r, g, b)) / 255f
      if (n % wide > 0) edges += abs(now - light(points[n - 1]))
      if (n >= wide) edges += abs(now - light(points[n - wide]))
    }
    val count = points.size.toFloat()
    val mean = sum / count
    val contrast = sqrt((squares / count - mean * mean).coerceAtLeast(0f))
    val lit = step(0.04f, 0.24f, mean) * (1f - step(0.74f, 0.96f, mean)) * (1f - step(0.5f, 0.88f, black / count))
    return lit * (0.4f * minOf(1f, contrast / 0.22f) + 0.3f * minOf(1f, colour / count / 0.28f) + 0.3f * minOf(1f, edges / count / 0.09f))
  }

  /**
   * Where the middle of a cut should be that is [part] as wide as the picture, in parts of its width: where there is most to see. What is
   * unlike the rest counts, be it an edge or a colour. In doubt it is the middle.
   */
  fun focus(points: IntArray, wide: Int, part: Float): Float {
    val high = points.size / wide
    if (part >= 1f || high < 2) return 0.5f
    var r = 0f
    var g = 0f
    var b = 0f
    for (point in points) {
      r += point shr 16 and 255
      g += point shr 8 and 255
      b += point and 255
    }
    val count = points.size
    r /= count
    g /= count
    b /= count
    val columns = FloatArray(wide)
    for (y in 1 until high) {
      // What matters is rarely at the very top or bottom
      val weight = 1f - 0.5f * abs(y / (high - 1f) - 0.5f) * 2f
      for (x in 1 until wide) {
        val point = points[y * wide + x]
        val other = (abs((point shr 16 and 255) - r) + abs((point shr 8 and 255) - g) + abs((point and 255) - b)) / 765f
        val now = light(point)
        columns[x] += weight * (abs(now - light(points[y * wide + x - 1])) + abs(now - light(points[(y - 1) * wide + x])) + 0.6f * other * other)
      }
    }
    // What is everywhere says nothing
    val least = columns.drop(1).sorted().let { it[it.size / 5] }
    for (x in 0 until wide) columns[x] = (columns[x] - least).coerceAtLeast(0f)
    val window = (part * wide).toInt().coerceIn(1, wide)
    var best = 0.5f
    var most = -1f
    for (from in 0..wide - window) {
      var sum = 0f
      for (x in from until from + window) {
        // What stands at the edge of a cut is half outside of it
        val inside = 1f - 0.5f * abs((x - from + 0.5f) / window - 0.5f) * 2f
        sum += columns[x] * inside
      }
      val middle = (from + window / 2f) / wide
      sum *= 1f - 0.3f * abs(middle - 0.5f) * 2f
      if (sum > most) {
        most = sum
        best = middle
      }
    }
    return if (most <= 0f) 0.5f else best
  }

  /** Where a cut of this shape begins and how large it is, as left, top, width, height. [shape] is its width for its height. */
  fun cut(width: Int, height: Int, shape: Float, focus: Float): IntArray {
    val wide = minOf(width, (height * shape).toInt()).coerceAtLeast(1)
    val high = minOf(height, (width / shape).toInt()).coerceAtLeast(1)
    val left = (focus * width - wide / 2f).toInt().coerceIn(0, width - wide)
    // Of an upright picture the upper part is the better one: faces are there
    val top = ((height - high) * 0.38f).toInt()
    return intArrayOf(left, top, wide, high)
  }

  /** At which parts of a video one looks for a picture. Neither the title nor the names at the end. */
  fun places(durationMs: Long): List<Float> = if (durationMs <= 0) listOf(0f) else if (durationMs < 30_000) listOf(0.3f, 0.6f, 0.05f) else listOf(0.22f, 0.36f, 0.13f, 0.5f, 0.64f, 0.08f)
}
