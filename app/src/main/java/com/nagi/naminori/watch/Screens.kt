package com.nagi.naminori.watch

import android.view.inputmethod.EditorInfo
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.wear.input.RemoteInputIntentHelper
import androidx.wear.input.wearableExtender
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

private const val TOKEN_KEY = "token"

// ---------------------------------------------------------------- Home

@Composable
fun HomeScreen(state: UiState, vm: AppViewModel) {
    val pager = rememberPagerState(pageCount = { 2 })
    var showOffline by remember { mutableStateOf(false) }
    val home = state.home
    val done = home?.doneToday ?: 0
    val target = home?.goalTarget ?: 30
    val goal = if (target > 0) (done.toFloat() / target).coerceIn(0f, 1f) else 0f
    Box(Modifier.fillMaxSize().background(Bg)) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
            if (page == 0) HomeTodayPage(state, vm, onOffline = { showOffline = true })
            else HomeStatsPage(state, vm, onOffline = { showOffline = true })
        }
        BezelProgress(progress = goal, modifier = Modifier.fillMaxSize())
        if (showOffline) OfflinePanel(state, vm, onClose = { showOffline = false })
    }
}

/** Today: the number fills the top of the circle, the deck and the review button fill the rest. */
@Composable
private fun HomeTodayPage(state: UiState, vm: AppViewModel, onOffline: () -> Unit) {
    val home = state.home
    val decks = home?.decks.orEmpty()
    val selected = state.deckId?.let { id -> decks.firstOrNull { it.id == id } }
    val due: Int? = when {
        home == null -> null
        state.homeOffline -> home.remainingTotal
        selected != null -> state.deckDue[selected.id] ?: selected.dueTotal
        state.deckId == null -> state.dueTotal ?: home.remainingTotal
        else -> null
    }
    val loading = state.queueLoading || (state.homeLoading && home == null)
    val hasDue = (due ?: 0) > 0
    val action: () -> Unit = {
        if (home == null) {
            if (!state.homeLoading) vm.refresh()
        } else {
            vm.startReview()
        }
    }
    val hero = when {
        due != null -> formatCount(due)
        state.homeLoading || state.queueLoading || state.deckDueLoading -> "…"
        else -> "—"
    }
    Box(Modifier.fillMaxSize()) {
        // Page dots: the very top is too narrow for anything else.
        Row(
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(width = 14.dp, height = 4.dp).clip(RoundedCornerShape(50)).background(Accent))
            Box(Modifier.size(4.dp).clip(CircleShape).background(Ink.copy(alpha = 0.3f)))
        }
        HeroNumber(hero, baseline = 82f, top = 22f)
        StyledText(
            text = buildString {
                append(if (state.homeOffline) "офлайн" else if (state.pending > 0) "сегодня" else "повторить сегодня")
                if (state.pending > 0) append(" · ждут сети ${state.pending}")
            },
            size = 12.sp,
            color = Subtle,
            maxLines = 1,
            textAlign = TextAlign.Center,
            lineHeight = 15.sp,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 87.dp).width(190.dp)
        )
        // Deck selector: opens the deck list (all decks or one deck with its subdecks).
        val deckName = selected?.name ?: state.deckName ?: "Все колоды"
        Band(top = 107f, bottom = 150f, to = 50f, onClick = { vm.openDecks() }, label = "Колода: $deckName") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 15.dp, end = 9.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StyledText(
                    text = deckName,
                    size = 12.5.sp,
                    weight = FontWeight.SemiBold,
                    maxLines = 2,
                    lineHeight = 15.5.sp,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(6.dp))
                Chevron(color = Subtle)
            }
        }
        OfflineBand(state, onOffline)
        val label = when {
            state.queueLoading -> "Загрузка…"
            hasDue -> "Повторять"
            home == null -> if (state.homeLoading) "Загрузка…" else "Обновить"
            else -> "Проверить"
        }
        Band(
            top = 153f,
            bottom = 207f,
            onClick = action,
            label = label,
            enabled = !loading,
            color = if (hasDue && !loading) Accent else PlateHi
        ) {
            StyledText(
                text = label,
                size = 19.sp,
                weight = FontWeight.Bold,
                color = if (hasDue && !loading) OnAccent else Ink,
                maxLines = 1,
                lineHeight = 23.sp,
                modifier = Modifier.padding(bottom = 9.dp)
            )
        }
    }
}

/** The largest number whose digits still fit under the arc of the ring; [baseline] and [top] in dp. */
@Composable
private fun HeroNumber(text: String, baseline: Float, top: Float) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val fit = remember(text, density, baseline, top) {
        var size = 80f
        while (true) {
            val r = measurer.measure(
                text = AnnotatedString(text),
                style = TextStyle(
                    color = Ink,
                    fontSize = with(density) { size.dp.toSp() },
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.02).em,
                    fontFamily = Inter
                ),
                softWrap = false,
                maxLines = 1
            )
            val digitTop = baseline - size * 0.73f
            val half = r.size.width / density.density / 2f
            if (size <= 28f || (digitTop >= top && half <= halfChord(digitTop) - 3f)) return@remember r
            size -= 2f
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }
    Box(
        Modifier
            .fillMaxSize()
            .semantics { contentDescription = text }
            .drawBehind {
                drawText(fit, topLeft = Offset((size.width - fit.size.width) / 2f, baseline.dp.toPx() - fit.firstBaseline))
            }
    )
}

@Composable
private fun HomeStatsPage(state: UiState, vm: AppViewModel, onOffline: () -> Unit) {
    val home = state.home
    if (home == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (state.homeLoading) {
                Spinner(Modifier.size(40.dp))
            } else {
                StyledText(
                    state.error ?: "Нет данных",
                    size = 13.sp,
                    color = Subtle,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    lineHeight = 17.sp,
                    modifier = Modifier.width(164.dp)
                )
                Band(top = 153f, bottom = 207f, onClick = { vm.refresh() }, label = "Обновить", color = PlateHi) {
                    StyledText("Обновить", size = 17.sp, weight = FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(bottom = 9.dp))
                }
            }
        }
        return
    }
    CircleScroll(top = 17f, bottom = 34f) {
        StyledText(
            text = formatDuration(home.timeTodayMs),
            size = 28.sp,
            weight = FontWeight.Bold,
            maxLines = 1,
            textAlign = TextAlign.Center,
            lineHeight = 32.sp,
            letterSpacing = (-0.3).sp,
            modifier = Modifier.hugCircle()
        )
        StyledText(
            text = if (home.timeGoalMs > 0) "из ${formatDuration(home.timeGoalMs)} сегодня" else "сегодня",
            size = 11.5.sp,
            color = Subtle,
            maxLines = 1,
            textAlign = TextAlign.Center,
            lineHeight = 14.sp
        )
        val heat = state.heat
        if (!heat.isNullOrEmpty()) {
            Spacer(Modifier.height(8.dp))
            val today = LocalDate.now()
            val monthSum = remember(heat, today) {
                heat.entries.filter { it.key.year == today.year && it.key.month == today.month }.sumOf { it.value }
            }
            MonthHeatmap(days = heat, cell = 19.dp, gap = 3.dp, today = today)
            Spacer(Modifier.height(6.dp))
            StyledText(
                text = "${formatCount(monthSum)} за ${monthTitle(today).lowercase(Locale.forLanguageTag("ru"))}",
                size = 11.5.sp,
                color = Subtle,
                maxLines = 1,
                textAlign = TextAlign.Center,
                lineHeight = 14.sp,
                modifier = Modifier.hugCircle()
            )
        }
        Spacer(Modifier.height(10.dp))
        StatPair("Карточки", "${home.doneToday}/${home.goalTarget}", "Ждут", formatCount(home.remainingTotal))
        Spacer(Modifier.height(4.dp))
        StatPair("Серия", "${home.streakCurrent} дн", "Рекорд", "${home.streakBest} дн")
        if (!home.goalTitle.isNullOrBlank() || home.goalPercent != null) {
            Spacer(Modifier.height(12.dp))
            GoalBlock(home)
        }
        Spacer(Modifier.height(12.dp))
        OfflineStatsBlock(state, onOffline)
        if (home.phrase.isNotBlank()) {
            Spacer(Modifier.height(14.dp))
            StyledText(
                text = home.phrase,
                size = 12.sp,
                color = Subtle,
                maxLines = 6,
                textAlign = TextAlign.Center,
                lineHeight = 17.sp,
                modifier = Modifier.width(166.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.width(172.dp).hugCircle(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PillButton(
                text = if (state.homeLoading) "…" else "Обновить",
                onClick = { vm.refresh() },
                enabled = !state.homeLoading,
                modifier = Modifier.weight(1.25f),
                height = 48.dp,
                background = PlateHi,
                foreground = Ink,
                textSize = 13.sp
            )
            PillButton(
                text = "Токен",
                onClick = { vm.openTokenScreen() },
                modifier = Modifier.weight(1f),
                height = 48.dp,
                background = PlateHi,
                foreground = Ink,
                textSize = 13.sp
            )
        }
    }
}

/** Two values side by side over the full width of the circle. */
@Composable
private fun StatPair(label1: String, value1: String, label2: String, value2: String) {
    Row(Modifier.width(184.dp).hugCircle(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        StatCell(label1, value1, Modifier.weight(1f))
        StatCell(label2, value2, Modifier.weight(1f))
    }
}

@Composable
private fun StatCell(label: String, value: String, modifier: Modifier) {
    Column(
        modifier = modifier.clip(RoundedCornerShape(14.dp)).background(Plate).padding(vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        StyledText(value, size = 18.sp, weight = FontWeight.Bold, maxLines = 1, lineHeight = 22.sp)
        StyledText(label, size = 11.sp, color = Subtle, maxLines = 1, lineHeight = 14.sp)
    }
}

@Composable
private fun GoalBlock(home: HomeData) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(170.dp).hugCircle()) {
        if (!home.goalTitle.isNullOrBlank()) {
            StyledText(home.goalTitle, size = 12.5.sp, weight = FontWeight.SemiBold, maxLines = 2, textAlign = TextAlign.Center, lineHeight = 16.sp)
            Spacer(Modifier.height(6.dp))
        }
        val pct = ((home.goalPercent ?: 0f) / 100f).coerceIn(0f, 1f)
        ProgressLine(pct)
        if (home.goalPercent != null) {
            Spacer(Modifier.height(5.dp))
            StyledText("освоено ${home.goalPercent.toInt()}%", size = 11.sp, color = Subtle, maxLines = 1)
        }
    }
}

@Composable
private fun ProgressLine(fraction: Float) {
    Box(Modifier.height(7.dp).fillMaxWidth().clip(RoundedCornerShape(50)).background(Track)) {
        if (fraction > 0f) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).clip(RoundedCornerShape(50)).background(Accent))
        }
    }
}

// ---------------------------------------------------------------- Offline deck

/** 0..1 while downloading (weighted by cards + media files), or -1 when the total is not known yet. */
private fun offlineProgress(off: OfflineUi): Float {
    if (!off.syncing || off.mediaTotal <= 0) return -1f
    return (off.media.toFloat() / off.mediaTotal).coerceIn(0f, 1f)
}

private fun formatMb(bytes: Long): String {
    val mb = bytes / 1_048_576.0
    return if (mb < 10.0) String.format(Locale.US, "%.1f МБ", mb) else "${mb.roundToInt()} МБ"
}

private fun shortDate(ms: Long): String = try {
    val t = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault())
    String.format(Locale.US, "%02d.%02d %02d:%02d", t.dayOfMonth, t.monthValue, t.hour, t.minute)
} catch (e: Exception) {
    ""
}

/** Right end of the deck band: download arrow, live percent, or a check when the deck is saved. */
@Composable
private fun BoxScope.OfflineBand(state: UiState, onClick: () -> Unit) {
    val off = state.offline
    val mine = off.deckId == OfflineStore.key(state.deckId)
    val syncing = mine && off.syncing
    val saved = mine && off.meta != null
    val frac = if (syncing) offlineProgress(off) else -1f
    Band(top = 107f, bottom = 150f, from = 53f, onClick = onClick, label = "Офлайн-колода") {
        Box(Modifier.padding(end = 4.dp)) {
            when {
                syncing && frac < 0f -> Spinner(Modifier.size(18.dp))
                syncing -> StyledText("${(frac * 100).roundToInt()}%", size = 12.sp, weight = FontWeight.Bold, color = AccentBright, maxLines = 1)
                saved -> StyledText("✓", size = 18.sp, color = AccentBright, weight = FontWeight.Bold, maxLines = 1)
                else -> StyledText("↓", size = 19.sp, color = Ink, weight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

/** Stats page: offline deck status; the whole plate opens the panel. */
@Composable
private fun OfflineStatsBlock(state: UiState, onOpen: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val off = state.offline
    val mine = off.deckId == OfflineStore.key(state.deckId)
    val meta = if (mine) off.meta else null
    val syncing = mine && off.syncing
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(184.dp)
            .hugCircle()
            .clip(RoundedCornerShape(14.dp))
            .background(Plate)
            .clickable(role = Role.Button) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onOpen()
            }
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        StyledText("Офлайн-колода", size = 13.sp, weight = FontWeight.SemiBold, maxLines = 1, lineHeight = 17.sp)
        StyledText(
            text = when {
                syncing && off.cardsTotal <= 0 -> "карточки: ${formatCount(off.cards)}"
                syncing -> "карточки ${formatCount(off.cards)} / ${formatCount(off.cardsTotal)}\nфайлы ${formatCount(off.media)} / ${formatCount(off.mediaTotal)}"
                meta != null -> "${formatCount(meta.cards)} ${pluralRu(meta.cards, "карточка", "карточки", "карточек")} · ${formatMb(meta.bytes)}\n${shortDate(meta.savedAt)}"
                else -> "Скачать, чтобы повторять без интернета"
            },
            size = 11.sp,
            color = Subtle,
            maxLines = 2,
            textAlign = TextAlign.Center,
            lineHeight = 14.sp
        )
    }
}

/** Full-screen panel: download the selected deck with live counters, refresh or delete it. */
@Composable
private fun OfflinePanel(state: UiState, vm: AppViewModel, onClose: () -> Unit) {
    BackHandler { onClose() }
    val off = state.offline
    val key = OfflineStore.key(state.deckId)
    val mine = off.deckId == key
    val meta = if (mine) off.meta else null
    val syncing = mine && off.syncing
    val deckName = state.deckName ?: "Все колоды"
    // The delete button is large now, so it asks for a second tap.
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(confirmDelete) {
        if (confirmDelete) {
            delay(3000)
            confirmDelete = false
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {}
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(top = 40.dp, bottom = if (meta != null && !syncing) 63.dp else 57.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            StyledText(
                deckName,
                size = 11.5.sp,
                color = Subtle,
                maxLines = 1,
                textAlign = TextAlign.Center,
                lineHeight = 14.sp,
                modifier = Modifier.width(156.dp)
            )
            Spacer(Modifier.height(4.dp))
            when {
                syncing -> {
                    if (off.cardsTotal <= 0) {
                        StyledText("Список карточек…", size = 15.sp, weight = FontWeight.Bold, maxLines = 1, lineHeight = 20.sp)
                    }
                    CounterRow("Карточки", if (off.cardsTotal > 0) "${formatCount(off.cards)} / ${formatCount(off.cardsTotal)}" else formatCount(off.cards))
                    CounterRow("Файлы", if (off.mediaTotal > 0) "${formatCount(off.media)} / ${formatCount(off.mediaTotal)}" else "…")
                    CounterRow("Скачано", formatMb(off.bytes))
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.width(178.dp)) { ProgressLine(offlineProgress(off)) }
                }
                meta != null -> {
                    CounterRow("Карточки", formatCount(meta.cards))
                    CounterRow("Файлы", formatCount(meta.media))
                    CounterRow("Размер", formatMb(meta.bytes))
                    CounterRow("Обновлено", shortDate(meta.savedAt))
                }
                else -> StyledText(
                    text = "Карточки, фото и звук сохранятся в часах. Повторять можно без интернета.",
                    size = 13.5.sp,
                    maxLines = 5,
                    textAlign = TextAlign.Center,
                    lineHeight = 18.sp,
                    modifier = Modifier.width(182.dp)
                )
            }
            if (mine && !syncing && off.error != null) {
                Spacer(Modifier.height(3.dp))
                StyledText(off.error, size = 11.sp, color = Bad, maxLines = 2, textAlign = TextAlign.Center, lineHeight = 13.sp, modifier = Modifier.width(174.dp))
            }
        }
        BackCap("Офлайн", onClose)
        when {
            syncing -> EdgeButton("Отменить", onClick = { vm.cancelOfflineSync() }, color = PlateHi, textColor = Ink)
            meta != null -> {
                EdgeHalf(
                    text = if (confirmDelete) "Точно?" else "Удалить",
                    left = true,
                    top = PairTop,
                    color = PlateHi,
                    textColor = Bad,
                    onClick = {
                        if (confirmDelete) {
                            confirmDelete = false
                            vm.deleteOffline()
                        } else confirmDelete = true
                    }
                )
                EdgeHalf("Обновить", left = false, top = PairTop, color = Accent, textColor = OnAccent, onClick = { vm.syncOffline(true) })
            }
            else -> EdgeButton("Скачать", onClick = { vm.syncOffline(true) }, color = Accent, textColor = OnAccent)
        }
    }
}

private const val DecksTop = 42f
private const val EdgeTop = 158f
private const val PairTop = 151f       // a pair of long words needs the wider part of the circle
private const val EdgeBottom = 207f

/** Main action of a screen: fills the whole bottom of the circle. */
@Composable
private fun BoxScope.EdgeButton(
    text: String,
    onClick: () -> Unit,
    color: Color,
    textColor: Color,
    enabled: Boolean = true,
    sub: String? = null,
    top: Float = EdgeTop
) {
    Band(top = top, bottom = EdgeBottom, onClick = onClick, label = text, color = color, enabled = enabled) {
        Column(Modifier.padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            StyledText(text, size = 17.sp, weight = FontWeight.Bold, color = textColor, maxLines = 1, lineHeight = 20.sp)
            if (sub != null) StyledText(sub, size = 11.sp, color = textColor.copy(alpha = 0.8f), maxLines = 1, lineHeight = 13.sp)
        }
    }
}

/** Left or right half of the bottom of the circle, for a pair of actions. */
@Composable
private fun BoxScope.EdgeHalf(
    text: String,
    left: Boolean,
    color: Color,
    textColor: Color,
    onClick: () -> Unit,
    top: Float = EdgeTop,
    size: TextUnit = 13.5.sp
) {
    Band(
        top = top,
        bottom = EdgeBottom,
        from = if (left) -FaceDp else 1.5f,
        to = if (left) -1.5f else FaceDp,
        onClick = onClick,
        label = text,
        color = color
    ) {
        // The lens is thicker near the vertical axis: the word moves there.
        StyledText(
            text = text,
            size = size,
            weight = FontWeight.Bold,
            color = textColor,
            maxLines = 1,
            lineHeight = size * 1.2f,
            modifier = Modifier.padding(start = if (left) 12.dp else 0.dp, end = if (left) 0.dp else 12.dp, bottom = if (top == PairTop) 25.dp else 10.dp)
        )
    }
}

/** One "label ... value" line of the offline panel. */
@Composable
private fun CounterRow(label: String, value: String) {
    Row(
        modifier = Modifier.width(178.dp).padding(vertical = 1.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        StyledText(label, size = 13.sp, color = Subtle, maxLines = 1, lineHeight = 17.sp)
        StyledText(value, size = 13.sp, color = Ink, weight = FontWeight.SemiBold, maxLines = 1, lineHeight = 17.sp)
    }
}

// ---------------------------------------------------------------- Decks

@Composable
fun DecksScreen(state: UiState, vm: AppViewModel) {
    BackHandler { vm.closeDecks() }
    val home = state.home
    val done = home?.doneToday ?: 0
    val target = home?.goalTarget ?: 30
    val goal = if (target > 0) (done.toFloat() / target).coerceIn(0f, 1f) else 0f
    val decks = home?.decks.orEmpty()
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    // The list opens with the chosen deck in the middle of the circle, where rows are widest.
    // The measured position does not include the top padding of the list.
    var selectedY by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(state.deckId, decks.size) {
        if (state.deckId != null && decks.isNotEmpty()) {
            delay(150)
            selectedY?.let { y ->
                scroll.animateScrollTo((y + with(density) { (DecksTop - CenterDp).dp.toPx() }).roundToInt().coerceAtLeast(0))
            }
        }
    }
    Box(Modifier.fillMaxSize().background(Bg)) {
        CircleScroll(top = DecksTop, bottom = 58f, scroll = scroll) {
            DeckRow(
                name = "Все колоды",
                due = state.dueTotal ?: home?.remainingTotal,
                depth = 0,
                selected = state.deckId == null,
                onClick = { vm.selectDeck(null, null) }
            )
            if (decks.isEmpty()) {
                Spacer(Modifier.height(18.dp))
                if (state.homeLoading || state.deckDueLoading) Spinner(Modifier.size(32.dp))
                else StyledText("Нет колод", size = 13.sp, color = Subtle, maxLines = 1)
            } else {
                decks.forEach { d ->
                    val isSelected = state.deckId == d.id
                    DeckRow(
                        name = d.name,
                        due = state.deckDue[d.id],
                        depth = d.depth,
                        selected = isSelected,
                        modifier = if (isSelected) {
                            Modifier.onGloballyPositioned { selectedY = it.positionInParent().y + it.size.height / 2f }
                        } else Modifier,
                        onClick = { vm.selectDeck(d.id, d.name) }
                    )
                }
            }
        }
        BackCap("Колоды") { vm.closeDecks() }
        BezelProgress(goal, modifier = Modifier.fillMaxSize())
    }
}

/** One deck in the Anki-style tree: indent by depth, due count on the right. */
@Composable
private fun DeckRow(name: String, due: Int?, depth: Int, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .width(190.dp)
            .hugCircle()
            .padding(vertical = 1.5.dp)
            .heightIn(min = 41.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) PlateHi else Plate)
            .clickable(role = Role.Button) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .padding(start = 11.dp + (depth.coerceAtMost(4) * 8).dp, end = 11.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StyledText(
            text = name,
            size = 13.sp,
            weight = if (selected || depth == 0) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 2,
            lineHeight = 15.5.sp,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(7.dp))
        StyledText(
            text = due?.let { formatCount(it) } ?: "…",
            size = 14.sp,
            color = when {
                selected -> AccentBright
                (due ?: 0) > 0 -> Ink
                else -> Muted
            },
            weight = FontWeight.Bold,
            maxLines = 1,
            lineHeight = 17.sp
        )
    }
}

// ---------------------------------------------------------------- Review

@Composable
fun ReviewScreen(state: UiState, vm: AppViewModel) {
    var showSettings by remember { mutableStateOf(false) }
    BackHandler {
        if (showSettings) showSettings = false else vm.closeReview()
    }
    val card = state.queue.getOrNull(state.index)
    if (card == null) {
        val progress = if (state.queue.isEmpty()) 0f else state.index.toFloat() / state.queue.size
        Box(Modifier.fillMaxSize().background(Bg), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spinner(Modifier.size(44.dp))
                Spacer(Modifier.height(8.dp))
                StyledText("Загрузка…", size = 13.sp, color = Subtle, maxLines = 1)
            }
            BezelProgress(progress, modifier = Modifier.fillMaxSize())
        }
        return
    }
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    // One-hand wrist gestures: a shake shows the answer on the front and means «Знаю»
    // on the back; a quick flick (like the native Wear OS wrist gesture) grades the card:
    // flick toward (face up) = «Знаю» — the most frequent choice, flick away (face down)
    // = «Снова». (A wrist turn "like a key" was tried and removed: too tiring.)
    val context = LocalContext.current
    val revealedNow by rememberUpdatedState(state.revealed)
    val settingsNow by rememberUpdatedState(showSettings)
    val gesturesOn = state.review.gestures
    // Live gesture state for the on-screen hint; `confirm` tells what a gesture just did.
    var gesture by remember { mutableStateOf(GestureStatus()) }
    var confirm by remember { mutableStateOf<Pair<Int, String>?>(null) }
    DisposableEffect(gesturesOn) {
        if (!gesturesOn) {
            onDispose { }
        } else {
            fun say(text: String) {
                confirm = ((confirm?.first ?: 0) + 1) to text
            }
            val g = WristGestures(
                context,
                onShake = {
                    if (!settingsNow) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (revealedNow) {
                            vm.grade(3)
                            say("✓ Тряска → Знаю")
                        } else {
                            vm.reveal()
                            say("✓ Тряска → ответ")
                        }
                    }
                },
                onFlick = { dir ->
                    if (!settingsNow) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (revealedNow) {
                            // dir > 0 = face tips down/away, dir < 0 = face tips up/toward.
                            vm.grade(if (dir > 0) 1 else 3)
                            say(if (dir > 0) "✓ Флик → Снова" else "✓ Флик → Знаю")
                        } else {
                            vm.reveal()
                            say("✓ Флик → ответ")
                        }
                    }
                },
                onStatus = { gesture = it }
            )
            g.start()
            onDispose {
                g.stop()
                gesture = GestureStatus()
            }
        }
    }
    LaunchedEffect(confirm) {
        if (confirm != null) {
            delay(1100)
            confirm = null
        }
    }
    // Photo of the card (Anki rich.image): loaded while the question is on screen and
    // shown on the answer side as a heavily darkened full-screen background.
    val photoLoader = remember { CardPhotos(context) }
    DisposableEffect(Unit) { onDispose { photoLoader.release() } }
    var cardPhoto by remember(card.key) { mutableStateOf<ImageBitmap?>(null) }
    val photoAlpha = remember(card.key) { Animatable(0f) }
    LaunchedEffect(card.key, card.image) {
        cardPhoto = null
        photoAlpha.snapTo(0f)
        val path = card.image
        if (path != null) {
            photoLoader.load(path) { bmp -> cardPhoto = bmp }
        }
    }
    LaunchedEffect(cardPhoto) {
        if (cardPhoto != null) photoAlpha.animateTo(1f, tween(280))
    }
    // Swipe on the revealed card: right-to-left = "Знаю", left-to-right = "Снова".
    val drag = remember(card.key, state.revealed) { Animatable(0f) }
    val thresholdPx = with(density) { 26.dp.toPx() }
    val maxDragPx = with(density) { 84.dp.toPx() }
    val emphasisPx = with(density) { 8.dp.toPx() }
    val dragDir by remember(drag) {
        derivedStateOf {
            when {
                drag.value <= -emphasisPx -> -1
                drag.value >= emphasisPx -> 1
                else -> 0
            }
        }
    }
    val settle: suspend () -> Unit = {
        drag.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow))
    }
    // Sound only on the answer side: the front is a hint, nothing is generated or played for it.
    val sideClip = remember(card, state.revealed) {
        if (state.revealed) CardAudio.backClip(card) else null
    }
    LaunchedEffect(card.key, state.revealed) {
        if (state.revealed) vm.autoplayCardAudio() else vm.stopAudio()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .pointerInput(state.revealed, card.key, showSettings) {
                if (!state.revealed || showSettings) return@pointerInput
                detectHorizontalDragGestures(
                    onDragCancel = { scope.launch { settle() } },
                    onDragEnd = {
                        val v = drag.value
                        if (v <= -thresholdPx) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            vm.grade(3)
                        } else if (v >= thresholdPx) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            vm.grade(1)
                        } else {
                            scope.launch { settle() }
                        }
                    },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        scope.launch { drag.snapTo((drag.value + amount).coerceIn(-maxDragPx, maxDragPx)) }
                    }
                )
            }
    ) {
        // The card is composed directly (no AnimatedContent) so a settings change always
        // redraws the card at once; the flip just fades the new side in.
        val revealed = state.revealed
        val flip = remember(card.key, revealed) { Animatable(0f) }
        LaunchedEffect(card.key, revealed) { flip.animateTo(1f, tween(170)) }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = flip.value }
        ) {
            if (!revealed) {
                FrontContent(card = card, prefs = state.review, haptic = haptic, onReveal = { vm.reveal() })
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = drag.value
                            alpha = 1f - 0.55f * (abs(drag.value) / maxDragPx).coerceIn(0f, 1f)
                        }
                ) {
                    // The card photo fills the whole watch face and stays bright; the text on it
                    // is kept readable by its own outline and shadow (see FitColumn).
                    val bg = cardPhoto
                    val photoOn = bg != null && state.review.photoBack
                    if (photoOn && bg != null) {
                        Image(
                            bitmap = bg,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = photoAlpha.value }
                        )
                    }
                    BackContent(card = card, prefs = state.review, onPhoto = photoOn)
                }
            }
        }

        // While a gesture is in progress its target word lights up, like during a swipe.
        val liveDir = when {
            gesture.flick < -0.1f -> -1     // флик к себе → «Знаю»
            gesture.flick > 0.1f -> 1       // флик от себя → «Снова»
            gesture.shake > 0 -> -1         // shake on the back = «Знаю»
            else -> 0
        }
        val activeDir = if (dragDir != 0) dragDir else liveDir
        if (state.revealed) {
            GradeButton("Снова", left = true, color = if (activeDir > 0) Ink else PlateHi, textColor = if (activeDir > 0) Bg else Ink) { vm.grade(1) }
            GradeButton("Знаю", left = false, color = if (activeDir < 0) AccentBright else Accent, textColor = OnAccent) { vm.grade(3) }
        }

        // Tiny controls along the top arc: settings, sound (or the counter on the front), close.
        // While a gesture is felt (or has just fired) the same place shows the live hint.
        val playing = state.audioPlaying != null
        val hintText = confirm?.second ?: liveGestureText(gesture)
        if (hintText != null) {
            Band(top = CapTop, bottom = 28f, onClick = {}, enabled = false, label = hintText) {
                StyledText(
                    text = hintText,
                    size = 9.sp,
                    color = AccentBright,
                    weight = FontWeight.Bold,
                    maxLines = 1,
                    lineHeight = 11.sp,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        } else {
            RimIcon(x = -32f, y = 18f, label = "Настройки карточки", onClick = { vm.stopAudio(); showSettings = true }) {
                GearIcon(color = Ink, width = 9.dp)
            }
            if (state.revealed && sideClip != null) {
                RimIcon(x = 0f, y = 14f, label = "Повторить звук", onClick = { vm.replayCardAudio() }) {
                    SpeakerIcon(color = if (playing) AccentBright else Ink, playing = playing, width = 10.dp)
                }
            } else {
                StyledText(
                    text = "${state.index + 1}/${state.queue.size}",
                    size = 8.5.sp,
                    color = Subtle,
                    weight = FontWeight.SemiBold,
                    maxLines = 1,
                    lineHeight = 10.sp,
                    shadow = Shadow(Color.Black.copy(alpha = 0.9f), Offset(0f, 1f), 5f),
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 9.dp)
                )
            }
            RimIcon(x = 32f, y = 18f, label = "Закрыть", onClick = { vm.closeReview() }) {
                CrossIcon(color = Ink, width = 7.5.dp)
            }
        }

        if (showSettings) {
            ReviewSettingsPanel(prefs = state.review, gesture = gesture, onChange = { vm.updateReviewPrefs(it) }, onClose = { showSettings = false })
        }

        BezelProgress(
            progress = (state.index.toFloat() / state.queue.size).coerceIn(0f, 1f),
            modifier = Modifier.fillMaxSize()
        )
    }
}

/** Text about a gesture in progress: what the watch feels and where it leads. */
private fun liveGestureText(s: GestureStatus): String? {
    if (s.flick != 0f) {
        // Negative = flick toward the face = «Знаю»; positive = flick away = «Снова».
        return "Флик → ${if (s.flick < 0f) "Знаю" else "Снова"} ${gesturePct(s.flick)}"
    }
    if (s.shake > 0) {
        val n = s.shake.coerceIn(0, 3)
        return "Тряска " + "●".repeat(n) + "○".repeat(3 - n)
    }
    return null
}

private fun gesturePct(v: Float): String = "${(abs(v).coerceIn(0f, 1f) * 10).roundToInt() * 10}%"

/** Line in the settings panel: live gesture test (nothing is graded while it is open). */
private fun panelGestureText(s: GestureStatus): String? {
    if (s.fired.isNotEmpty()) {
        val what = when (s.fired) {
            "shake" -> "Тряска"
            "flick+" -> "Флик → Снова"
            "flick-" -> "Флик → Знаю"
            else -> ""
        }
        if (what.isNotEmpty()) return "✓ $what"
    }
    return liveGestureText(s)
}

// ---------------------------------------------------------------- Review card
// The card is laid out as blocks with base sizes at scale 1. For every candidate scale the
// text is really measured and EVERY LINE is checked against the circle: a short line (the
// word, the furigana) may stand high under the arc, a long one needs the wide middle.
// This lets the text be much bigger than fitting one rectangle into the circle.

private const val ContentTop = 25f
private const val GradeTop = 184f
private const val BackBottom = GradeTop - 2f
private const val RevealTop = 187f
private const val FrontBottom = RevealTop - 2f
private const val TouchReach = 14f   // small buttons are easier to hit than they look
private const val TextRimDp = 95f              // free space for the outline and the page dots
private const val CardScrollWidthDp = 162f
private val CardWidthsDp = floatArrayOf(192f, 182f, 172f, 162f, 150f, 136f, 120f)

private data class FitResult(val scale: Float, val widthPx: Int, val topDp: Float, val heightDp: Float)

private data class FitBlock(
    val text: AnnotatedString,
    val size: Float,
    val weight: FontWeight = FontWeight.Normal,
    val color: Color = Ink,
    val lineFactor: Float = 1.3f,
    val gap: Float = 0f,
    val tracking: Float = 0f,
    val oneLine: Boolean = false // a short word must not be broken just to become bigger
)

/** One measured text line: vertical position inside the column and half of its width, in dp. */
private class FitLine(val top: Float, val bottom: Float, val half: Float, val orphan: Boolean)

/** Lines and total height (dp) of the column, or null when a word would be cut in the middle. */
private fun measureLines(
    measurer: TextMeasurer,
    blocks: List<FitBlock>,
    scale: Float,
    widthPx: Int,
    density: Density
): Pair<List<FitLine>, Float>? {
    val lines = ArrayList<FitLine>()
    val px = density.density
    var y = 0f
    blocks.forEachIndexed { i, b ->
        if (i > 0) y += with(density) { (b.gap * scale).dp.roundToPx() }
        val res = measurer.measure(
            text = b.text,
            style = TextStyle(
                color = b.color,
                fontSize = (b.size * scale).sp,
                fontWeight = b.weight,
                lineHeight = (b.size * scale * b.lineFactor).sp,
                letterSpacing = (b.tracking * scale).sp,
                textAlign = TextAlign.Center,
                fontFamily = Inter
            ),
            overflow = TextOverflow.Clip,
            softWrap = true,
            constraints = Constraints(maxWidth = widthPx)
        )
        if (res.multiParagraph.minIntrinsicWidth > widthPx || (b.oneLine && res.lineCount > 1)) return null
        val widest = (0 until res.lineCount).maxOf { res.getLineRight(it) - res.getLineLeft(it) }
        for (n in 0 until res.lineCount) {
            // One or two characters left alone on the last line («る。») look like a mistake.
            val orphan = n > 0 && n == res.lineCount - 1 && res.getLineRight(n) - res.getLineLeft(n) < widest * 0.2f
            val lt = res.getLineTop(n)
            val lb = res.getLineBottom(n)
            val air = (lb - lt) * 0.12f // glyphs do not touch the edges of the line box
            lines.add(FitLine((y + lt + air) / px, (y + lb - air) / px, (res.getLineRight(n) - res.getLineLeft(n)) / 2f / px, orphan))
        }
        y += res.size.height
    }
    return lines to y / px
}

/** Top (dp) at which all lines are inside the circle and the zone; the closest to the screen centre. */
private fun placeLines(lines: List<FitLine>, height: Float, zoneTop: Float, zoneBottom: Float): Float? {
    if (height > zoneBottom - zoneTop) return null
    val last = zoneBottom - height
    val ideal = (CenterDp - height / 2f).coerceIn(zoneTop, last)
    for (step in 0..6) {
        for (sign in intArrayOf(1, -1)) {
            val top = ideal + sign * step * 3f
            if (top < zoneTop || top > last) continue
            if (lines.all { it.half <= minOf(halfChord(top + it.top, TextRimDp), halfChord(top + it.bottom, TextRimDp)) }) return top
        }
    }
    return null
}

private fun fitAt(
    measurer: TextMeasurer, blocks: List<FitBlock>, scale: Float, density: Density, zoneTop: Float, zoneBottom: Float,
    allowOrphans: Boolean = true
): FitResult? {
    for (w in CardWidthsDp) {
        val widthPx = with(density) { w.dp.roundToPx() }
        val (lines, height) = measureLines(measurer, blocks, scale, widthPx, density) ?: return null
        // A narrower column is only taller.
        if (height > zoneBottom - zoneTop) return null
        if (!allowOrphans && lines.any { it.orphan }) continue
        val top = placeLines(lines, height, zoneTop, zoneBottom)
        if (top != null) return FitResult(scale, widthPx, top, height)
    }
    return null
}

/** Largest scale in [min..max] at which the card fits the circle (binary search), or null. */
private fun fitCard(
    measurer: TextMeasurer, blocks: List<FitBlock>, density: Density, min: Float, max: Float, zoneTop: Float, zoneBottom: Float
): FitResult? {
    var best = fitAt(measurer, blocks, min, density, zoneTop, zoneBottom) ?: return null
    var lo = min
    var hi = max
    repeat(7) {
        val mid = (lo + hi) / 2f
        val r = fitAt(measurer, blocks, mid, density, zoneTop, zoneBottom, allowOrphans = false)
        if (r != null) {
            best = r
            lo = mid
        } else hi = mid
    }
    return best
}

/**
 * The column of card text. On a photo ([outlined]) every block gets a black outline with a soft
 * shadow under the letters, like film subtitles: readable on any picture without darkening it.
 */
@Composable
private fun FitColumn(blocks: List<FitBlock>, scale: Float, modifier: Modifier = Modifier, outlined: Boolean = false) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        blocks.forEachIndexed { i, b ->
            // key(b): a weight-only change (bold on/off) must rebuild the text node,
            // otherwise the old glyphs stay on screen until the next scroll or flip.
            key(b, outlined) {
                if (i > 0) Spacer(Modifier.height((b.gap * scale).dp))
                val style = TextStyle(
                    color = if (outlined) b.color.copy(alpha = b.color.alpha.coerceAtLeast(0.94f)) else b.color,
                    fontSize = (b.size * scale).sp,
                    fontWeight = b.weight,
                    lineHeight = (b.size * scale * b.lineFactor).sp,
                    letterSpacing = (b.tracking * scale).sp,
                    textAlign = TextAlign.Center,
                    fontFamily = Inter
                )
                Box {
                    if (outlined) {
                        val px = with(LocalDensity.current) { (b.size * scale).sp.toPx() }
                        val width = (px * 0.15f).coerceIn(5f, 11f) // half of it is outside the letter
                        BasicText(
                            text = b.text,
                            modifier = Modifier.clearAndSetSemantics { },
                            style = style.copy(
                                color = Color.Black,
                                drawStyle = Stroke(width = width, join = StrokeJoin.Round),
                                shadow = Shadow(Color.Black, Offset(0f, 1.5f), 16f)
                            )
                        )
                    }
                    BasicText(text = b.text, style = style)
                }
            }
        }
    }
}

private fun frontBlocks(card: Card, prefs: ReviewPrefs): List<FitBlock> {
    val out = ArrayList<FitBlock>()
    out.add(FitBlock(AnnotatedString(card.front), 30f, weight = FontWeight.Bold, color = Ink, lineFactor = 1.12f, tracking = -0.5f, oneLine = card.front.length <= 6 && card.kind != "grammar"))
    val reading = card.reading?.trim().orEmpty()
    if (card.kind == "grammar" && reading.isNotEmpty() && reading != card.front) {
        out.add(FitBlock(AnnotatedString(reading), 10.5f, color = Subtle, lineFactor = 1.3f, gap = 2.5f))
    }
    return if (prefs.bold) out.map { it.copy(weight = FontWeight.Bold) } else out
}

/**
 * The answer itself: the word (furigana above it) and its meaning. The example, its translation
 * and the note are on the second page, see [exampleBlocks].
 */
private fun backBlocks(card: Card, prefs: ReviewPrefs): List<FitBlock> {
    val out = ArrayList<FitBlock>()
    val reading = card.reading?.trim().orEmpty()
    val showReading = prefs.showReading && reading.isNotEmpty()
    if (card.kind == "grammar") {
        out.add(FitBlock(AnnotatedString(card.front), 11f, color = Muted, lineFactor = 1.3f))
        if (showReading && reading != card.front) {
            out.add(FitBlock(AnnotatedString(reading), 9.5f, color = Muted, lineFactor = 1.3f, gap = 1f))
        }
        if (prefs.showMeaning && card.meaning.isNotBlank()) {
            out.add(FitBlock(AnnotatedString(card.meaning), 14f, weight = FontWeight.Bold, color = AccentBright, lineFactor = 1.22f, gap = 4.5f))
        }
    } else {
        // 1. Furigana: the reading sits right above the word, like in real Japanese text.
        if (showReading && prefs.furiganaTop) {
            out.add(FitBlock(AnnotatedString(reading), 7.5f, weight = FontWeight.SemiBold, color = AccentBright, lineFactor = 1.1f))
            out.add(FitBlock(AnnotatedString(card.front), 22f, weight = FontWeight.Bold, color = Ink, lineFactor = 1.1f, tracking = -0.3f, gap = 0.5f))
        } else {
            out.add(FitBlock(AnnotatedString(card.front), 22f, weight = FontWeight.Bold, color = Ink, lineFactor = 1.1f, tracking = -0.3f))
            if (showReading) {
                out.add(FitBlock(AnnotatedString(reading), 7.5f, weight = FontWeight.SemiBold, color = AccentBright, lineFactor = 1.15f, gap = 1.5f))
            }
        }
        // 2. The meaning right under the word.
        if (prefs.showMeaning && card.meaning.isNotBlank()) {
            out.add(FitBlock(AnnotatedString(card.meaning), 13f, weight = FontWeight.SemiBold, color = Ink, lineFactor = 1.22f, gap = 3f))
        }
    }
    if (out.isEmpty()) {
        out.add(FitBlock(AnnotatedString(card.front), 22f, weight = FontWeight.Bold, color = Ink, lineFactor = 1.1f))
    }
    return if (prefs.bold) out.map { it.copy(weight = FontWeight.Bold) } else out
}

/** Second page of the answer: the example, its translation and the note (empty = no page). */
private fun exampleBlocks(card: Card, prefs: ReviewPrefs): List<FitBlock> {
    val out = ArrayList<FitBlock>()
    if (prefs.showExample && !card.example.isNullOrBlank()) {
        out.add(FitBlock(AnnotatedString(card.example), 15f, weight = FontWeight.SemiBold, lineFactor = 1.3f))
    }
    if (prefs.showExampleRu && !card.exampleRu.isNullOrBlank()) {
        out.add(FitBlock(AnnotatedString(card.exampleRu), 12.5f, color = Ink.copy(alpha = 0.85f), lineFactor = 1.3f, gap = 6f))
    }
    if (prefs.showNote && !card.note.isNullOrBlank()) {
        out.add(FitBlock(AnnotatedString(card.note), 11.5f, color = Subtle, lineFactor = 1.3f, gap = 5f))
    }
    return if (prefs.bold) out.map { it.copy(weight = FontWeight.Bold) } else out
}

@Composable
private fun BoxScope.FrontContent(card: Card, prefs: ReviewPrefs, haptic: HapticFeedback, onReveal: () -> Unit) {
    val blocks = remember(card.key, card.front, card.reading, card.kind, prefs) { frontBlocks(card, prefs) }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val fit = remember(blocks, density, prefs.textScale) {
        // 100% and more = the largest size that fits; less = that size made smaller.
        val auto = fitCard(measurer, blocks, density, 0.3f, 2.6f, ContentTop, FrontBottom)
        if (auto == null || prefs.textScale >= 1f) auto
        else fitAt(measurer, blocks, auto.scale * prefs.textScale, density, ContentTop, FrontBottom) ?: auto
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onReveal()
            },
        contentAlignment = Alignment.TopCenter
    ) {
        if (fit != null) {
            FitColumn(blocks, fit.scale, Modifier.padding(top = fit.topDp.dp).width(with(density) { fit.widthPx.toDp() }))
        } else {
            // Endless front: keep a readable size and scroll.
            ScrollCard(blocks, 0.45f, FrontBottom)
        }
    }
    Band(top = RevealTop, bottom = EdgeBottom, onClick = onReveal, label = "Показать ответ", color = PlateHi, corner = 5f, reach = TouchReach) {
        StyledText("Ответ", size = 10.5.sp, weight = FontWeight.SemiBold, maxLines = 1, lineHeight = 12.sp, modifier = Modifier.padding(bottom = 4.dp))
    }
}

/** Small half of the bottom arc: «Снова» or «Знаю». */
@Composable
private fun BoxScope.GradeButton(text: String, left: Boolean, color: Color, textColor: Color, onClick: () -> Unit) {
    Band(
        top = GradeTop,
        bottom = EdgeBottom,
        from = if (left) -FaceDp else 1f,
        to = if (left) -1f else FaceDp,
        onClick = onClick,
        label = text,
        color = color,
        corner = 5f,
        reach = TouchReach
    ) {
        StyledText(
            text = text,
            size = 10.5.sp,
            weight = FontWeight.Bold,
            color = textColor,
            maxLines = 1,
            lineHeight = 12.sp,
            modifier = Modifier.padding(start = if (left) 14.dp else 0.dp, end = if (left) 0.dp else 14.dp, bottom = 6.dp)
        )
    }
}

private const val BackMaxScale = 1.9f    // short cards get bigger text (× font setting)
private const val BackMinScale = 0.82f   // smallest scale that still reads like a normal card

/**
 * The answer: the first page is the word with its meaning in the largest type that fits,
 * the second page (swipe up) is the example. Text never gets smaller than [BackMinScale]:
 * a longer page keeps that size and scrolls.
 */
@Composable
private fun BackContent(card: Card, prefs: ReviewPrefs, onPhoto: Boolean) {
    val main = remember(card, prefs) { backBlocks(card, prefs) }
    val example = remember(card, prefs) { exampleBlocks(card, prefs) }
    // key(card.key): every card opens on its first page.
    key(card.key) {
        val pager = rememberPagerState(pageCount = { if (example.isEmpty()) 1 else 2 })
        // A light veil keeps white letters apart from white skies; small text gets a bit more.
        val veil = if (onPhoto) Modifier.drawBehind {
            val page = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
            drawRect(Color.Black.copy(alpha = 0.14f + 0.22f * page))
        } else Modifier
        Box(Modifier.fillMaxSize().then(veil)) {
            VerticalPager(state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
                BackPage(if (page == 0) main else example, prefs, onPhoto)
            }
            if (example.isNotEmpty()) {
                Column(
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    repeat(2) { i ->
                        Box(
                            Modifier.size(3.dp, if (pager.currentPage == i) 9.dp else 3.dp)
                                .clip(CircleShape)
                                .background(if (pager.currentPage == i) Ink else Ink.copy(alpha = 0.5f))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BackPage(blocks: List<FitBlock>, prefs: ReviewPrefs, onPhoto: Boolean) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val fit = remember(blocks, density, prefs.textScale) {
        fitCard(measurer, blocks, density, BackMinScale, maxOf(BackMaxScale * prefs.textScale, BackMinScale), ContentTop, BackBottom)
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        if (fit != null) {
            FitColumn(
                blocks, fit.scale,
                Modifier.padding(top = fit.topDp.dp).width(with(density) { fit.widthPx.toDp() }),
                outlined = onPhoto
            )
        } else {
            ScrollCard(blocks, BackMinScale, BackBottom, outlined = onPhoto)
        }
    }
}

/** A card that does not fit: normal size, scrolls between the top controls and [bottom]. */
@Composable
private fun ScrollCard(blocks: List<FitBlock>, scale: Float, bottom: Float, outlined: Boolean = false) {
    val scroll = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = ContentTop.dp, bottom = (FaceDp - bottom).dp)
            // Fade the text itself at the cut edges, so the photo behind stays untouched.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val fade = 14.dp.toPx() / size.height
                val up = if (scroll.value > 0) Color.Transparent else Color.Black
                val down = if (scroll.value < scroll.maxValue) Color.Transparent else Color.Black
                drawRect(
                    brush = Brush.verticalGradient(0f to up, fade to Color.Black, 1f - fade to Color.Black, 1f to down),
                    blendMode = BlendMode.DstIn
                )
            }
            .verticalScroll(scroll)
            .padding(top = 17.dp, bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        FitColumn(blocks, scale, Modifier.width(CardScrollWidthDp.dp), outlined)
    }
}

// ---------------------------------------------------------------- Review settings

/** Review-time settings: font size and bold, furigana, and which answer blocks to show. */
@Composable
private fun ReviewSettingsPanel(prefs: ReviewPrefs, gesture: GestureStatus, onChange: (ReviewPrefs) -> Unit, onClose: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {}
    ) {
        CircleScroll(top = 42f, bottom = 58f) {
            Row(
                modifier = Modifier.width(RowWidthDp.dp).hugCircle().height(46.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StepButton("−", "Уменьшить шрифт", enabled = prefs.textScale > 0.801f) {
                    onChange(prefs.copy(textScale = prefs.textScale - 0.05f))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    StyledText("${(prefs.textScale * 100).roundToInt()}%", size = 17.sp, weight = FontWeight.Bold, maxLines = 1, lineHeight = 20.sp)
                    StyledText("Шрифт", size = 11.sp, color = Subtle, maxLines = 1, lineHeight = 13.sp)
                }
                StepButton("+", "Увеличить шрифт", enabled = prefs.textScale < 1.499f) {
                    onChange(prefs.copy(textScale = prefs.textScale + 0.05f))
                }
            }
            ToggleRow("Жирный шрифт", prefs.bold) { onChange(prefs.copy(bold = it)) }
            ToggleRow("Фуригана сверху", prefs.furiganaTop) { onChange(prefs.copy(furiganaTop = it)) }
            ToggleRow("Жесты запястья", prefs.gestures) { onChange(prefs.copy(gestures = it)) }
            // Live test line: move your wrist right here and watch what the detector sees.
            val test = panelGestureText(gesture)
            StyledText(
                text = test ?: "Тряхни или мотни кистью",
                size = 12.sp,
                weight = FontWeight.SemiBold,
                color = when {
                    gesture.fired.isNotEmpty() -> AccentBright
                    test != null -> Accent
                    else -> Subtle
                },
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(RowWidthDp.dp).padding(vertical = 5.dp)
            )
            StyledText(
                text = "Обратная сторона",
                size = 13.sp,
                weight = FontWeight.Bold,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(RowWidthDp.dp).padding(top = 8.dp, bottom = 5.dp)
            )
            ToggleRow("Фуригана", prefs.showReading) { onChange(prefs.copy(showReading = it)) }
            ToggleRow("Перевод", prefs.showMeaning) { onChange(prefs.copy(showMeaning = it)) }
            ToggleRow("Заметка", prefs.showNote) { onChange(prefs.copy(showNote = it)) }
            ToggleRow("Пример", prefs.showExample) { onChange(prefs.copy(showExample = it)) }
            ToggleRow("Перевод примера", prefs.showExampleRu) { onChange(prefs.copy(showExampleRu = it)) }
            ToggleRow("Фото фоном", prefs.photoBack) { onChange(prefs.copy(photoBack = it)) }
        }
        BackCap("Карточка", onClose)
    }
}

private const val RowWidthDp = 188f

/** One settings line: label on the left, switch on the right; the whole row is tappable. */
@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .width(RowWidthDp.dp)
            .hugCircle()
            .padding(vertical = 1.5.dp)
            .height(41.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Plate)
            .toggleable(value = checked, role = Role.Switch) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onChange(it)
            }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StyledText(label, size = 13.sp, color = if (checked) Ink else Subtle, maxLines = 1, lineHeight = 16.sp, modifier = Modifier.weight(1f))
        Box(
            modifier = Modifier
                .size(width = 34.dp, height = 20.dp)
                .clip(RoundedCornerShape(50))
                .background(if (checked) Accent else Color(0xFF3A3A3A)),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(Modifier.padding(horizontal = 3.dp).size(14.dp).clip(CircleShape).background(if (checked) OnAccent else Ink))
        }
    }
}

/** Round −/+ button for the font size. */
@Composable
private fun StepButton(glyph: String, label: String, enabled: Boolean, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Plate)
            .semantics { contentDescription = label }
            .clickable(enabled = enabled, role = Role.Button) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        StyledText(glyph, size = 20.sp, weight = FontWeight.Bold, color = if (enabled) Ink else Ink.copy(alpha = 0.3f), maxLines = 1)
    }
}

// ---------------------------------------------------------------- Done

@Composable
fun DoneScreen(state: UiState, vm: AppViewModel) {
    BackHandler { vm.backToHome() }
    val home = state.home
    val deckId = state.deckId
    val left = if (deckId == null) (home?.remainingTotal ?: 0) else (state.deckDue[deckId] ?: 0)
    val hasMore = left > 0
    Box(Modifier.fillMaxSize().background(Bg)) {
        StyledText(
            text = if (hasMore) "Порция готова" else "На сегодня всё",
            size = 14.sp,
            weight = FontWeight.Bold,
            color = AccentBright,
            maxLines = 1,
            lineHeight = 17.sp,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 25.dp)
        )
        HeroNumber("${state.answered}", baseline = if (hasMore) 95f else 112f, top = 48f)
        StyledText(
            text = "${pluralRu(state.answered, "карточка", "карточки", "карточек")} за сессию",
            size = 12.5.sp,
            color = Subtle,
            maxLines = 1,
            lineHeight = 15.sp,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = if (hasMore) 100.dp else 119.dp)
        )
        if (hasMore) {
            Band(top = 120f, bottom = 155f, onClick = { vm.backToHome() }, label = "На главную") {
                StyledText("На главную", size = 14.sp, weight = FontWeight.SemiBold, maxLines = 1, lineHeight = 17.sp)
            }
            EdgeButton(
                text = if (state.queueLoading) "Загрузка…" else "Продолжить",
                sub = "ещё ${formatCount(left)} ${pluralRu(left, "ждёт", "ждут", "ждут")}",
                onClick = { vm.startReview() },
                enabled = !state.queueLoading,
                color = if (state.queueLoading) PlateHi else Accent,
                textColor = if (state.queueLoading) Ink else OnAccent
            )
        } else {
            EdgeButton("На главную", onClick = { vm.backToHome() }, color = Accent, textColor = OnAccent)
        }
        BezelProgress(1f, modifier = Modifier.fillMaxSize())
    }
}

// ---------------------------------------------------------------- Token setup

@Composable
fun TokenScreen(error: String?, hasToken: Boolean, onSubmit: (String) -> Unit, onCancel: () -> Unit) {
    BackHandler(enabled = hasToken) { onCancel() }
    var localError by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (data != null) {
            val text = android.app.RemoteInput.getResultsFromIntent(data)?.getCharSequence(TOKEN_KEY)?.toString()
            if (!text.isNullOrBlank()) onSubmit(text)
        }
    }

    fun openInput() {
        try {
            val input = android.app.RemoteInput.Builder(TOKEN_KEY)
                .setLabel("Токен Naminori")
                .wearableExtender {
                    setEmojisAllowed(false)
                    setInputActionType(EditorInfo.IME_ACTION_DONE)
                }
                .build()
            val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
            RemoteInputIntentHelper.putRemoteInputsExtra(intent, listOf(input))
            launcher.launch(intent)
            localError = null
        } catch (e: Exception) {
            localError = "Ввод недоступен. Токен можно задать через ADB."
        }
    }

    Box(Modifier.fillMaxSize().background(Bg)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(top = if (hasToken) 40.dp else 22.dp, bottom = 58.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            StyledText("波乗り", size = 36.sp, color = Accent, weight = FontWeight.Bold, maxLines = 1, lineHeight = 42.sp)
            Spacer(Modifier.height(4.dp))
            val shownError = error ?: localError
            StyledText(
                text = shownError?.takeIf { it.isNotBlank() }
                    ?: if (hasToken) "Токен сохранён. Введите новый, чтобы заменить." else "Введите API-токен из настроек Naminori → «API-токены»",
                size = 13.sp,
                color = if (shownError.isNullOrBlank()) Ink else Bad,
                maxLines = 4,
                textAlign = TextAlign.Center,
                lineHeight = 17.sp,
                modifier = Modifier.width(178.dp)
            )
        }
        if (hasToken) BackCap("Токен", onCancel)
        EdgeButton("Ввести токен", onClick = { openInput() }, color = Accent, textColor = OnAccent)
        BezelProgress(0f, modifier = Modifier.fillMaxSize())
    }
}

// ---------------------------------------------------------------- Loading

@Composable
fun LoadingScreen() {
    Box(Modifier.fillMaxSize().background(Bg), contentAlignment = Alignment.Center) {
        StyledText("波乗り", size = 52.sp, color = Accent, weight = FontWeight.Bold, maxLines = 1, lineHeight = 60.sp)
        Spinner(Modifier.fillMaxSize().padding(1.dp))
    }
}

// ---------------------------------------------------------------- Formatting

fun formatCount(n: Int): String =
    java.text.NumberFormat.getIntegerInstance(Locale("ru")).format(n.toLong()).replace('\u00A0', ' ')

fun pluralRu(n: Int, one: String, few: String, many: String): String {
    val n10 = n % 10
    val n100 = n % 100
    return when {
        n10 == 1 && n100 != 11 -> one
        n10 in 2..4 && n100 !in 12..14 -> few
        else -> many
    }
}

fun formatDuration(ms: Long): String {
    val totalMin = ms / 60000L
    if (totalMin <= 0L) return if (ms > 0L) "<1 мин" else "0 мин"
    val h = totalMin / 60L
    val m = totalMin % 60L
    return if (h > 0L) "$h ч $m мин" else "$m мин"
}

