package com.mira.player.data

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VaultTest {
  @get:Rule
  val folder = TemporaryFolder()

  private val film = Random(1).nextBytes(700_001)

  private fun Bits.bytes(from: Long, length: Int): ByteArray {
    val into = ByteBuffer.allocate(length)
    while (into.hasRemaining()) if (read(into, from + into.position()) <= 0) break
    return into.array().copyOf(into.position())
  }

  @Test
  fun `a closed video reads the same from any place on`() {
    val key = Key()
    val plain = folder.newFile().apply { writeBytes(film) }
    val closed = folder.newFile()
    var heard = 0
    plain.inputStream().channel.bits().use { ClosedFile.make(it, closed, key) { bytes -> (heard + bytes).also { all -> heard = all } > 0 } }
    assertEquals(film.size * 2, heard)
    assertEquals(film.size + 32L, closed.length())
    // Nothing of it can be seen
    val inside = closed.readBytes()
    assertFalse((0 until 1000).any { at -> film.copyOfRange(at * 64, at * 64 + 16).contentEquals(inside.copyOfRange(32 + at * 64, 48 + at * 64)) })
    ClosedFile(closed, key).use { file ->
      assertEquals(film.size.toLong(), file.size)
      assertArrayEquals(film, file.bytes(0, film.size))
      for (from in listOf(0, 1, 15, 16, 17, 131_071, 131_072, 500_003, film.size - 1)) {
        assertArrayEquals(film.copyOfRange(from, minOf(from + 200_000, film.size)), file.bytes(from.toLong(), minOf(200_000, film.size - from)))
      }
      assertEquals(-1, file.read(ByteBuffer.allocate(10), film.size.toLong()))
      val back = folder.newFile()
      ClosedFile.undo(file, back) { true }
      assertArrayEquals(film, back.readBytes())
    }
    assertThrows(IOException::class.java) { ClosedFile(closed, Key()) }
    assertThrows(IOException::class.java) { ClosedFile(plain, key) }
  }

  @Test
  fun `an empty video is fine too`() {
    val key = Key()
    val closed = folder.newFile()
    folder.newFile().inputStream().channel.bits().use { ClosedFile.make(it, closed, key) { true } }
    assertEquals(0L, ClosedFile(closed, key).use { it.size })
  }

  @Test
  fun `the code opens the lock however it is typed`() {
    val key = Key()
    val code = Code.new()
    assertTrue(Regex("([0-9A-Z]{4}-){5}[0-9A-Z]{4}").matches(code))
    val lock = Code.lock(key, code)
    assertEquals(key.text(), Code.open(lock, code)?.text())
    assertEquals(key.text(), Code.open(lock, code.lowercase().replace('-', ' ').replace('0', 'o').replace('1', 'l'))?.text())
    assertNull(Code.open(lock, Code.new()))
    assertEquals(code.takeLast(4), Code.last(code))
    val closed = key.close("names".toByteArray())
    assertEquals("names", key.open(closed)?.decodeToString())
    assertNull(Key().open(closed))
    assertNull(key.open(closed.also { it[it.size - 1]++ }))
  }

  private class Place(val root: File) {
    val key = Key()
    val lock = Code.lock(key, "code")
    val vault = VaultFolder(root) { key.takeIf { _ -> it.id == lock.id } }

    fun turn(one: Hidden) {
      vault.copy(one) { true }
      vault.swap(one)
    }
  }

  private fun Place.hides(name: String): Hidden {
    val file = File(root, name).apply { writeBytes(film) }
    return Hidden("id-$name", name, file.path, film.size.toLong()).also { vault.hide(file, it) }
  }

  private fun VaultFolder.names() = folder.list().orEmpty().toSortedSet()

  @Test
  fun `videos are encrypted and come back`() {
    val here = Place(folder.newFolder())
    val vault = here.vault
    val one = here.hides("One.mkv")
    vault.lock(here.lock)
    vault.tidy()
    assertTrue(vault.needsTurning(one))
    here.turn(one)
    assertFalse(vault.needsTurning(one))
    assertEquals(sortedSetOf(".nomedia", "key.copy.json", "key.json", "id-One.mkv.closed", "list.closed"), vault.names())
    // The whole name: three letters are found by chance in so many random bytes
    assertFalse(vault.folder.listFiles()!!.any { "One.mkv" in it.readText() })
    // Without the key
    val stranger = VaultFolder(here.root)
    assertTrue(stranger.shut)
    assertThrows(IOException::class.java) { stranger.all() }
    // One more, which is first put away and encrypted then
    val two = here.hides("Two.mkv")
    assertEquals(listOf(one, two), vault.all())
    here.turn(two)
    // One is wanted back
    val wanted = one.copy(back = true)
    vault.change(wanted)
    assertTrue(vault.needsTurning(wanted))
    here.turn(wanted)
    assertArrayEquals(film, vault.giveBack(wanted).readBytes())
    // And the others are only decrypted
    vault.lock(here.lock.copy(leaving = true))
    assertFalse(vault.unlockIfDone())
    here.turn(two)
    assertTrue(vault.unlockIfDone())
    assertEquals(sortedSetOf(".nomedia", "id-Two.mkv", "list.json"), vault.names())
    assertEquals(listOf(two), VaultFolder(here.root).all())
    assertArrayEquals(film, vault.fileOf(two).readBytes())
  }

  @Test
  fun `whatever is interrupted, no video is lost`() {
    val here = Place(folder.newFolder())
    val vault = here.vault
    val one = here.hides("One.mkv")
    vault.lock(here.lock)
    // Ended in the middle of the copy
    assertThrows(IOException::class.java) { vault.copy(one) { false } }
    assertTrue("id-One.mkv.new" in vault.names())
    vault.tidy()
    assertFalse("id-One.mkv.new" in vault.names())
    assertArrayEquals(film, vault.fileOf(one).readBytes())
    // Ended before the old one was deleted
    here.turn(one)
    vault.fileOf(one).writeBytes(film)
    vault.tidy()
    assertFalse(vault.fileOf(one).exists())
    assertArrayEquals(film, ClosedFile(vault.closedOf(one), here.key).use { it.bytes(0, film.size) })
    // One of the two files with the key is damaged
    File(vault.folder, "key.json").writeText("{")
    assertEquals(here.lock, vault.lock)
    // Deleted while it was being decrypted
    vault.lock(here.lock.copy(leaving = true))
    vault.copy(one) { true }
    assertTrue(vault.remove(one))
    vault.swap(one)
    assertEquals(emptyList<Hidden>(), vault.all())
    assertFalse(vault.names().any { "One" in it })
  }

  @Test
  fun `who lost the code begins anew, and nothing is deleted`() {
    val here = Place(folder.newFolder())
    here.hides("One.mkv")
    here.vault.lock(here.lock)
    here.vault.tidy()
    val stranger = VaultFolder(here.root)
    stranger.putAside()
    assertFalse(stranger.shut)
    assertEquals(emptyList<Hidden>(), stranger.all())
    assertTrue(File(here.root, ".Mira private locked 1/list.closed").exists())
  }

  @Test
  fun `the phone keeps its keys`() {
    val file = File(folder.newFolder(), "private.key")
    val key = Key()
    val lock = Code.lock(key, "code")
    Ring(file, String::reversed, String::reversed).keep(Held(lock, key.text(), "code"))
    assertEquals(key.text(), Ring(file, String::reversed, String::reversed).of(lock)?.text())
    // Its store of keys doesn't answer. What can't be read stays
    val deaf = Ring(file, String::reversed) { null }
    assertNull(deaf.of(lock))
    deaf.keep(Held(Code.lock(key, "x"), key.text(), "x"))
    assertTrue(File(file.path + ".unread").exists())
    val ring = Ring(File(folder.newFolder(), "k"), { it }, { it })
    ring.keep(Held(lock, key.text(), "code"))
    assertNotNull(ring.of(lock))
    ring.drop(lock.id)
    assertNull(ring.of(lock))
  }
}
