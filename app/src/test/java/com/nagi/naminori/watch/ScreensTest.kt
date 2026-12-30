package com.nagi.naminori.watch

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.renderer.TileRenderer
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.time.LocalDate

/**
 * Renders every screen at 450 × 450 px / 340 dpi (Galaxy Watch 5 Pro) with sample data.
 * No token and no network. Pictures go to app/build/screens.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w212dp-h212dp-round-watch-340dpi")
abstract class ScreenShots {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    protected val app: Application get() = rule.activity.application
    protected val vm by lazy { AppViewModel(app) }

    protected val deckId = "jp"
    protected val decks = listOf(
        Deck("cn", "中国語", "", 0, 209),
        Deck("cn1", "中国語1k Simplified", "", 1, 189),
        Deck("cn2", "Spoonfed Chinese", "", 1, 20),
        Deck("j", "日本語", "", 0, 2065),
        Deck(deckId, "[俺なら出来るよ] 人間合格", "", 1, 1192),
        Deck("k", "介護特定技能（技能）", "", 1, 873),
        Deck("q", "介護 Вопрос-Ответ", "", 1, 0)
    )
    protected val home = HomeData(
        streakCurrent = 2, streakBest = 41, doneToday = 21, goalTarget = 30, remainingTotal = 2274,
        goalTitle = "JLPT N1", goalPercent = 37f, timeTodayMs = 57 * 60000L, timeGoalMs = 170 * 60000L,
        phrase = "継続は力なり", decks = decks
    )
    protected val base = UiState(
        screen = Screen.HOME, home = home, deckId = deckId, deckName = decks[4].name,
        deckDue = decks.associate { it.id to it.dueTotal }, dueTotal = 2274,
        heat = (0L..29L).associate { LocalDate.now().minusDays(it) to ((it * 137) % 1100).toInt() },
        offline = OfflineUi(deckId = deckId, meta = null)
    )
    protected val short = Card("1", kind = "anki", front = "懲りる", reading = "こりる", meaning = "научиться на горьком опыте")
    protected val medium = Card(
        "2", kind = "anki", front = "文献", reading = "ぶんけん", meaning = "научная работа, публикация, источник",
        example = "この文献は日本語で書かれている。", exampleRu = "Этот источник написан на японском."
    )
    protected val long = Card(
        "3", kind = "anki", front = "奨励", reading = "しょうれい", meaning = "поощрение, стимулирование",
        example = "江戸時代に、各藩の奨励策によって、全国各地に地場産業が興った。参加型の意思決定様式を奨励することが緊急課題である。",
        exampleRu = "В период Эдо в разных частях страны возникли местные промышленные предприятия благодаря стимулам.",
        note = "奨励金 — субсидия", image = "/api/media/sample.png", audioExample = "/api/media/sample.m4a"
    )
    protected val grammar = Card(
        "4", kind = "grammar", front = "〜ざるを得ない", reading = "ざるをえない", meaning = "не остаётся ничего, кроме как…",
        example = "行かざるを得ない。", exampleRu = "Придётся идти."
    )
    protected val sentence = Card("5", kind = "anki", front = "The infrastructure of the city was completely rebuilt after the war", meaning = "инфраструктура")

    @Suppress("UNCHECKED_CAST")
    protected fun put(s: UiState) {
        val f = AppViewModel::class.java.getDeclaredField("_state").apply { isAccessible = true }
        (f.get(vm) as MutableStateFlow<UiState>).value = s
    }

    protected fun show(s: UiState) {
        put(s)
        rule.setContent { RoundFace { NaminoriApp(s, vm) } }
        rule.waitForIdle()
    }

    protected fun shot(name: String) {
        rule.waitForIdle()
        val dir = File("build/screens").apply { mkdirs() }
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    protected fun review(card: Card, revealed: Boolean, prefs: ReviewPrefs = ReviewPrefs(gestures = false)) =
        base.copy(screen = Screen.REVIEW, queue = List(50) { card.copy(key = "${card.key}-$it") }, index = 12, revealed = revealed, review = prefs)
}

class HomeScreensTest : ScreenShots() {
    @Test fun home() { show(base); shot("home") }
    @Test fun homeSmall() { show(base.copy(deckId = null, deckName = null, dueTotal = 42, pending = 3)); shot("home-small") }
    @Test fun homeEmpty() { show(base.copy(deckId = null, deckName = null, dueTotal = 0)); shot("home-empty") }
    @Test fun stats() {
        show(base)
        rule.onRoot().performTouchInput { swipeLeft() }
        shot("stats")
        rule.onRoot().performTouchInput { swipeUp(startY = 400f, endY = 60f) }
        shot("stats-2")
        repeat(3) { rule.onRoot().performTouchInput { swipeUp(startY = 400f, endY = 60f) } }
        shot("stats-3")
    }
    @Test fun decks() {
        show(base.copy(screen = Screen.DECKS))
        rule.mainClock.advanceTimeBy(3000)
        rule.waitForIdle()
        val row = rule.onNodeWithText("人間合格", substring = true).getUnclippedBoundsInRoot()
        assertEquals(CenterDp, (row.top + row.bottom).value / 2f, 3f)
        shot("decks")
    }
    @Test fun offlineNone() { show(base); rule.onNodeWithContentDescription("Офлайн-колода").performClick(); shot("offline-none") }
    @Test fun offlineSaved() {
        val meta = OfflineMeta(deckId, decks[4].name, System.currentTimeMillis(), 8315, 2606, 51_000_000L)
        show(base.copy(offline = OfflineUi(deckId = deckId, meta = meta)))
        rule.onNodeWithContentDescription("Офлайн-колода").performClick()
        shot("offline")
    }
    @Test fun offlineSyncing() {
        show(base.copy(offline = OfflineUi(deckId = deckId, syncing = true, cards = 8315, cardsTotal = 8315, media = 1204, mediaTotal = 2606, bytes = 23_000_000)))
        rule.onNodeWithContentDescription("Офлайн-колода").performClick()
        shot("offline-syncing")
    }
}

class CardScreensTest : ScreenShots() {
    @Test fun frontShort() { show(review(short, false)); shot("front") }
    @Test fun frontSentence() { show(review(sentence, false)); shot("front-sentence") }
    @Test fun frontGrammar() { show(review(grammar, false)); shot("front-grammar") }
    @Test fun backShort() { show(review(short, true)); shot("answer-short") }
    @Test fun backMedium() { show(review(medium.copy(audioExample = "/api/media/a.m4a"), true)); shot("answer"); rule.onRoot().performTouchInput { swipeUp(startY = 340f, endY = 90f) }; shot("answer-example") }
    @Test fun backBold150() { show(review(medium, true, ReviewPrefs(gestures = false, bold = true, textScale = 1.5f))); shot("answer-bold150") }
    @Test fun backGrammar() { show(review(grammar, true)); shot("answer-grammar") }
    @Test fun backLong() {
        val bmp = Bitmap.createBitmap(450, 450, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 450f, 450f, 0xFFD9C08A.toInt(), 0xFF3F6E8C.toInt(), Shader.TileMode.CLAMP) })
        MediaFiles.imageFile(app, long.image!!).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        show(review(long, true))
        repeat(20) { Thread.sleep(30); ShadowLooper.idleMainLooper() }
        shot("answer-long")
        rule.onRoot().performTouchInput { swipeUp(startY = 340f, endY = 90f) }
        shot("answer-long-example")
    }
    @Test fun backScroll() {
        show(review(long.copy(image = null, example = long.example + long.example, exampleRu = long.exampleRu + " " + long.exampleRu), true))
        rule.onRoot().performTouchInput { swipeUp(startY = 340f, endY = 90f) }
        shot("answer-scroll")
        rule.onRoot().performTouchInput { swipeUp(startY = 340f, endY = 120f) }
        shot("answer-scroll-2")
    }
}

class OtherScreensTest : ScreenShots() {
    @Test fun settings() {
        show(review(short, false))
        rule.onNodeWithContentDescription("Настройки карточки").performClick()
        shot("settings")
        rule.onRoot().performTouchInput { swipeUp(startY = 400f, endY = 100f) }
        shot("settings-2")
    }
    @Test fun doneMore() { show(base.copy(screen = Screen.DONE, answered = 50)); shot("done") }
    @Test fun doneAll() { show(base.copy(screen = Screen.DONE, answered = 21, deckDue = emptyMap())); shot("done-all") }
    @Test fun token() { show(base.copy(screen = Screen.SETUP)); shot("token") }
    @Test fun tokenChange() { show(base.copy(screen = Screen.SETUP, canCancelToken = true, tokenError = "Токен не подошёл")); shot("token-change") }
}

class TileTest : ScreenShots() {
    private fun tile(name: String) {
        val service = Robolectric.buildService(NaminoriTileService::class.java).get()
        val build = NaminoriTileService::class.java.getDeclaredMethod("buildTile", android.content.Context::class.java)
        build.isAccessible = true
        val tile = build.invoke(service, app) as TileBuilders.Tile
        val layout: LayoutElementBuilders.Layout = tile.tileTimeline!!.timelineEntries[0].layout!!
        val parent = FrameLayout(rule.activity)
        rule.activity.runOnUiThread { rule.activity.setContentView(parent) }
        val done = TileRenderer(rule.activity, { it.run() }, { }).inflateAsync(
            layout, ResourceBuilders.Resources.Builder().setVersion("1").build(), parent
        )
        repeat(50) { if (!done.isDone) { Thread.sleep(20); ShadowLooper.idleMainLooper() } }
        val exact = View.MeasureSpec.makeMeasureSpec(450, View.MeasureSpec.EXACTLY)
        parent.measure(exact, exact)
        parent.layout(0, 0, 450, 450)
        val bmp = Bitmap.createBitmap(450, 450, Bitmap.Config.ARGB_8888)
        parent.draw(Canvas(bmp))
        val dir = File("build/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun tileNoToken() { tile("tile-setup") }
    @Test fun tileDue() {
        Store.prefs(app).edit().putString(Store.KEY_TOKEN, "sample").commit()
        Store.setTile(app, 1192, "[俺なら出来るよ] 人間合格")
        tile("tile")
    }
}
