package com.mira.player.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable

private val RANDOM = SecureRandom()

private fun random(size: Int) = ByteArray(size).also(RANDOM::nextBytes)

private fun ByteArray.text(): String = Base64.getEncoder().encodeToString(this)

private fun String.bytes(): ByteArray = Base64.getDecoder().decode(this)

/** Closes and opens the private videos. Each file gets a key of its own, made from this one. */
class Key(private val bytes: ByteArray = random(32)) {
  private fun from(what: String, salt: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
    init(SecretKeySpec(bytes, "HmacSHA256"))
    update(what.toByteArray())
    doFinal(salt)
  }

  internal fun forFile(salt: ByteArray) = SecretKeySpec(from("file", salt), "AES")

  /** At the beginning of a file, to know a wrong key before a picture is made of noise. */
  internal fun mark(salt: ByteArray): ByteArray = from("mark", salt).copyOf(8)

  /** For little things such as the list of names. */
  fun close(plain: ByteArray): ByteArray {
    val start = random(12)
    return start + small(Cipher.ENCRYPT_MODE, start).doFinal(plain)
  }

  /** Null if it was closed with another key, or was changed since. */
  fun open(closed: ByteArray): ByteArray? = runCatching {
    small(Cipher.DECRYPT_MODE, closed.copyOf(12)).doFinal(closed, 12, closed.size - 12)
  }.getOrNull()

  private fun small(mode: Int, start: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").apply {
    init(mode, SecretKeySpec(from("list", ByteArray(0)), "AES"), GCMParameterSpec(128, start))
  }

  fun text(): String = bytes.text()

  companion object {
    fun of(text: String) = Key(text.bytes())
  }
}

/** Lies beside the videos: the key, closed with the code that was written down. */
@Serializable
data class LockFile(
  val id: String,
  val salt: String,
  val rounds: Int,
  val key: String,
  /** On the way back: everything is being opened again. */
  val leaving: Boolean = false,
)

/** What one writes down, to open the videos after the app or the phone was lost. */
object Code {
  // Without letters that look like numbers
  private const val SIGNS = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
  private const val LENGTH = 24
  private const val ROUNDS = 100_000

  /** 120 bits, so that nobody finds it by trying. */
  fun new(): String = (1..LENGTH).map { SIGNS[RANDOM.nextInt(SIGNS.length)] }.joinToString("").chunked(4).joinToString("-")

  /** The same, however it was typed. */
  fun tidy(typed: String): String = typed.uppercase(java.util.Locale.ROOT).replace('O', '0').replace('I', '1').replace('L', '1').filter { it in SIGNS }

  fun last(code: String): String = tidy(code).takeLast(4)

  fun lock(key: Key, code: String): LockFile {
    val salt = random(16)
    return LockFile(random(8).joinToString("") { "%02x".format(it) }, salt.text(), ROUNDS, by(code, salt, ROUNDS).close(key.text().toByteArray()).text())
  }

  /** Null if it is another code. */
  fun open(lock: LockFile, code: String): Key? = by(code, lock.salt.bytes(), lock.rounds).open(lock.key.bytes())?.let { Key.of(it.decodeToString()) }

  private fun by(code: String, salt: ByteArray, rounds: Int): Key =
    Key(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(tidy(code).toCharArray(), salt, rounds, 256)).encoded)
}

/**
 * A closed video, readable from any place on, as playing it needs.
 *
 * It begins with [MAGIC], the salt and the key's mark. The rest is the video in AES-256-CTR, counted from zero.
 */
class ClosedFile(private val file: FileChannel, key: Key) : Bits {
  constructor(file: File, key: Key) : this(file.inputStream().channel, key)

  override val size = file.size() - HEAD
  private val cipher = Cipher.getInstance(HOW)
  private val own: SecretKeySpec

  /** Where the cipher stands. Going on from there is much faster than starting anew. */
  private var next = -1L
  private val raw = ByteArray(PART)
  private val open = ByteArray(PART + 32)

  init {
    try {
      val head = ByteBuffer.allocate(HEAD)
      while (head.hasRemaining()) if (file.read(head, head.position().toLong()) <= 0) break
      val all = head.array()
      if (head.hasRemaining() || !all.copyOf(8).contentEquals(MAGIC)) throw IOException("this isn't a closed video")
      val salt = all.copyOfRange(8, 24)
      if (!MessageDigest.isEqual(all.copyOfRange(24, 32), key.mark(salt))) throw IOException("this needs another key")
      own = key.forFile(salt)
    } catch (e: Exception) {
      file.close()
      throw e
    }
  }

  @Synchronized
  override fun read(into: ByteBuffer, from: Long): Int {
    val wanted = minOf(into.remaining().toLong(), PART.toLong(), size - from).toInt()
    if (wanted <= 0) return if (into.hasRemaining()) -1 else 0
    val part = ByteBuffer.wrap(raw, 0, wanted)
    while (part.hasRemaining()) if (file.read(part, HEAD + from + part.position()) <= 0) break
    val got = part.position()
    if (got == 0) return -1
    if (from != next) {
      next = -1
      cipher.init(Cipher.DECRYPT_MODE, own, place(from / 16))
      val over = (from % 16).toInt()
      if (over > 0) cipher.update(ByteArray(over), 0, over, open, 0)
    }
    if (cipher.update(raw, 0, got, open, 0) != got) throw IOException("the cipher keeps something back")
    next = from + got
    into.put(open, 0, got)
    return got
  }

  @Synchronized
  override fun close() = file.close()

  companion object {
    private const val HOW = "AES/CTR/NoPadding"
    private val MAGIC = "MIRA-1\r\n".toByteArray()
    private const val HEAD = 32
    private const val PART = 128 * 1024

    private fun place(block: Long) = IvParameterSpec(ByteBuffer.allocate(16).putLong(0).putLong(block).array())

    /** Writes a closed copy and looks whether it is right. [goOn] hears of each part, and false ends it. */
    fun make(from: Bits, into: File, key: Key, goOn: (Int) -> Boolean) {
      val salt = random(16)
      val cipher = Cipher.getInstance(HOW).apply { init(Cipher.ENCRYPT_MODE, key.forFile(salt), place(0)) }
      FileOutputStream(into).use { to ->
        to.write(MAGIC + salt + key.mark(salt))
        val closed = ByteArray(PART + 32)
        from.each(goOn) { part, length ->
          if (cipher.update(part, 0, length, closed, 0) != length) throw IOException("the cipher keeps something back")
          to.write(closed, 0, length)
        }
        to.fd.sync()
      }
      ClosedFile(into, key).use { same(from, it, goOn) }
    }

    /** The other way round. */
    fun undo(from: Bits, into: File, goOn: (Int) -> Boolean) {
      FileOutputStream(into).use { to ->
        from.each(goOn) { part, length -> to.write(part, 0, length) }
        to.fd.sync()
      }
      into.inputStream().channel.bits().use { same(from, it, goOn) }
    }

    /** Nothing is deleted before this is sure. */
    private fun same(one: Bits, other: Bits, goOn: (Int) -> Boolean) {
      if (one.size != other.size) throw IOException("the copy isn't whole")
      val there = ByteBuffer.allocate(PART)
      var at = 0L
      one.each(goOn) { part, length ->
        there.clear().limit(length)
        while (there.hasRemaining()) if (other.read(there, at + there.position()) <= 0) throw IOException("the copy isn't whole")
        for (i in 0 until length) if (part[i] != there.get(i)) throw IOException("the copy isn't right")
        at += length
      }
    }

    private fun Bits.each(goOn: (Int) -> Boolean, what: (ByteArray, Int) -> Unit) {
      val part = ByteBuffer.allocate(PART)
      var at = 0L
      while (at < size) {
        part.clear().limit(minOf(PART.toLong(), size - at).toInt())
        while (part.hasRemaining()) if (read(part, at + part.position()) <= 0) throw IOException("the file ends too early")
        val length = part.position()
        what(part.array(), length)
        at += length
        if (!goOn(length)) throw IOException("it was stopped")
      }
    }
  }
}

/** A key as the phone keeps it, with what belongs to it. */
@Serializable
data class Held(val lock: LockFile, val key: String, val code: String)

/** The keys this phone has. [close] and [open] use one that never leaves it. */
class Ring(private val file: File, private val close: (String) -> String, private val open: (String) -> String?) {
  private var held: List<Held>? = null

  @Synchronized
  fun all(): List<Held> = held ?: read().orEmpty().also { held = it }

  fun of(lock: LockFile): Key? = all().firstOrNull { it.lock.id == lock.id }?.let { Key.of(it.key) }

  @Synchronized
  fun keep(new: Held) = write(all().filter { it.lock.id != new.lock.id } + new)

  @Synchronized
  fun drop(id: String) {
    if (all().any { it.lock.id == id }) write(all().filter { it.lock.id != id })
  }

  private fun read(): List<Held>? = runCatching {
    if (file.exists()) Kept.JSON.decodeFromString<List<Held>>(open(file.readText()) ?: return@runCatching null) else null
  }.getOrNull()

  private fun write(all: List<Held>) {
    // What can't be read isn't written over. It may only be the phone's store of keys that doesn't answer just now
    if (file.exists() && read() == null) file.renameTo(File(file.path + ".unread"))
    whole(file, close(Kept.JSON.encodeToString(all)).toByteArray())
    held = all
  }
}

/** Writes a small file whole or not at all, and only comes back once it is on the disk. */
internal fun whole(file: File, bytes: ByteArray) {
  val new = File(file.path + ".making")
  FileOutputStream(new).use {
    it.write(bytes)
    it.fd.sync()
  }
  if (!new.renameTo(file)) throw IOException("Can't write ${file.name}")
}
