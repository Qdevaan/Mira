package com.mira.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class UpdatesTest {
  private fun release(tag: String, more: String = "", file: String = "Mira.apk") =
    """{"tag_name":"$tag","body":"What is new",$more"assets":[{"name":"$file","url":"https://api.github.com/a/$tag","size":5,"digest":"sha256:ab"}]}"""

  @Test
  fun `the newest one counts, whatever the order`() {
    val newest = Updates.pick("[${release("v1.0.9")},${release("v1.0.31")},${release("v1.0.4")}]", "Mira.apk")!!
    assertEquals(Release(31, "1.0.31", "What is new", "https://api.github.com/a/v1.0.31", 5, "ab"), newest)
  }

  @Test
  fun `what isn't meant for everybody or for this phone is left out`() {
    val list = "[${release("v1.0.50", "\"draft\":true,")},${release("v1.0.49", "\"prerelease\":true,")},${release("v1.0.48", file = "Mira-x86_64.apk")},${release("test")},${release("v1.0.3")}]"
    assertEquals(3, Updates.pick(list, "Mira.apk")!!.build)
    assertNull(Updates.pick("[]", "Mira.apk"))
  }

  @Test
  fun `what was written for a web page is read as plain words`() {
    assertEquals(
      "New look:\n•  A bar of glass\n•  See the pictures\n\n2 - 1 stays, and so does a_b",
      Updates.plain("## New look:\r\n- A **bar** of glass\r\n* See [the pictures](https://example.com/a)\r\n\r\n2 - 1 stays, and so does `a_b`\r\n"),
    )
  }

  @Test
  fun `old settings keep their meaning`() {
    val old = Kept.JSON.decodeFromString(Settings.serializer(), """{"subtitleLook":{"yellow":true,"box":true,"scale":1.2}}""")
    assertEquals(Ink.YELLOW, old.subtitleLook.colour)
    assertEquals(Edge.BOX, old.subtitleLook.border)
    assertTrue(old.subtitleLook.wrap)
    assertEquals(Ink.WHITE, SubtitleLook().colour)
  }

  @Test
  fun `old letters are told from new ones`() {
    val text = "1\n00:00:01,000 --> 00:00:02,000\nПривет, как дела?\n"
    assertTrue(Lines.isPlain(text.toByteArray()))
    assertTrue(Lines.isPlain("only ascii".toByteArray()))
    val old = text.toByteArray(Charset.forName("windows-1251"))
    assertFalse(Lines.isPlain(old))
    assertEquals(text, Lines.decode(old, "windows-1251"))
  }
}
