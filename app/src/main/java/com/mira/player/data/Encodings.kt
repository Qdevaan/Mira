package com.mira.player.data

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Finds out how a text was written before there was UTF-8, by how often its letters are used in the languages it could be. */
internal object Encodings {
  /** The letters that make up most of a text. */
  private val OFTEN = mapOf(
    "windows-1251" to "оеаинтсрвлкмдпуяыіч", "KOI8-R" to "оеаинтсрвлкмдпуяыч", "windows-1256" to "اليمنتوربةعدسفهكأحقجپچںےہی", "windows-1253" to "αοιετσνηυρπκμλςάέήίόύω",
    "windows-1255" to "יוהלאתרשמבנםח", "windows-874" to "านรกเอมยลวดทส่้ีิั",
  )

  // Those that Chinese can't do without, in both of its scripts
  private const val CHINESE = "的是不我一有大在人了中到要你他她这這个個们們来來说說就好吗嗎什么麼没沒"

  fun guess(bytes: ByteArray): String {
    val high = bytes.count { it < 0 }
    if (high == 0) return WESTERN
    asian(bytes)?.let { return it }
    val latin = bytes.count { it in 65..90 || it in 97..122 }
    // Where most letters are plain ones, only the accents are missing
    if (latin > high * 2) return accents(bytes, high)
    return OFTEN.maxByOrNull { (name, letters) -> part(bytes, name, letters) }!!.takeIf { (name, letters) -> part(bytes, name, letters) > 0.4 }?.key ?: accents(bytes, high)
  }

  private fun part(bytes: ByteArray, name: String, letters: String): Double {
    val all = String(bytes, Charset.forName(name)).filter { it.code > 127 }
    return if (all.isEmpty()) 0.0 else all.count { it in letters }.toDouble() / all.length
  }

  private fun asian(bytes: ByteArray): String? {
    fun read(name: String) = runCatching {
      Charset.forName(name).newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).filter { it.code > 127 }
    }.getOrNull()?.takeIf { it.isNotEmpty() }

    fun CharSequence.part(which: (Char) -> Boolean) = count(which).toDouble() / length
    if ((read("Shift_JIS")?.part { it in 'ぁ'..'ん' || it in 'ァ'..'ー' } ?: 0.0) > 0.3) return "Shift_JIS"
    if ((read("EUC-KR")?.part { it in '가'..'힣' } ?: 0.0) > 0.85) return "EUC-KR"
    return listOf("GB18030", "Big5").associateWith { name -> read(name)?.part { it in CHINESE } ?: 0.0 }.maxByOrNull { it.value }?.takeIf { it.value > 0.08 }?.key
  }

  private fun accents(bytes: ByteArray, high: Int): String {
    fun count(vararg codes: Int) = bytes.count { it < 0 && (it.toInt() and 0xFF) in codes }
    // Within a word these can only be letters of Turkish: ğ, ı and ş
    if (count(0xF0) > 0 && count(0xF0, 0xFD, 0xFE) * 4 >= high) return "windows-1254"
    // Polish ł, ą and ś, then Czech š, ž, ě and ř, then Hungarian ő and ű
    if (count(0xB3, 0xB9, 0x9C) * 4 >= high) return "windows-1250"
    if (count(0x9A, 0x9E) > 0 && count(0x9A, 0x9E, 0xEC, 0xF8) * 5 >= high) return "windows-1250"
    if (count(0xF5) > 0 && count(0xF5, 0xFB) * 12 >= high && count(0xE3) == 0) return "windows-1250"
    return WESTERN
  }

  private const val WESTERN = "windows-1252"
}
