package com.nagi.naminori.watch

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

object Store {
    const val KEY_TOKEN = "token"
    private const val KEY_PENDING = "pending_reviews"
    private const val KEY_DECK_ID = "deck_id"
    private const val KEY_DECK_NAME = "deck_name"
    private const val KEY_TILE_HAS = "tile_has"
    private const val KEY_TILE_DUE = "tile_due"
    private const val KEY_TILE_LABEL = "tile_label"
    private const val KEY_RV_SCALE = "rv_scale"
    private const val KEY_RV_BOLD = "rv_bold"
    private const val KEY_RV_FURI_TOP = "rv_furi_top"
    private const val KEY_RV_READING = "rv_reading"
    private const val KEY_RV_MEANING = "rv_meaning"
    private const val KEY_RV_NOTE = "rv_note"
    private const val KEY_RV_EXAMPLE = "rv_example"
    private const val KEY_RV_EXAMPLE_RU = "rv_example_ru"
    private const val KEY_RV_GESTURES = "rv_gestures"
    private const val KEY_RV_PHOTO = "rv_photo"
    private const val PREFS = "naminori_watch"

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun getToken(context: Context): String =
        prefs(context).getString(KEY_TOKEN, "")?.trim().orEmpty()

    fun setToken(context: Context, token: String) {
        prefs(context).edit().putString(KEY_TOKEN, token.trim()).apply()
    }

    fun clearToken(context: Context) {
        prefs(context).edit().remove(KEY_TOKEN).apply()
    }

    /** Selected deck for review; null means all decks. */
    fun getDeckId(context: Context): String? =
        prefs(context).getString(KEY_DECK_ID, null)?.ifBlank { null }

    fun getDeckName(context: Context): String? =
        prefs(context).getString(KEY_DECK_NAME, null)?.ifBlank { null }

    fun setDeck(context: Context, id: String?, name: String?) {
        prefs(context).edit().apply {
            if (id == null) remove(KEY_DECK_ID) else putString(KEY_DECK_ID, id)
            if (name == null) remove(KEY_DECK_NAME) else putString(KEY_DECK_NAME, name)
        }.apply()
    }

    // ------------------------------------------------------------ Review appearance

    fun getReviewPrefs(context: Context): ReviewPrefs {
        val p = prefs(context)
        return ReviewPrefs(
            textScale = p.getFloat(KEY_RV_SCALE, 1f).coerceIn(0.8f, 1.5f),
            bold = p.getBoolean(KEY_RV_BOLD, false),
            furiganaTop = p.getBoolean(KEY_RV_FURI_TOP, true),
            showReading = p.getBoolean(KEY_RV_READING, true),
            showMeaning = p.getBoolean(KEY_RV_MEANING, true),
            showNote = p.getBoolean(KEY_RV_NOTE, true),
            showExample = p.getBoolean(KEY_RV_EXAMPLE, true),
            showExampleRu = p.getBoolean(KEY_RV_EXAMPLE_RU, true),
            gestures = p.getBoolean(KEY_RV_GESTURES, true),
            photoBack = p.getBoolean(KEY_RV_PHOTO, true)
        )
    }

    fun setReviewPrefs(context: Context, p: ReviewPrefs) {
        prefs(context).edit()
            .putFloat(KEY_RV_SCALE, p.textScale)
            .putBoolean(KEY_RV_BOLD, p.bold)
            .putBoolean(KEY_RV_FURI_TOP, p.furiganaTop)
            .putBoolean(KEY_RV_READING, p.showReading)
            .putBoolean(KEY_RV_MEANING, p.showMeaning)
            .putBoolean(KEY_RV_NOTE, p.showNote)
            .putBoolean(KEY_RV_EXAMPLE, p.showExample)
            .putBoolean(KEY_RV_EXAMPLE_RU, p.showExampleRu)
            .putBoolean(KEY_RV_GESTURES, p.gestures)
            .putBoolean(KEY_RV_PHOTO, p.photoBack)
            .apply()
    }

    // ------------------------------------------------------------ Watch tile snapshot

    /** Numbers shown on the watch tile: due cards of the selected deck (or all decks) and the deck name. */
    data class TileSnapshot(val due: Int?, val label: String)

    fun getTile(context: Context): TileSnapshot? {
        val p = prefs(context)
        if (!p.getBoolean(KEY_TILE_HAS, false)) return null
        val due = if (p.contains(KEY_TILE_DUE)) p.getInt(KEY_TILE_DUE, 0) else null
        return TileSnapshot(due, p.getString(KEY_TILE_LABEL, "").orEmpty())
    }

    /** Saves the tile snapshot; true when something changed, so the tile needs a redraw. */
    @Synchronized
    fun setTile(context: Context, due: Int?, label: String): Boolean {
        val old = getTile(context)
        val changed = old == null || old.due != due || old.label != label
        prefs(context).edit().apply {
            putBoolean(KEY_TILE_HAS, true)
            if (due == null) remove(KEY_TILE_DUE) else putInt(KEY_TILE_DUE, due)
            putString(KEY_TILE_LABEL, label)
        }.apply()
        return changed
    }

    @Synchronized
    fun getPending(context: Context): List<PendingReview> {
        val raw = prefs(context).getString(KEY_PENDING, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                PendingReview(
                    cardId = o.str("cardId"),
                    ghostId = o.str("ghostId"),
                    exampleId = o.str("exampleId"),
                    rating = o.optInt("rating", 3),
                    reviewedAt = o.optString("reviewedAt", ""),
                    elapsedMs = o.optLong("elapsedMs", 0L)
                )
            }.filter { it.reviewedAt.isNotBlank() && (it.cardId != null || it.ghostId != null) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun addPending(context: Context, review: PendingReview) {
        val list = getPending(context).filter { it.id != review.id } + review
        savePending(context, list)
    }

    @Synchronized
    fun removePending(context: Context, review: PendingReview) {
        savePending(context, getPending(context).filter { it.id != review.id })
    }

    private fun savePending(context: Context, list: List<PendingReview>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject()
                    .put("cardId", p.cardId ?: JSONObject.NULL)
                    .put("ghostId", p.ghostId ?: JSONObject.NULL)
                    .put("exampleId", p.exampleId ?: JSONObject.NULL)
                    .put("rating", p.rating)
                    .put("reviewedAt", p.reviewedAt)
                    .put("elapsedMs", p.elapsedMs)
            )
        }
        prefs(context).edit().putString(KEY_PENDING, arr.toString()).apply()
    }

    fun pendingKeys(context: Context): Set<String> =
        getPending(context).mapNotNull { it.cardId ?: it.ghostId }.toSet()

    fun pendingCount(context: Context): Int = getPending(context).size
}

internal fun JSONObject.str(name: String): String? {
    if (!has(name) || isNull(name)) return null
    val v = optString(name, "")
    return v.ifBlank { null }
}

/** ADB provisioning (explicit broadcast):
 *  adb shell am broadcast -n com.nagi.naminori.watch/.TokenReceiver -a com.nagi.naminori.watch.SET_TOKEN --es token "nmn_..." */
class TokenReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val token = intent.getStringExtra(Store.KEY_TOKEN)?.trim()
        if (token.isNullOrBlank()) return
        Store.setToken(context, token)
    }
}
