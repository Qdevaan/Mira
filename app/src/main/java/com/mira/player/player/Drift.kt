package com.mira.player.player

import kotlin.math.abs

/** Subtitles that are made for a version of the film which runs a little faster or slower. */
object Drift {
  /** At [at] seconds of the video they fitted, with this delay and this speed. */
  data class Anchor(val at: Double, val delay: Double, val speed: Double) {
    /** The time that stands in the subtitles there. */
    val own: Double get() = (at - delay) / speed
  }

  /** Two places closer than this don't tell enough. */
  const val APART = 60.0

  /** The speed and the delay with which they fit at both places. */
  fun between(one: Anchor, other: Anchor): Pair<Double, Double>? {
    if (abs(other.at - one.at) < APART) return null
    val speed = (other.at - one.at) / (other.own - one.own)
    if (speed.isNaN() || speed !in 0.7..1.4) return null
    return speed to one.at - speed * one.own
  }

  /** What there is between films (24, or a little less) and television in Europe (25). */
  val COMMON = listOf(24 / 23.976 to "0.1%", 25 / 24.0 to "4.2%", 25 / 23.976 to "4.3%")

  /** The usual one that this speed is, up or down. */
  fun common(speed: Double): Double? = COMMON.map { it.first }.minByOrNull { abs(it - maxOf(speed, 1 / speed)) }?.takeIf { abs(it - maxOf(speed, 1 / speed)) < 0.0004 }
}
