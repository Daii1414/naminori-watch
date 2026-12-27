package com.nagi.naminori.watch

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

/**
 * Files of downloaded cards (photos, recorded audio) live in the app's permanent storage
 * (filesDir, not cacheDir: the system never clears it). The review screen and the audio
 * player look for a file under the same name and use it even without the internet.
 */
object MediaFiles {
    private val AUDIO_EXT = setOf("m4a", "mp3", "ogg", "opus", "aac", "wav")

    fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun imagesDir(context: Context): File = File(context.filesDir, "images").apply { mkdirs() }
    fun audioDir(context: Context): File = File(context.filesDir, "audio").apply { mkdirs() }

    /** Photo file name for a `/api/media/...` image path (same key the photo loader uses). */
    fun imageName(path: String): String = sha1(path) + "." + path.substringAfterLast('.', "img").take(5)

    /** Audio file name for a clip: recordings use key "r:<path>", TTS uses "t:<url>". */
    fun audioName(key: String, url: String): String {
        val ext = when {
            url.contains(".m4a", ignoreCase = true) -> ".m4a"
            url.contains(".mp3", ignoreCase = true) || key.startsWith("t:") -> ".mp3"
            else -> ".bin"
        }
        return sha1(key) + ext
    }

    fun isAudioPath(path: String): Boolean =
        path.substringAfterLast('.', "").lowercase().take(5) in AUDIO_EXT

    fun imageFile(context: Context, path: String): File = File(imagesDir(context), imageName(path))

    /** Same file [AudioPlayer] uses for a recorded clip (`/api/media/<file>.m4a`). */
    fun recordingFile(context: Context, path: String): File =
        File(audioDir(context), audioName("r:$path", path))

    fun fileFor(context: Context, path: String): File =
        if (isAudioPath(path)) recordingFile(context, path) else imageFile(context, path)
}

/** Info about a deck saved for offline review (meta.json in the deck's folder). */
data class OfflineMeta(
    val deckId: String,   // deck key: deck uuid or "all"
    val deckName: String,
    val savedAt: Long,
    val cards: Int,
    val media: Int,       // media files actually saved
    val bytes: Long       // cards file + media files
)

/** State of the offline deck on screen: saved deck info and the running download counters. */
data class OfflineUi(
    val deckId: String? = null,   // deck key the fields below belong to
    val meta: OfflineMeta? = null,
    val syncing: Boolean = false,
    val cards: Int = 0,
    val cardsTotal: Int = 0,      // 0 while the card list is still being downloaded
    val media: Int = 0,
    val mediaTotal: Int = 0,
    val bytes: Long = 0L,
    val error: String? = null
)

/** Files of the offline decks in filesDir/offline/<deck>. */
object OfflineStore {
    fun key(deckId: String?): String = deckId?.takeIf { it.isNotBlank() } ?: "all"

    fun dir(context: Context, key: String): File = File(File(context.filesDir, "offline"), key)

    fun cardsFile(context: Context, key: String): File = File(dir(context, key), "cards.jsonl")
    private fun metaFile(context: Context, key: String): File = File(dir(context, key), "meta.json")
    private fun doneFile(context: Context, key: String): File = File(dir(context, key), "done.txt")
    private fun marksFile(context: Context, key: String): File = File(dir(context, key), "offline_marks.txt")
    private fun mediaFile(context: Context, key: String): File = File(dir(context, key), "media.txt")
    fun tmpFile(context: Context, key: String): File = File(dir(context, key), "cards.tmp")

    fun readMeta(context: Context, key: String): OfflineMeta? {
        val f = metaFile(context, key)
        if (!f.exists()) return null
        return try {
            val o = JSONObject(f.readText(Charsets.UTF_8))
            val id = o.str("deckId") ?: key
            OfflineMeta(
                deckId = id,
                deckName = o.optString("deckName", ""),
                savedAt = o.optLong("savedAt", 0L),
                cards = o.optInt("cards", 0),
                media = o.optInt("media", 0),
                bytes = o.optLong("bytes", 0L)
            )
        } catch (e: Exception) {
            null
        }
    }

    fun writeMeta(context: Context, key: String, meta: OfflineMeta) {
        dir(context, key).mkdirs()
        val o = JSONObject()
            .put("deckId", meta.deckId)
            .put("deckName", meta.deckName)
            .put("savedAt", meta.savedAt)
            .put("cards", meta.cards)
            .put("media", meta.media)
            .put("bytes", meta.bytes)
        metaFile(context, key).writeText(o.toString(), Charsets.UTF_8)
    }

    fun writeMediaList(context: Context, key: String, paths: Collection<String>) {
        dir(context, key).mkdirs()
        mediaFile(context, key).writeText(paths.joinToString("\n"), Charsets.UTF_8)
    }

    fun mediaPaths(context: Context, key: String): List<String> {
        val f = mediaFile(context, key)
        if (!f.exists()) return emptyList()
        return try {
            f.readLines(Charsets.UTF_8).filter { it.startsWith("/api/") }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun deleteTmp(context: Context, key: String) {
        tmpFile(context, key).delete()
    }

    /** Cards already answered since the last refresh: they are not shown again offline. */
    fun done(context: Context, key: String): Set<String> {
        val f = doneFile(context, key)
        if (!f.exists()) return emptySet()
        return try {
            f.readLines(Charsets.UTF_8).filter { it.isNotBlank() }.toSet()
        } catch (e: Exception) {
            emptySet()
        }
    }

    fun doneCount(context: Context, key: String): Int = done(context, key).size

    fun addDone(context: Context, key: String, cardId: String) {
        try {
            dir(context, key).mkdirs()
            doneFile(context, key).appendText(cardId + "\n", Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    fun clearDone(context: Context, key: String) {
        doneFile(context, key).delete()
    }

    /** Marks that some reviews were made offline (they need a refresh after they reach the server). */
    fun addOfflineMark(context: Context, key: String, cardId: String) {
        try {
            dir(context, key).mkdirs()
            marksFile(context, key).appendText(cardId + "\n", Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    fun hasOfflineMarks(context: Context, key: String): Boolean {
        val f = marksFile(context, key)
        return f.exists() && f.length() > 0L
    }

    fun clearOfflineMarks(context: Context, key: String) {
        marksFile(context, key).delete()
    }

    /** Next [limit] cards of the saved deck in its study order, skipping [exclude] card ids. */
    fun readCards(context: Context, key: String, limit: Int, exclude: Set<String>): List<Card>? {
        val f = cardsFile(context, key)
        if (!f.exists()) return null
        val out = ArrayList<Card>()
        try {
            f.bufferedReader(Charsets.UTF_8).use { r ->
                while (out.size < limit) {
                    val line = r.readLine() ?: break
                    val tab = line.indexOf('\t')
                    if (tab <= 0) continue
                    if (line.substring(0, tab) in exclude) continue
                    val o = try {
                        JSONObject(line.substring(tab + 1))
                    } catch (e: Exception) {
                        continue
                    }
                    val card = NaminoriApi.parseCard(o) ?: continue
                    out.add(card)
                }
            }
        } catch (e: Exception) {
            return if (out.isEmpty()) null else out
        }
        return out
    }

    /** Remove the saved deck and the media files that no other saved deck uses. */
    fun delete(context: Context, key: String) {
        val d = dir(context, key)
        val paths = mediaPaths(context, key)
        d.deleteRecursively()
        val usedElsewhere = HashSet<String>()
        val off = File(context.filesDir, "offline")
        off.listFiles().orEmpty().forEach { sub ->
            if (sub.name != key && sub.isDirectory) usedElsewhere += mediaPaths(context, sub.name)
        }
        paths.forEach { p -> if (p !in usedElsewhere) MediaFiles.fileFor(context, p).delete() }
    }
}

/**
 * Downloads the whole selected deck for offline review:
 *  1. the stable daily queue (due + new of today, the same order the server gives);
 *  2. all started cards of the deck from `queue?started=1` (the server's offline stock),
 *     filtered by the deck id (the endpoint returns all decks), duplicates skipped;
 *  3. every photo and recorded audio clip of those cards (skips files already on disk,
 *     so a repeated or interrupted run only fetches what is missing).
 * Progress: cards written, media files saved / total, bytes on disk.
 */
class OfflineSyncer(
    private val context: Context,
    private val token: String,
    private val deckId: String?,
    private val deckName: String
) {
    suspend fun run(onProgress: (cards: Int, cardsTotal: Int, media: Int, mediaTotal: Int, bytes: Long) -> Unit): OfflineMeta =
        withContext(Dispatchers.IO) {
            val key = OfflineStore.key(deckId)
            val dir = OfflineStore.dir(context, key).apply { mkdirs() }
            val tmp = OfflineStore.tmpFile(context, key)
            tmp.delete()
            val seen = HashSet<String>()
            var cards = 0
            val w = tmp.bufferedWriter(Charsets.UTF_8, 64 * 1024)
            try {
                var cursor: String? = null
                do {
                    currentCoroutineContext().ensureActive()
                    val page = NaminoriApi.fetchStableRaw(token, deckId, cursor)
                    for (it in page.items) if (seen.add(it.cardId)) {
                        w.write(it.cardId); w.write("\t"); w.write(it.raw); w.newLine(); cards++
                    }
                    onProgress(cards, 0, 0, 0, 0L)
                    cursor = page.nextCursor
                } while (cursor != null)
                cursor = null
                do {
                    currentCoroutineContext().ensureActive()
                    val page = NaminoriApi.fetchStartedRaw(token, cursor)
                    for (it in page.items) {
                        if (deckId != null && it.deckId != deckId) continue
                        if (seen.add(it.cardId)) {
                            w.write(it.cardId); w.write("\t"); w.write(it.raw); w.newLine(); cards++
                        }
                    }
                    onProgress(cards, 0, 0, 0, 0L)
                    cursor = page.nextCursor
                } while (cursor != null)
                w.flush()
            } finally {
                w.close()
            }
            if (cards == 0) {
                tmp.delete()
                throw IOException("empty deck")
            }
            val cardsTotal = cards

            // Media paths of the downloaded cards. Plain string search instead of a JSON parse
            // of every card: the watch CPU is slow and there are thousands of lines.
            val paths = LinkedHashSet<String>()
            tmp.bufferedReader(Charsets.UTF_8, 64 * 1024).use { r ->
                while (true) {
                    val line = r.readLine() ?: break
                    val tab = line.indexOf('\t')
                    if (tab <= 0) continue
                    val json = line.substring(tab + 1)
                    for (k in MEDIA_KEYS) {
                        var i = json.indexOf(k)
                        while (i >= 0) {
                            val s = i + k.length
                            val e = json.indexOf('"', s)
                            if (e > s) {
                                // org.json writes slashes as \/ in its own output
                                val v = json.substring(s, e).replace("\\/", "/")
                                if (v.startsWith("/api/")) paths.add(v)
                            }
                            if (e < 0) break
                            i = json.indexOf(k, e + 1)
                        }
                    }
                }
            }
            val missing = ArrayList<Pair<String, File>>()
            var have = 0
            for (p in paths) {
                val f = MediaFiles.fileFor(context, p)
                if (f.exists() && f.length() > 0) have++ else missing.add(p to f)
            }
            val mediaTotal = paths.size
            var mediaDone = have
            var bytes = tmp.length()
            onProgress(cards, cardsTotal, mediaDone, mediaTotal, bytes)
            if (missing.isNotEmpty()) {
                val next = AtomicInteger(0)
                val lock = Any()
                coroutineScope {
                    repeat(DOWNLOAD_WORKERS) {
                        launch {
                            while (true) {
                                val i = next.getAndIncrement()
                                if (i >= missing.size) break
                                currentCoroutineContext().ensureActive()
                                val (p, f) = missing[i]
                                val got = download(p, f)
                                synchronized(lock) {
                                    mediaDone++
                                    if (got > 0) bytes += got
                                    if (mediaDone % 5 == 0 || mediaDone == mediaTotal) {
                                        onProgress(cards, cardsTotal, mediaDone, mediaTotal, bytes)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Finalize: swap the card file in, count what is really on disk, save the manifest.
            val cardsFile = OfflineStore.cardsFile(context, key)
            cardsFile.delete()
            if (!tmp.renameTo(cardsFile)) {
                tmp.copyTo(cardsFile, overwrite = true)
                tmp.delete()
            }
            var totalBytes = cardsFile.length()
            var savedMedia = 0
            for (p in paths) {
                val f = MediaFiles.fileFor(context, p)
                if (f.exists() && f.length() > 0) {
                    savedMedia++
                    totalBytes += f.length()
                }
            }
            val meta = OfflineMeta(
                deckId = key,
                deckName = deckName,
                savedAt = System.currentTimeMillis(),
                cards = cards,
                media = savedMedia,
                bytes = totalBytes
            )
            OfflineStore.writeMediaList(context, key, paths)
            OfflineStore.writeMeta(context, key, meta)
            OfflineStore.clearDone(context, key)
            OfflineStore.clearOfflineMarks(context, key)
            onProgress(cards, cardsTotal, savedMedia, mediaTotal, totalBytes)
            meta
        }

    /** One media file: 200 + matching content type, written through a .part file. 0 on any failure. */
    private fun download(path: String, file: File): Long {
        if (!path.startsWith("/api/")) return 0
        var conn: HttpURLConnection? = null
        var tmp: File? = null
        return try {
            conn = URL(NaminoriApi.BASE + path).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 10000
            conn.readTimeout = 20000
            conn.setRequestProperty("User-Agent", NaminoriApi.UA)
            conn.setRequestProperty("Accept", "*/*")
            if (conn.responseCode != 200) return 0
            val type = conn.contentType.orEmpty().lowercase()
            val ok = if (MediaFiles.isAudioPath(path)) {
                type.startsWith("audio/") || type.contains("mpeg") || type.contains("mp4") || type.contains("octet-stream")
            } else {
                type.startsWith("image/")
            }
            if (!ok) return 0
            file.parentFile?.mkdirs()
            tmp = File(file.parentFile, file.name + ".part")
            conn.inputStream.use { input -> tmp.outputStream().use { out -> input.copyTo(out) } }
            if (tmp.length() <= 0L) {
                tmp.delete()
                return 0
            }
            if (file.exists()) file.delete()
            if (!tmp.renameTo(file)) {
                tmp.delete()
                return 0
            }
            file.length()
        } catch (e: Exception) {
            tmp?.delete()
            0
        } finally {
            conn?.disconnect()
        }
    }

    private companion object {
        // JSON keys as they appear in a raw queue item (escaped quotes inside HTML never match this).
        val MEDIA_KEYS = listOf("\"image\":\"", "\"audioWord\":\"", "\"audioExample\":\"")
        const val DOWNLOAD_WORKERS = 5
    }
}
