package com.mira.player.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mserref.NtStatus
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ImpersonationLevel
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File
import com.hierynomus.smbj.share.PipeShare
import com.mira.player.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.EnumSet
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** A PC whose shared folders one has signed in to. */
@Serializable
data class Pc(val id: String, val name: String, val host: String, val user: String, /** Encrypted. */ val password: String)

data class FoundPc(val host: String, val name: String)

/** What is in a folder of a PC. */
data class Listing(val folders: List<String>, val videos: List<Video>, val subtitles: List<Uri> = emptyList())

/** A file on a PC. The first part of the path is the shared folder. */
data class Place(val pc: String, val share: String, val path: String) {
  companion object {
    fun of(uri: Uri): Place? {
      val parts = uri.pathSegments
      return if (uri.authority != FAR || parts.size < 3) null else Place(parts[0], parts[1], parts.drop(2).joinToString("\\"))
    }
  }
}

/** Videos on the PCs in the same network, the way Windows shares folders (SMB). Everything here waits for the network. */
class Pcs(context: Context, scope: CoroutineScope) {
  val all = Kept(context.filesDir.resolve("pcs.json"), ListSerializer(Pc.serializer()), emptyList(), scope)

  private class Link(val session: Session) {
    val shares = ConcurrentHashMap<String, DiskShare>()
  }

  private val links = HashMap<String, Link>()
  private val client by lazy {
    SMBClient(
      SmbConfig.builder().withTimeout(10, TimeUnit.SECONDS).withSoTimeout(0).withBufferSize(1 shl 20).withDirectoryLeasingEnabled(false)
        .withSocketFactory(Quick).build(),
    )
  }

  /** What each folder held when it was last looked at, so that going back takes no time. */
  private val looked = ConcurrentHashMap<String, Listing>()

  fun lastSeen(pc: Pc, path: String): Listing? = looked["${pc.id}/$path"]

  /** The shared folders for an empty path. */
  fun list(pc: Pc, path: String): Listing {
    val listing = with(pc) { link ->
      if (path.isEmpty()) return@with Listing(shares(pc, link), emptyList())
      val share = path.substringBefore('/')
      val inside = path.substringAfter('/', "")
      val folders = ArrayList<String>()
      val videos = ArrayList<Video>()
      val subtitles = ArrayList<Uri>()
      for (entry in link.disk(share).list(inside.replace('/', '\\'))) {
        val name = entry.fileName
        if (name.startsWith(".") || entry.fileAttributes and HIDDEN != 0L) continue
        val kind = name.substringAfterLast('.', "").lowercase()
        when {
          entry.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value != 0L -> folders += name
          kind in VIDEOS -> videos += Video(
            address = address(pc, "$path/$name").toString(), name = name, folder = pc.name, size = entry.endOfFile, added = entry.lastWriteTime.toEpochMillis() / 1000,
          )
          kind in SUBTITLES -> subtitles += address(pc, "$path/$name")
        }
      }
      Listing(folders.sortedBy { it.lowercase() }, Library.sorted(videos, SortBy.NAME), subtitles)
    }
    looked["${pc.id}/$path"] = listing
    return listing
  }

  private fun address(pc: Pc, path: String): Uri =
    path.split('/').fold(Uri.Builder().scheme("content").authority(FAR).appendPath(pc.id)) { all, part -> all.appendPath(part) }.build()

  private fun shares(pc: Pc, link: Link): List<String> {
    val pipes = link.session.connectShare("IPC$") as? PipeShare ?: throw IOException("no pipes")
    return pipes.use {
      it.open(
        "srvsvc", SMB2ImpersonationLevel.Impersonation, EnumSet.of(AccessMask.MAXIMUM_ALLOWED), null,
        EnumSet.of(SMB2ShareAccess.FILE_SHARE_READ, SMB2ShareAccess.FILE_SHARE_WRITE), SMB2CreateDisposition.FILE_OPEN, null,
      ).use { pipe ->
        Shares.of(pc.host, pipe::transact) {
          val part = ByteArray(8192)
          part.copyOf(pipe.read(part).coerceAtLeast(0))
        }
      }
    }
  }

  private val doorway = Doorway { path -> PcFile(this, Place.of(Uri.parse("content://$FAR$path")) ?: throw IOException("no file on a PC")) }

  /** Where the engine finds a file on a PC. */
  fun address(uri: Uri): String = doorway.address(uri.encodedPath.orEmpty())

  fun open(place: Place): File {
    val pc = all.now.firstOrNull { it.id == place.pc } ?: throw IOException("an unknown PC")
    return with(pc) { link ->
      link.disk(place.share).openFile(place.path, EnumSet.of(AccessMask.GENERIC_READ), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null)
    }
  }

  /** Subtitles that lie next to a video under the same name. The language of the phone comes first. */
  fun beside(video: Video): List<Uri> {
    val place = Place.of(video.uri) ?: return emptyList()
    val pc = all.now.firstOrNull { it.id == place.pc } ?: return emptyList()
    val folder = video.uri.pathSegments.drop(1).dropLast(1).joinToString("/")
    val name = video.name.substringBeforeLast('.').lowercase()
    val language = Locale.getDefault()
    val own = listOf(language.language, runCatching { language.isO3Language }.getOrDefault(""), language.getDisplayLanguage(Locale.ENGLISH).lowercase())
    return (lastSeen(pc, folder) ?: runCatching { list(pc, folder) }.getOrNull())?.subtitles.orEmpty()
      .filter { it.lastPathSegment.orEmpty().lowercase().startsWith(name) }
      .sortedBy { uri -> if (uri.lastPathSegment.orEmpty().lowercase().drop(name.length).split('.', '-', '_', ' ').any { it.isNotEmpty() && it in own }) 0 else 1 }
      .take(8)
  }

  private fun Link.disk(share: String): DiskShare =
    shares[share]?.takeIf { it.isConnected } ?: (session.connectShare(share) as? DiskShare ?: throw IOException("$share is no folder")).also { shares[share] = it }

  /** Once more if it was the connection. It ends when the phone or the PC sleeps. */
  private fun <T> with(pc: Pc, what: (Link) -> T): T {
    val old = synchronized(links) { links[pc.id] }
    try {
      return what(link(pc))
    } catch (e: Exception) {
      if (old == null || answered(e)) throw e
      Log.i("Mira", "the connection to the PC is gone, once more")
      drop(pc, old)
      return what(link(pc))
    }
  }

  private fun link(pc: Pc): Link = synchronized(links) {
    links[pc.id]?.takeIf { it.session.connection.isConnected }?.let { return it }
    val who = if (pc.user.isEmpty()) {
      AuthenticationContext.guest()
    } else {
      // Such as OFFICE\anna
      AuthenticationContext(pc.user.substringAfter('\\'), Secret.open(pc.password).orEmpty().toCharArray(), pc.user.substringBefore('\\', ""))
    }
    Link(client.connect(pc.host).authenticate(who)).also { links[pc.id] = it }
  }

  private fun drop(pc: Pc, old: Link? = null) {
    val link = synchronized(links) { links[pc.id]?.takeIf { old == null || it === old }?.also { links.remove(pc.id) } } ?: return
    runCatching { link.session.connection.close(true) }
  }

  fun forget(pc: Pc) {
    all.change { them -> them.filter { it.id != pc.id } }
    drop(pc)
    looked.keys.removeAll { it.startsWith(pc.id) }
  }

  /** All PCs in this network that share anything. */
  @OptIn(ExperimentalCoroutinesApi::class)
  suspend fun find(): List<FoundPc> = coroutineScope {
    val many = Dispatchers.IO.limitedParallelism(64)
    val own = NetworkInterface.getNetworkInterfaces().asSequence().filter { it.isUp && !it.isLoopback && MOBILE.none(it.name::startsWith) }
      .flatMap { it.inetAddresses.asSequence() }.filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }.toList()
    val near = own.flatMap { me -> (1..254).map { last -> me.address.copyOf().also { it[3] = last.toByte() } } }.distinctBy { it.toList() }
      .filter { address -> own.none { it.address.contentEquals(address) } }
    near.map { address ->
      async(many) {
        val there = InetAddress.getByAddress(address)
        val open = runCatching { Socket().use { it.connect(InetSocketAddress(there, 445), 700) } }.isSuccess
        if (open) FoundPc(there.hostAddress.orEmpty(), nameOf(there) ?: there.hostAddress.orEmpty()) else null
      }
    }.awaitAll().filterNotNull().distinctBy { it.name }.sortedBy { it.name.lowercase() }
  }

  private fun nameOf(there: InetAddress): String? = runCatching {
    DatagramSocket().use { socket ->
      socket.soTimeout = 1_000
      socket.send(DatagramPacket(PcName.QUESTION, PcName.QUESTION.size, there, 137))
      val answer = DatagramPacket(ByteArray(1024), 1024)
      socket.receive(answer)
      PcName.read(answer.data, answer.length)
    }
  }.getOrNull()

  companion object {
    private val VIDEOS = setOf(
      "mkv", "mp4", "m4v", "avi", "mov", "wmv", "flv", "f4v", "webm", "ts", "m2ts", "mts", "mpg", "mpeg", "vob", "ogv", "ogm", "3gp", "rm", "rmvb", "asf", "divx", "mxf",
    )
    private val SUBTITLES = setOf("srt", "ass", "ssa", "vtt")
    private val MOBILE = listOf("rmnet", "ccmni", "tun", "ppp")
    private val HIDDEN = FileAttributes.FILE_ATTRIBUTE_HIDDEN.value or FileAttributes.FILE_ATTRIBUTE_SYSTEM.value

    private fun status(e: Throwable): NtStatus? = generateSequence(e) { it.cause }.take(8).filterIsInstance<SMBApiException>().firstOrNull()?.status

    /** The PC is there and said no. */
    private fun answered(e: Throwable): Boolean = status(e).let { it != null && it != NtStatus.STATUS_USER_SESSION_DELETED && it != NtStatus.STATUS_NETWORK_NAME_DELETED && it != NtStatus.STATUS_FILE_CLOSED }

    /** In words for the one who sees it. */
    val PASSWORD get() = tr("The PC doesn't accept this name or password.")

    fun why(e: Throwable): String {
      Log.w("Mira", "trouble with the PC", e)
      return when (status(e)) {
        null -> tr("The PC can't be reached. Is it on, and on the same Wi-Fi?")
        NtStatus.STATUS_ACCESS_DENIED -> tr("The PC doesn't let you in here.")
        NtStatus.STATUS_OBJECT_NAME_NOT_FOUND, NtStatus.STATUS_OBJECT_PATH_NOT_FOUND, NtStatus.STATUS_BAD_NETWORK_NAME -> tr("This folder isn't there any more.")
        else -> PASSWORD
      }
    }
  }
}
