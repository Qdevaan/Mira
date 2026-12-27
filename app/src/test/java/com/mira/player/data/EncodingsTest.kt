package com.mira.player.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.charset.Charset

class EncodingsTest {
  private val texts = mapOf(
    "windows-1251" to "Привет, как дела сегодня вечером?\nЯ не знаю, что тебе сказать. Мы должны идти.",
    "KOI8-R" to "Привет, как дела сегодня вечером?\nЯ не знаю, что тебе сказать. Мы должны идти.",
    "windows-1256" to "مرحبا، كيف حالك اليوم؟\nلا أعرف ماذا أقول لك. يجب أن نذهب الآن.",
    "windows-1253" to "Γεια σου, τι κάνεις σήμερα;\nΔεν ξέρω τι να σου πω. Πρέπει να φύγουμε.",
    "windows-1255" to "שלום, מה שלומך היום?\nאני לא יודע מה להגיד לך. אנחנו צריכים ללכת.",
    "windows-874" to "สวัสดี วันนี้เป็นอย่างไรบ้าง\nฉันไม่รู้จะบอกคุณอย่างไร เราต้องไปแล้ว",
    "Shift_JIS" to "こんにちは、今日はどうですか。\n何と言えばいいのか分かりません。行かなければ。",
    "EUC-KR" to "안녕하세요, 오늘 어떻게 지내세요?\n무슨 말을 해야 할지 모르겠어요. 가야 해요.",
    "GB18030" to "你好，你今天好吗？\n我不知道该对你说什么。我们要走了。",
    "Big5" to "你好，你今天好嗎？\n我不知道該對你說什麼。我們要走了。",
    "windows-1254" to "Merhaba, bugün nasılsın?\nSana ne diyeceğimi bilmiyorum. Gitmeliyiz, değil mi arkadaşım?",
    "windows-1250" to "Cześć, jak się dziś masz?\nNie wiem, co ci powiedzieć. Musimy już iść, bo jest późno, więc chodź tą drogą, była łatwa.",
    "windows-1252" to "Ça va aujourd'hui ? Où étais-tu ?\nJe ne sais pas quoi te dire. Nous devons y aller, c'est déjà trop tard, très tard.",
  )

  @Test
  fun `letters are read as they were written`() = texts.forEach { (name, text) ->
    val rows = "1\n00:00:01,000 --> 00:00:04,000\n$text\n"
    assertEquals(name, rows, Lines.decode(rows.toByteArray(Charset.forName(name))))
  }

  @Test
  fun `accents of the middle of Europe`() {
    val czech = "Ahoj, jak se dnes máš? Nevím, co ti mám říct. Už musíme jít, je příliš pozdě, že?"
    assertEquals(czech, Lines.decode(czech.toByteArray(Charset.forName("windows-1250"))))
    for (text in listOf("¿Cómo estás hoy? No sé qué decirte. Mañana será otro día.", "Größe zählt nicht. Schöne Grüße aus München!", "Não sei o que dizer. Amanhã será melhor, então vamos.")) {
      assertEquals(text, Lines.decode(text.toByteArray(Charset.forName("windows-1252"))))
    }
  }
}
