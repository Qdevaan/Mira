package com.mira.player.data

/** Makes a QR code of a short text, such as an address in the Wi-Fi. True is dark. Follows ISO 18004, with a quarter of it spare for scratches. */
object Qr {
  /** How many bytes each block has, by size. All blocks of these sizes are equally long. */
  private class Form(val spare: Int, val blocks: Int, val data: Int)

  private val FORMS = listOf(Form(10, 1, 16), Form(16, 1, 28), Form(26, 1, 44), Form(18, 2, 32), Form(24, 2, 43), Form(16, 4, 27))

  fun of(text: String): List<BooleanArray> {
    val bytes = text.toByteArray()
    val version = FORMS.indexOfFirst { bytes.size + 2 <= it.blocks * it.data } + 1
    require(version > 0) { "too long for this kind of code: ${bytes.size}" }
    val form = FORMS[version - 1]
    val sheet = Sheet(version)
    sheet.fill(woven(padded(bytes, form.blocks * form.data), form))
    return sheet.best()
  }

  private fun padded(bytes: ByteArray, room: Int): IntArray {
    val bits = ArrayList<Int>()
    fun put(value: Int, length: Int) = (length - 1 downTo 0).forEach { bits += value shr it and 1 }
    put(4, 4)
    put(bytes.size, 8)
    bytes.forEach { put(it.toInt() and 0xFF, 8) }
    repeat(minOf(4, room * 8 - bits.size)) { bits += 0 }
    while (bits.size % 8 != 0) bits += 0
    val all = bits.chunked(8) { eight -> eight.fold(0) { sum, bit -> sum * 2 + bit } }
    return IntArray(room) { all.getOrElse(it) { n -> if ((n - all.size) % 2 == 0) 0xEC else 0x11 } }
  }

  /** The blocks take turns, so that a scratch hits a little of each, and not all of one. */
  private fun woven(data: IntArray, form: Form): IntArray {
    val blocks = data.toList().chunked(form.data)
    val spares = blocks.map { spare(it, form.spare) }
    val woven = (0 until form.data).flatMap { n -> blocks.map { it[n] } } + (0 until form.spare).flatMap { n -> spares.map { it[n] } }
    return woven.toIntArray()
  }

  /** Multiplies in the field of 256 numbers that these codes calculate in. */
  private fun times(a: Int, b: Int): Int {
    var sum = 0
    for (bit in 7 downTo 0) {
      sum = sum shl 1 xor (sum shr 7) * 0x11D
      sum = sum xor (b shr bit and 1) * a
    }
    return sum
  }

  /** What makes good for what can't be read (Reed and Solomon). */
  private fun spare(data: List<Int>, count: Int): IntArray {
    val by = IntArray(count).also { it[count - 1] = 1 }
    var root = 1
    repeat(count) {
      for (n in by.indices) by[n] = times(by[n], root) xor if (n + 1 < count) by[n + 1] else 0
      root = times(root, 2)
    }
    var left = IntArray(count)
    for (one in data) {
      val factor = one xor left[0]
      left = IntArray(count) { (if (it + 1 < count) left[it + 1] else 0) xor times(by[it], factor) }
    }
    return left
  }

  private class Sheet(version: Int) {
    val size = version * 4 + 17
    private val dark = List(size) { BooleanArray(size) }
    private val fixed = List(size) { BooleanArray(size) }

    private fun fix(x: Int, y: Int, on: Boolean) {
      if (x !in 0 until size || y !in 0 until size) return
      dark[y][x] = on
      fixed[y][x] = true
    }

    init {
      for (n in 0 until size) {
        fix(6, n, n % 2 == 0)
        fix(n, 6, n % 2 == 0)
      }
      // The three large eyes, and a small one
      for ((x, y) in listOf(3 to 3, size - 4 to 3, 3 to size - 4)) for (dx in -4..4) for (dy in -4..4) {
        val ring = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
        fix(x + dx, y + dy, ring != 2 && ring != 4)
      }
      if (version > 1) for (dx in -2..2) for (dy in -2..2) fix(size - 7 + dx, size - 7 + dy, maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != 1)
      about(0)
    }

    /** Tells the reader which [mask] lies over it. Twice, in case one of them can't be read. */
    private fun about(mask: Int) {
      var rest = mask
      repeat(10) { rest = rest shl 1 xor (rest shr 9) * 0x537 }
      val bits = (mask shl 10 or rest) xor 0x5412
      fun bit(n: Int) = bits shr n and 1 == 1
      for (n in 0..5) fix(8, n, bit(n))
      fix(8, 7, bit(6))
      fix(8, 8, bit(7))
      fix(7, 8, bit(8))
      for (n in 9..14) fix(14 - n, 8, bit(n))
      for (n in 0..7) fix(size - 1 - n, 8, bit(n))
      for (n in 8..14) fix(8, size - 15 + n, bit(n))
      fix(8, size - 8, true)
    }

    /** Up and down in pairs of columns, from the right. */
    fun fill(data: IntArray) {
      var at = 0
      var right = size - 1
      while (right >= 1) {
        if (right == 6) right = 5
        for (step in 0 until size) for (side in 0..1) {
          val x = right - side
          val y = if (right + 1 and 2 == 0) size - 1 - step else step
          if (fixed[y][x] || at >= data.size * 8) continue
          dark[y][x] = data[at shr 3] shr (7 - (at and 7)) and 1 == 1
          at++
        }
        right -= 2
      }
    }

    private fun masked(mask: Int, x: Int, y: Int): Boolean = when (mask) {
      0 -> (x + y) % 2
      1 -> y % 2
      2 -> x % 3
      3 -> (x + y) % 3
      4 -> (x / 3 + y / 2) % 2
      5 -> x * y % 2 + x * y % 3
      6 -> (x * y % 2 + x * y % 3) % 2
      else -> ((x + y) % 2 + x * y % 3) % 2
    } == 0

    /** With the mask that leaves the fewest large plain places, which a camera could lose itself in. */
    fun best(): List<BooleanArray> = (0..7).map { mask ->
      about(mask)
      List(size) { y -> BooleanArray(size) { x -> dark[y][x] xor (!fixed[y][x] && masked(mask, x, y)) } }
    }.minBy(::plain)

    private fun plain(sheet: List<BooleanArray>): Int {
      var sum = 0
      for (line in 0 until size) for (across in listOf(true, false)) {
        var run = 0
        var last = false
        for (n in 0 until size) {
          val now = if (across) sheet[line][n] else sheet[n][line]
          run = if (n > 0 && now == last) run + 1 else 1
          last = now
          if (run == 5) sum += 3 else if (run > 5) sum++
        }
      }
      for (y in 1 until size) for (x in 1 until size) if (sheet[y][x] == sheet[y - 1][x] && sheet[y][x] == sheet[y][x - 1] && sheet[y][x] == sheet[y - 1][x - 1]) sum += 3
      val part = sheet.sumOf { row -> row.count { it } } * 20 / (size * size)
      return sum + kotlin.math.abs(part - 10) * 10
    }
  }
}
