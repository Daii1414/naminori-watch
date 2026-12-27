package com.nagi.naminori.watch

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate

class ApiException(val status: Int, val body: String) : IOException("HTTP $status") {
    val isAuth: Boolean get() = status == 401 || status == 403
    val isOutOfRange: Boolean get() = status == 400 && body.contains("out_of_range")
    val isTemporary: Boolean get() = status == 429 || status >= 500
}

/** Account sound settings: autoplay and the mixer (0..1): voice = TTS, media = recorded card audio. */
data class AudioPrefs(val autoplay: Boolean = true, val voice: Float = 1f, val media: Float = 1f)

/** One raw queue item kept for the offline deck: card id, its deck id and the untouched JSON line. */
data class RawItem(val cardId: String, val deckId: String?, val raw: String)

/** One page of a cursor-paged queue listing. */
data class RawPage(val items: List<RawItem>, val nextCursor: String?, val total: Int)

object NaminoriApi {
    const val BASE = "https://naminori.fun"
    const val UA = "NaminoriWatch/0.7"

    private fun request(method: String, path: String, token: String, body: JSONObject? = null): JSONObject {
        val conn = URL(BASE + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 8000
            conn.readTimeout = 25000
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("User-Agent", UA)
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw ApiException(code, text.take(4000))
            if (text.isBlank()) return JSONObject()
            return JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    fun fetchHome(token: String): HomeData {
        val overview = request("GET", "/api/v1/overview", token)
        val today = try {
            request("GET", "/api/v1/stats/today", token)
        } catch (e: ApiException) {
            if (e.isAuth) throw e
            JSONObject()
        }
        return parseHome(overview, today)
    }

    private fun parseHome(o: JSONObject, todayStats: JSONObject): HomeData {
        val streak = o.optJSONObject("streak")
        val today = o.optJSONObject("today")
        val goal = o.optJSONObject("goal")
        val daily = goal?.optJSONObject("daily")
        val progress = goal?.optJSONObject("progress")
        var timeMs = 0L
        var goalMs = 0L
        val badges = o.optJSONArray("topBadges")
        if (badges != null) {
            for (i in 0 until badges.length()) {
                val b = badges.optJSONObject(i) ?: continue
                if (b.optString("key") == "time") {
                    val f = b.optJSONObject("facts")
                    timeMs = f?.optLong("ms", 0L) ?: 0L
                    goalMs = f?.optLong("goalMs", 0L) ?: 0L
                }
            }
        }
        val percent = if (progress != null && progress.has("percent") && !progress.isNull("percent")) {
            progress.optDouble("percent", 0.0).toFloat()
        } else null
        val target = daily?.optInt("target", 0) ?: 0
        val decks = ArrayList<Deck>()
        val decksArr = o.optJSONArray("decks")
        if (decksArr != null) {
            for (i in 0 until decksArr.length()) {
                val d = decksArr.optJSONObject(i) ?: continue
                val id = d.str("id") ?: continue
                val name = d.str("name") ?: continue
                val total = d.optJSONObject("total")
                val due = total?.optInt("dueCount", 0) ?: d.optInt("dueCount", 0)
                decks.add(Deck(id = id, name = name, path = d.str("path") ?: name, depth = d.optInt("depth", 0), dueTotal = due))
            }
        }
        return HomeData(
            name = o.optString("name", ""),
            streakCurrent = streak?.optInt("current", 0) ?: 0,
            streakBest = streak?.optInt("best", 0) ?: 0,
            doneToday = today?.optInt("doneTotal", 0) ?: 0,
            goalTarget = if (target > 0) target else 30,
            remainingVocab = today?.optInt("remainingVocab", 0) ?: 0,
            remainingGrammar = today?.optInt("remainingGrammar", 0) ?: 0,
            remainingTotal = today?.optInt("remainingTotal", 0) ?: 0,
            newToday = today?.optInt("newCards", 0) ?: 0,
            goalTitle = progress?.str("title"),
            goalPercent = percent,
            timeTodayMs = timeMs,
            timeGoalMs = goalMs,
            phrase = todayStats.str("phrase") ?: "",
            decks = decks
        )
    }

    /** Sound settings of the account: autoplay and mixer volumes (defaults when the server has no such fields). */
    fun fetchAudioPrefs(token: String): AudioPrefs {
        val me = request("GET", "/api/v1/me", token)
        val mixer = me.optJSONObject("audioMixer")
        val master = ((mixer?.optDouble("master", 100.0) ?: 100.0) / 100.0).coerceIn(0.0, 1.0)
        val voice = ((mixer?.optDouble("voice", 100.0) ?: 100.0) / 100.0).coerceIn(0.0, 1.0)
        val media = ((mixer?.optDouble("media", 100.0) ?: 100.0) / 100.0).coerceIn(0.0, 1.0)
        return AudioPrefs(
            autoplay = me.optBoolean("audioAutoplay", true),
            voice = (master * voice).toFloat(),
            media = (master * media).toFloat()
        )
    }

    /** Cards reviewed per day for the last [days] days (for the heatmap); days without study are absent. */
    fun fetchDayCards(token: String, days: Int = 365): Map<LocalDate, Int> {
        val o = request("GET", "/api/v1/stats?days=$days", token)
        val arr = o.optJSONArray("daily") ?: return emptyMap()
        val out = HashMap<LocalDate, Int>()
        for (i in 0 until arr.length()) {
            val d = arr.optJSONObject(i) ?: continue
            val cards = d.optInt("cards", 0)
            if (cards <= 0) continue
            val date = d.optString("date", "").take(10)
            try {
                out[LocalDate.parse(date)] = cards
            } catch (_: Exception) {
            }
        }
        return out
    }

    /** Cards waiting for review right now: all decks, or one personal deck with its subdecks. */
    fun fetchDue(token: String, deckId: String? = null): Int {
        val q = if (deckId != null) "?deckId=$deckId" else ""
        return request("GET", "/api/v1/due$q", token).optInt("total", 0)
    }

    fun fetchVocabQueue(token: String, limit: Int = 50, deckId: String? = null): QueueResult {
        val deck = if (deckId != null) "&deckId=$deckId" else ""
        return parseQueue(request("GET", "/api/v1/queue?type=vocab&limit=$limit&intervals=1&deckInfo=1&fresh=1$deck", token))
    }

    fun fetchGrammarQueue(token: String, limit: Int = 25): QueueResult =
        parseQueue(request("GET", "/api/v1/queue?type=grammar&limit=$limit&intervals=1&ghosts=1&examples=1&fresh=1", token))

    /** Today's queue of a deck in full, page by page (order=stable: due first, then new, no shuffle). */
    fun fetchStableRaw(token: String, deckId: String?, cursor: String?, limit: Int = 500): RawPage {
        val deck = if (deckId != null) "&deckId=$deckId" else ""
        val cur = if (cursor != null) "&cursor=" + URLEncoder.encode(cursor, "UTF-8") else ""
        val o = request("GET", "/api/v1/queue?type=vocab&order=stable&limit=$limit&deckInfo=1&intervals=1&fresh=1$deck$cur", token)
        return rawPage(o)
    }

    /** All started cards of all decks (the server's offline stock), page by page; filter by deckId yourself. */
    fun fetchStartedRaw(token: String, cursor: String?, limit: Int = 500): RawPage {
        val cur = if (cursor != null) "&cursor=" + URLEncoder.encode(cursor, "UTF-8") else ""
        val o = request("GET", "/api/v1/queue?type=vocab&started=1&limit=$limit&deckInfo=1&intervals=1$cur", token)
        return rawPage(o)
    }

    private fun rawPage(o: JSONObject): RawPage {
        val arr = o.optJSONArray("items")
        val items = ArrayList<RawItem>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val it = arr.optJSONObject(i) ?: continue
                if (it.optBoolean("ghost", false)) continue
                val cid = it.str("cardId") ?: continue
                items.add(RawItem(cid, it.str("deckId"), it.toString()))
            }
        }
        return RawPage(items, o.str("nextCursor"), o.optInt("total", 0))
    }

    private fun parseQueue(o: JSONObject): QueueResult {
        val arr = o.optJSONArray("items")
        val items = ArrayList<Card>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                parseCard(item)?.let { items.add(it) }
            }
        }
        return QueueResult(items = items, intervalsUntil = o.str("intervalsUntil"))
    }

    fun parseCard(o: JSONObject): Card? {
        val ghost = o.optBoolean("ghost", false)
        val cardId = o.str("cardId")
        val ghostId = o.str("ghostId")
        if (cardId == null && ghostId == null) return null
        val kind = when {
            ghost -> "grammar"
            o.str("kind") != null -> o.str("kind")!!
            o.has("question") -> "grammar"
            else -> "vocab"
        }
        val intervals = o.optJSONObject("intervals")?.let {
            Intervals(again = it.str("again"), hard = it.str("hard"), good = it.str("good"), easy = it.str("easy"))
        }
        val key = cardId ?: ghostId!!
        val isNew = o.optBoolean("fresh", false) || o.str("state") == "new"
        return when (kind) {
            "grammar" -> {
                val point = o.optJSONObject("point")
                val title = listOfNotNull(point?.str("title"), point?.str("meaningRu")).joinToString(" · ")
                Card(
                    key = key,
                    cardId = cardId,
                    ghostId = if (ghost) ghostId else null,
                    kind = "grammar",
                    front = plainMarkup(o.str("question")).orEmpty(),
                    reading = plainMarkup(o.str("questionKana")),
                    meaning = plainMarkup(o.str("answer")).orEmpty(),
                    example = plainMarkup(o.str("sentenceJp")),
                    exampleRu = plainMarkup(o.str("sentenceRu")),
                    deckName = title.ifBlank { null },
                    isNew = isNew,
                    intervals = intervals,
                    exampleId = o.str("exampleId")
                )
            }

            "anki" -> {
                val rich = o.optJSONObject("rich")
                val view = o.optJSONObject("view")
                val front = htmlToText(o.str("front")).ifBlank {
                    htmlToText(rich?.str("word")).ifBlank { o.str("baseJp").orEmpty() }
                }
                val back = htmlToText(o.str("back"))
                val richMeaning = htmlToText(rich?.str("meaningHtml"))
                val richNote = htmlToText(rich?.str("noteHtml"))
                val richExample = htmlToText(rich?.str("exampleHtml"))
                val richExampleRu = htmlToText(rich?.str("exampleTranslationHtml"))
                val reading = (o.str("reading") ?: view?.str("reading") ?: rich?.str("reading"))
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() && it != front.trim() }
                val meaning: String
                var note: String? = null
                var example: String? = null
                var exampleRu: String? = null
                if (richMeaning.isNotBlank()) {
                    // The rich block is the clean card structure: meaning, note (pinyin/IPA), example, translation.
                    // Broken deck templates leave a bare "error" line: drop such placeholder lines.
                    val kept = richMeaning.lines().filter { it.trim().lowercase() != "error" }
                    var m = kept.joinToString("\n").trim().ifBlank { richMeaning }
                    // The example often sits inside the dictionary block as well: move it to the
                    // context line above the dictionary and drop that line from the block.
                    var ex: String? = null
                    if (richExample.isNotBlank() && richExample != richNote) {
                        if (HAS_JP.containsMatchIn(richExample)) {
                            ex = richExample
                            if (m.contains(ex)) {
                                val cut = m.replace(ex, "").lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
                                if (cut.isNotBlank()) m = cut
                            }
                        } else if (richExample.trim().lowercase() != "error" && !m.contains(richExample)) {
                            ex = richExample
                        }
                    }
                    meaning = m
                    note = richNote.takeIf { it.isNotBlank() && !meaning.contains(it) && it != ex }
                    example = ex?.takeIf { it != note }
                    // The translation of a placeholder example ("error" → "ошибка") is garbage too: hide it.
                    val exOk = richExample.isBlank() || ex != null
                    exampleRu = richExampleRu.takeIf {
                        exOk && it.isNotBlank() && !meaning.contains(it) && it != note && it != example
                    }
                } else {
                    meaning = back.ifBlank {
                        listOf(richExample, richExampleRu).filter { it.isNotBlank() }.joinToString("\n")
                    }
                    example = richExample.takeIf { it.isNotBlank() && !meaning.contains(it) }
                    exampleRu = richExampleRu.takeIf { it.isNotBlank() && !meaning.contains(it) && it != example }
                }
                Card(
                    key = key,
                    cardId = cardId,
                    kind = "anki",
                    front = front.ifBlank { "(пустая карточка)" },
                    reading = reading,
                    meaning = meaning,
                    note = note,
                    example = example,
                    exampleRu = exampleRu,
                    audioWord = (rich?.str("audioWord") ?: o.optJSONObject("textContext")?.str("wordAudio"))
                        ?.trim()?.takeIf { it.startsWith("/api/") },
                    audioExample = (rich?.str("audioExample") ?: o.optJSONObject("textContext")?.str("audio"))
                        ?.trim()?.takeIf { it.startsWith("/api/") },
                    image = rich?.str("image")?.trim()?.takeIf { it.startsWith("/api/") },
                    deckName = o.str("deckName"),
                    level = o.str("level"),
                    isNew = isNew,
                    intervals = intervals
                )
            }

            else -> {
                val ctx = o.optJSONObject("context")
                val contextSentence = plainMarkup(ctx?.str("jp"))
                val contextRu = plainMarkup(ctx?.str("ru"))
                val jp = (o.str("jp") ?: o.str("baseJp") ?: o.str("front")).orEmpty()
                val reading = o.str("kana") ?: o.str("reading")
                val meaning = (o.str("ru") ?: o.str("baseRu") ?: htmlToText(o.str("back"))).orEmpty()
                Card(
                    key = key,
                    cardId = cardId,
                    kind = "vocab",
                    front = jp.ifBlank { "(пустая карточка)" },
                    reading = reading,
                    meaning = meaning,
                    example = o.str("exampleJp")?.let { plainMarkup(it) } ?: contextSentence,
                    exampleRu = o.str("exampleRu")?.let { plainMarkup(it) } ?: contextRu,
                    deckName = o.str("deckName"),
                    level = o.str("level"),
                    isNew = isNew,
                    intervals = intervals
                )
            }
        }
    }

    fun postReview(token: String, p: PendingReview): JSONObject {
        val body = JSONObject()
        if (p.ghostId != null) {
            body.put("cardId", JSONObject.NULL)
            body.put("ghostId", p.ghostId)
        } else {
            body.put("cardId", p.cardId)
        }
        if (p.exampleId != null) body.put("exampleId", p.exampleId)
        body.put("rating", p.rating)
        body.put("elapsedMs", p.elapsedMs.coerceIn(0L, 1_800_000L))
        body.put("reviewedAt", p.reviewedAt)
        body.put("surface", "api")
        return request("POST", "/api/v1/review", token, body)
    }
}

private val HAS_JP = Regex("[\\u3040-\\u30ff\\u4e00-\\u9fff]")
private val RT_RE = Regex("(?is)<rt[^>]*>.*?</rt>")
private val BREAK_RE = Regex("(?is)</?(?:br|p|div|li|tr|h[1-6])\\s*/?>")
private val TAG_RE = Regex("(?s)<[^>]+>")
private val RUBY_RE = Regex("\\{([^{}|]+)\\|[^{}]+\\}")

fun htmlToText(input: String?): String {
    if (input.isNullOrBlank()) return ""
    var t = input.replace(RT_RE, "")
    t = t.replace(BREAK_RE, "\n")
    t = t.replace(TAG_RE, "")
    t = t.replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&#x27;", "'")
        .replace("&amp;", "&")
    return t.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n").trim()
}

/** Converts Naminori markup ({漢|かん}, <g>…) and HTML into plain text. */
fun plainMarkup(input: String?): String? {
    if (input.isNullOrBlank()) return null
    var t = input.replace(RUBY_RE, "$1")
    t = t.replace("<g>", "").replace("</g>", "")
    val text = htmlToText(t)
    return text.ifBlank { null }
}
