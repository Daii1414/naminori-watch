package com.nagi.naminori.watch

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/** Sound for one side of a card. */
data class AudioClip(
    val key: String,
    val url: String,
    val speech: Boolean // true: TTS (voice channel of the mixer), false: recorded card audio (media channel)
)

/**
 * Sound of a card from the Naminori API:
 *  - Anki cards can carry recorded clips (`rich.audioWord`, `rich.audioExample`) served as
 *    `/api/media/<file>.m4a` (no token needed);
 *  - any Japanese text can be voiced by `GET /api/v1/audio?q=...` (MP3, up to 200 characters);
 *    for a word a `jp` + `kana` pair is sent, so a real recording is used when one exists.
 * Chinese and English text has no TTS: only the recorded clips play for those cards.
 */
object CardAudio {
    private const val MAX_TTS = 200
    private val SUFFIX_RE = Regex("\\[\\d+]\\s*$")
    private val KANA_RE = Regex("[\\u3040-\\u309F\\u30A0-\\u30FF\\u31F0-\\u31FF\\uFF66-\\uFF9D]")
    private val HAN_RE = Regex("[\\u4E00-\\u9FFF\\u3400-\\u4DBF]")

    fun hasKana(s: String?): Boolean = s != null && KANA_RE.containsMatchIn(s)

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun recording(path: String?): AudioClip? {
        val p = path?.trim().orEmpty()
        if (!p.startsWith("/api/")) return null
        return AudioClip(key = "r:$p", url = NaminoriApi.BASE + p, speech = false)
    }

    private fun tts(q: String, jp: String? = null, kana: String? = null): AudioClip? {
        val text = q.trim()
        if (text.isEmpty() || text.length > MAX_TTS || !hasKana(text)) return null
        val sb = StringBuilder(NaminoriApi.BASE).append("/api/v1/audio?q=").append(enc(text))
        if (!jp.isNullOrBlank() && !kana.isNullOrBlank() && HAN_RE.containsMatchIn(jp)) {
            sb.append("&jp=").append(enc(jp.trim())).append("&kana=").append(enc(kana.trim()))
        }
        val url = sb.toString()
        return AudioClip(key = "t:$url", url = url, speech = true)
    }

    private fun stripSuffix(s: String): String = s.replace(SUFFIX_RE, "").trim()

    /** Question side: the word or the question sentence. */
    fun wordClip(card: Card): AudioClip? {
        recording(card.audioWord)?.let { return it }
        return when (card.kind) {
            "vocab" -> {
                val word = stripSuffix(card.front)
                val kana = card.reading?.trim()?.takeIf { hasKana(it) }
                tts(q = kana ?: word, jp = word, kana = kana)
            }
            "grammar" -> tts(stripSuffix(card.front))
            else -> { // anki
                val front = stripSuffix(card.front)
                if (hasKana(front)) tts(front)
                else card.reading?.trim()?.takeIf { hasKana(it) }?.let { tts(it) }
            }
        }
    }

    /** Answer side: the example sentence (or the question audio again if there is none). */
    fun backClip(card: Card): AudioClip? {
        recording(card.audioExample)?.let { return it }
        card.example?.trim()?.takeIf { it.isNotEmpty() }?.let { ex ->
            tts(ex)?.let { return it }
        }
        if (card.kind == "grammar") {
            card.meaning.trim().takeIf { it.isNotEmpty() }?.let { ans ->
                tts(ans)?.let { return it }
            }
        }
        return wordClip(card)
    }
}

/** Downloads clips into the app cache and plays them with MediaPlayer. Callbacks come on the main thread. */
class AudioPlayer(context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dir = MediaFiles.audioDir(context)
    private var player: MediaPlayer? = null
    private var generation = 0
    private var playingKey: String? = null

    /** Called with the key of the clip that is playing, or null when nothing plays. */
    var onState: ((String?) -> Unit)? = null

    fun play(clip: AudioClip, token: String, volume: Float) {
        val my = ++generation
        scope.launch {
            val file = fetch(clip, token)
            main.post {
                if (my != generation) return@post
                releasePlayer()
                if (file == null) {
                    notify(null)
                    return@post
                }
                try {
                    val mp = MediaPlayer()
                    mp.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    mp.setDataSource(file.absolutePath)
                    mp.setVolume(volume, volume)
                    mp.setOnCompletionListener { if (my == generation) finish() }
                    mp.setOnErrorListener { _, _, _ ->
                        if (my == generation) finish()
                        true
                    }
                    mp.prepare()
                    mp.start()
                    player = mp
                    notify(clip.key)
                } catch (e: Exception) {
                    releasePlayer()
                    notify(null)
                }
            }
        }
    }

    /** Stop the current clip, if any. */
    fun stop() {
        generation++
        main.post { finish() }
    }

    fun release() {
        generation++
        main.post { finish() }
        scope.cancel()
    }

    private fun finish() {
        releasePlayer()
        notify(null)
    }

    private fun notify(key: String?) {
        if (playingKey == key) return
        playingKey = key
        onState?.invoke(key)
    }

    private fun releasePlayer() {
        val mp = player
        player = null
        if (mp != null) {
            try {
                mp.stop()
            } catch (_: Exception) {
            }
            try {
                mp.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun fetch(clip: AudioClip, token: String): File? {
        val file = File(dir, MediaFiles.audioName(clip.key, clip.url))
        if (file.exists() && file.length() > 0) return file
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(clip.url).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 10000
            conn.readTimeout = 20000
            conn.setRequestProperty("User-Agent", NaminoriApi.UA)
            conn.setRequestProperty("Accept", "*/*")
            if (token.isNotBlank()) conn.setRequestProperty("Authorization", "Bearer $token")
            if (conn.responseCode != 200) return null
            val type = conn.contentType.orEmpty().lowercase()
            val audio = type.startsWith("audio/") || type.contains("mpeg") || type.contains("mp4") || type.contains("octet-stream")
            if (!audio) return null
            val tmp = File(dir, file.name + ".part")
            conn.inputStream.use { input -> tmp.outputStream().use { out -> input.copyTo(out) } }
            if (tmp.length() <= 0L) {
                tmp.delete()
                return null
            }
            if (!tmp.renameTo(file)) {
                tmp.delete()
                return null
            }
            file
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
