package com.nagi.naminori.watch

data class Deck(
    val id: String,
    val name: String,
    val path: String,
    val depth: Int,
    val dueTotal: Int
)

data class HomeData(
    val name: String = "",
    val streakCurrent: Int = 0,
    val streakBest: Int = 0,
    val doneToday: Int = 0,
    val goalTarget: Int = 30,
    val remainingVocab: Int = 0,
    val remainingGrammar: Int = 0,
    val remainingTotal: Int = 0,
    val newToday: Int = 0,
    val goalTitle: String? = null,
    val goalPercent: Float? = null,
    val timeTodayMs: Long = 0L,
    val timeGoalMs: Long = 0L,
    val phrase: String = "",
    val decks: List<Deck> = emptyList()
)

data class Intervals(
    val again: String? = null,
    val hard: String? = null,
    val good: String? = null,
    val easy: String? = null
)

data class Card(
    val key: String,
    val cardId: String? = null,
    val ghostId: String? = null,
    val kind: String, // vocab | anki | grammar
    val front: String,
    val reading: String? = null,
    val meaning: String = "",
    val note: String? = null,
    val example: String? = null,
    val exampleRu: String? = null,
    val deckName: String? = null,
    val level: String? = null,
    val isNew: Boolean = false,
    val intervals: Intervals? = null,
    val exampleId: String? = null,
    val audioWord: String? = null, // recorded clip path, e.g. /api/media/<id>.m4a
    val audioExample: String? = null,
    val image: String? = null // card photo path, e.g. /api/media/<id>.webp (shown on the answer side)
)

/** Review screen appearance: font size and the answer side blocks. */
data class ReviewPrefs(
    val textScale: Float = 1f, // 0.8 .. 1.5, step 0.05
    val bold: Boolean = false, // all card text in bold
    val furiganaTop: Boolean = true, // reading above the word (like real furigana), else below it
    val showReading: Boolean = true,
    val showMeaning: Boolean = true,
    val showNote: Boolean = true,
    val showExample: Boolean = true,
    val showExampleRu: Boolean = true,
    val gestures: Boolean = true, // one-hand wrist gestures: shake and flick
    val photoBack: Boolean = true // card photo as a dark full-screen background of the answer side
)

data class QueueResult(
    val items: List<Card>,
    val intervalsUntil: String? = null
)

data class PendingReview(
    val cardId: String? = null,
    val ghostId: String? = null,
    val exampleId: String? = null,
    val rating: Int,
    val reviewedAt: String,
    val elapsedMs: Long
) {
    val id: String get() = "${cardId ?: ghostId ?: ""}|$reviewedAt"
}
