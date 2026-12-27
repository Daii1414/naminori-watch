package com.nagi.naminori.watch

import android.view.inputmethod.EditorInfo
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.wear.input.RemoteInputIntentHelper
import androidx.wear.input.wearableExtender
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt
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
        if (pager.currentPage == 0) {
            Row(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(width = 14.dp, height = 4.dp).clip(RoundedCornerShape(50)).background(Accent))
                Box(Modifier.size(4.dp).clip(CircleShape).background(Ink.copy(alpha = 0.22f)))
            }
        }
        if (showOffline) OfflinePanel(state, vm, onClose = { showOffline = false })
    }
}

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
    val haptic = LocalHapticFeedback.current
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
    val heroSize = when {
        hero.length <= 5 -> 42.sp
        hero.length == 6 -> 36.sp
        else -> 30.sp
    }

    val deckInteraction = remember { MutableInteractionSource() }
    val deckPressed by deckInteraction.collectIsPressedAsState()
    val deckScale by animateFloatAsState(
        targetValue = if (deckPressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
        label = "deckPress"
    )
    Box(Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier.fillMaxSize().padding(top = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        StyledText(
            text = hero,
            size = heroSize,
            weight = FontWeight.Bold,
            maxLines = 1,
            textAlign = TextAlign.Center,
            lineHeight = heroSize * 1.06f,
            letterSpacing = (-0.6).sp
        )
        Spacer(Modifier.height(2.dp))
        StyledText(
            text = buildString {
                append(if (state.homeOffline) "к повторению · офлайн-колода" else "к повторению на сегодня")
                if (state.pending > 0) append(" · ждут сети ${state.pending}")
            },
            size = 10.sp,
            color = Muted,
            maxLines = 1,
            textAlign = TextAlign.Center,
            lineHeight = 13.sp
        )
        Spacer(Modifier.height(14.dp))
        // Deck selector: opens the deck list (all decks or one deck with its subdecks).
        Column(
            modifier = Modifier
                .width(150.dp)
                .height(42.dp)
                .graphicsLayer {
                    scaleX = deckScale
                    scaleY = deckScale
                }
                .clip(RoundedCornerShape(50))
                .background(if (deckPressed) FillHi else Fill)
                .clickable(
                    interactionSource = deckInteraction,
                    indication = null
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    vm.openDecks()
                }
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            StyledText(
                text = "КОЛОДА",
                size = 7.5.sp,
                color = Muted,
                weight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
                maxLines = 1,
                lineHeight = 9.sp
            )
            Spacer(Modifier.height(1.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StyledText(
                    text = selected?.name ?: state.deckName ?: "Все колоды",
                    size = 11.5.sp,
                    color = Ink,
                    weight = FontWeight.SemiBold,
                    maxLines = 1,
                    lineHeight = 14.sp,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(5.dp))
                Chevron(color = Subtle)
            }
        }
        Spacer(Modifier.height(12.dp))
        val label = when {
            state.queueLoading -> "Загрузка…"
            hasDue -> "Повторять"
            home == null -> if (state.homeLoading) "Загрузка…" else "Обновить"
            else -> "Проверить"
        }
        PillButton(
            text = label,
            onClick = action,
            enabled = !loading,
            modifier = Modifier.width(128.dp),
            height = 42.dp,
            background = if (hasDue) Accent else FillHi,
            foreground = if (hasDue) OnAccent else Ink,
            textSize = 14.sp
        )
    }
        OfflineCornerButton(
            state = state,
            onClick = onOffline,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 20.dp, end = 26.dp)
        )
    }
}

@Composable
private fun HomeStatsPage(state: UiState, vm: AppViewModel, onOffline: () -> Unit) {
    val home = state.home
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = 22.dp, bottom = 34.dp, start = 20.dp, end = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (home == null) {
            Spacer(Modifier.height(26.dp))
            if (state.homeLoading) {
                Spinner(Modifier.size(28.dp))
            } else {
                StyledText(state.error ?: "Нет данных", size = 10.sp, color = Muted, textAlign = TextAlign.Center, maxLines = 2)
                Spacer(Modifier.height(10.dp))
                PillButton("Обновить", onClick = { vm.refresh() }, modifier = Modifier.width(96.dp), height = 40.dp, textSize = 11.5.sp)
            }
            return@Column
        }
        StyledText(
            text = formatDuration(home.timeTodayMs),
            size = 29.sp,
            weight = FontWeight.Bold,
            maxLines = 1,
            textAlign = TextAlign.Center,
            lineHeight = 33.sp,
            letterSpacing = (-0.3).sp
        )
        StyledText(
            text = if (home.timeGoalMs > 0) "время за сегодня · цель ${formatDuration(home.timeGoalMs)}" else "время за сегодня",
            size = 9.sp,
            color = Muted,
            maxLines = 1,
            textAlign = TextAlign.Center,
            lineHeight = 11.sp
        )
        val heat = state.heat
        if (!heat.isNullOrEmpty()) {
            Spacer(Modifier.height(9.dp))
            val today = LocalDate.now()
            val monthSum = remember(heat, today) {
                heat.entries.filter { it.key.year == today.year && it.key.month == today.month }.sumOf { it.value }
            }
            Column(modifier = Modifier.width(109.dp)) {
                StyledText(
                    text = buildString {
                        append(monthTitle(today))
                        if (monthSum > 0) {
                            append(" · ").append(formatCount(monthSum)).append(' ')
                            append(pluralRu(monthSum, "карточка", "карточки", "карточек"))
                        }
                    },
                    size = 9.sp,
                    color = Muted,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    lineHeight = 11.sp,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                MonthHeatmap(days = heat, cell = 13.dp, gap = 3.dp, today = today)
            }
        }
        Spacer(Modifier.height(11.dp))
        Column(Modifier.width(112.dp)) {
            StatRow("Карточки", "${home.doneToday}/${home.goalTarget}")
            StatRow("Серия", "${home.streakCurrent} дн")
            StatRow("Рекорд", "${home.streakBest} дн")
            StatRow("Ждут", formatCount(home.remainingTotal))
        }
        Spacer(Modifier.height(11.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PillButton(
                text = if (state.homeLoading) "…" else "Обновить",
                onClick = { vm.refresh() },
                enabled = !state.homeLoading,
                modifier = Modifier.width(74.dp),
                height = 38.dp,
                background = FillHi,
                foreground = Ink,
                textSize = 10.5.sp,
                horizontalPadding = 4.dp
            )
            PillButton(
                text = "Токен",
                onClick = { vm.openTokenScreen() },
                modifier = Modifier.width(58.dp),
                height = 38.dp,
                background = FillHi,
                foreground = Subtle,
                textSize = 10.5.sp,
                horizontalPadding = 4.dp
            )
        }
        if (!home.goalTitle.isNullOrBlank() || home.goalPercent != null) {
            Spacer(Modifier.height(10.dp))
            GoalBlock(home)
        }
        if (!home.phrase.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            StyledText(
                text = home.phrase,
                size = 9.5.sp,
                color = Muted,
                maxLines = 6,
                textAlign = TextAlign.Center,
                lineHeight = 13.5.sp,
                modifier = Modifier.width(118.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        OfflineStatsBlock(state, onOffline)
    }
}

@Composable
private fun GoalBlock(home: HomeData) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(140.dp)) {
        if (!home.goalTitle.isNullOrBlank()) {
            StyledText(home.goalTitle, size = 10.sp, color = Subtle, maxLines = 1, textAlign = TextAlign.Center)
            Spacer(Modifier.height(5.dp))
        }
        val pct = ((home.goalPercent ?: 0f) / 100f).coerceIn(0f, 1f)
        Box(Modifier.height(5.dp).fillMaxWidth().clip(RoundedCornerShape(50)).background(Track)) {
            if (pct > 0f) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(pct)
                        .clip(RoundedCornerShape(50))
                        .background(Accent)
                )
            }
        }
        if (home.goalPercent != null) {
            Spacer(Modifier.height(4.dp))
            StyledText("освоено ${home.goalPercent.toInt()}%", size = 8.5.sp, color = Muted, maxLines = 1)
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

/** Round button in the top corner of the home page: download arrow, live percent, or a check when saved. */
@Composable
private fun OfflineCornerButton(state: UiState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    val off = state.offline
    val mine = off.deckId == OfflineStore.key(state.deckId)
    val syncing = mine && off.syncing
    val meta = if (mine) off.meta else null
    val frac = if (syncing) offlineProgress(off) else -1f
    Box(
        modifier = modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(Fill)
            .drawBehind {
                if (syncing && frac >= 0f) {
                    val stroke = 2.dp.toPx()
                    drawArc(
                        color = Accent,
                        startAngle = -90f,
                        sweepAngle = 360f * frac,
                        useCenter = false,
                        topLeft = Offset(stroke / 2f, stroke / 2f),
                        size = Size(size.width - stroke, size.height - stroke),
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        when {
            syncing && frac < 0f -> Spinner(Modifier.size(13.dp))
            syncing -> StyledText(
                text = "${(frac * 100).roundToInt()}%",
                size = 7.5.sp,
                weight = FontWeight.Bold,
                color = AccentBright,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
            meta != null -> StyledText("✓", size = 11.sp, color = AccentBright, weight = FontWeight.Bold, maxLines = 1)
            else -> StyledText("↓", size = 12.sp, color = Subtle, weight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/** Line on the stats page: offline deck status and a button that opens the panel. */
@Composable
private fun OfflineStatsBlock(state: UiState, onOpen: () -> Unit) {
    val off = state.offline
    val mine = off.deckId == OfflineStore.key(state.deckId)
    val meta = if (mine) off.meta else null
    val syncing = mine && off.syncing
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(140.dp)) {
        StyledText(
            text = "ОФЛАЙН-КОЛОДА",
            size = 8.sp,
            color = Muted,
            weight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp,
            maxLines = 1
        )
        Spacer(Modifier.height(4.dp))
        StyledText(
            text = when {
                syncing && off.cardsTotal <= 0 -> "карточки: ${formatCount(off.cards)}"
                syncing -> "карточки ${formatCount(off.cards)} / ${formatCount(off.cardsTotal)} · файлы ${formatCount(off.media)} / ${formatCount(off.mediaTotal)}"
                meta != null -> "✓ ${formatCount(meta.cards)} ${pluralRu(meta.cards, "карточка", "карточки", "карточек")} · ${formatMb(meta.bytes)} · ${shortDate(meta.savedAt)}"
                else -> "не сохранена · работает без интернета"
            },
            size = 8.5.sp,
            color = if (meta != null || syncing) Subtle else Muted,
            maxLines = 2,
            textAlign = TextAlign.Center,
            lineHeight = 11.sp
        )
        Spacer(Modifier.height(5.dp))
        PillButton(
            text = if (syncing) "Загрузка…" else if (meta != null) "Офлайн" else "Скачать",
            onClick = onOpen,
            modifier = Modifier.width(78.dp),
            height = 30.dp,
            background = FillHi,
            foreground = Ink,
            textSize = 10.sp,
            horizontalPadding = 4.dp
        )
    }
}

/** Full-screen panel: download the selected deck with live counters, refresh or delete it. */
@Composable
private fun OfflinePanel(state: UiState, vm: AppViewModel, onClose: () -> Unit) {
    BackHandler { onClose() }
    val haptic = LocalHapticFeedback.current
    val off = state.offline
    val key = OfflineStore.key(state.deckId)
    val mine = off.deckId == key
    val meta = if (mine) off.meta else null
    val syncing = mine && off.syncing
    val deckName = state.deckName ?: "Все колоды"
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
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 38.dp, bottom = 14.dp)
                .verticalScroll(rememberScrollState())
                .padding(start = 36.dp, end = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            StyledText(deckName, size = 9.sp, color = Muted, maxLines = 1, textAlign = TextAlign.Center)
            Spacer(Modifier.height(3.dp))
            when {
                syncing -> {
                    StyledText(
                        text = if (off.cardsTotal <= 0) "Список карточек…" else "Загрузка…",
                        size = 12.sp,
                        weight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(8.dp))
                    CounterRow("Карточки", if (off.cardsTotal > 0) "${formatCount(off.cards)} / ${formatCount(off.cardsTotal)}" else formatCount(off.cards))
                    CounterRow("Фото и звук", if (off.mediaTotal > 0) "${formatCount(off.media)} / ${formatCount(off.mediaTotal)}" else "…")
                    Spacer(Modifier.height(7.dp))
                    val frac = offlineProgress(off)
                    Box(Modifier.width(118.dp).height(5.dp).clip(RoundedCornerShape(50)).background(Track)) {
                        if (frac > 0f) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(frac).clip(RoundedCornerShape(50)).background(Accent))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    StyledText("скачано ${formatMb(off.bytes)}", size = 9.sp, color = Muted, maxLines = 1)
                    Spacer(Modifier.height(9.dp))
                    PillButton(
                        text = "Отменить",
                        onClick = { vm.cancelOfflineSync() },
                        modifier = Modifier.width(84.dp),
                        height = 34.dp,
                        background = FillHi,
                        foreground = Ink,
                        textSize = 11.sp
                    )
                }
                meta != null -> {
                    StyledText("✓ Сохранена", size = 12.sp, weight = FontWeight.Bold, color = AccentBright, maxLines = 1)
                    Spacer(Modifier.height(4.dp))
                    CounterRow("Карточки", formatCount(meta.cards))
                    CounterRow("Фото и звук", "${formatCount(meta.media)} ${pluralRu(meta.media, "файл", "файла", "файлов")}")
                    CounterRow("Размер", formatMb(meta.bytes))
                    CounterRow("Обновлено", shortDate(meta.savedAt))
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PillButton(
                            text = "Обновить",
                            onClick = { vm.syncOffline(true) },
                            modifier = Modifier.width(74.dp),
                            height = 30.dp,
                            textSize = 10.5.sp,
                            horizontalPadding = 4.dp
                        )
                        PillButton(
                            text = "Удалить",
                            onClick = { vm.deleteOffline() },
                            modifier = Modifier.width(58.dp),
                            height = 30.dp,
                            background = FillHi,
                            foreground = Bad,
                            textSize = 10.5.sp,
                            horizontalPadding = 4.dp
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    StyledText(
                        text = "«Повторять» работает без интернета; оценки уйдут, когда появится сеть.",
                        size = 7.8.sp,
                        color = Muted,
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        lineHeight = 10.sp,
                        modifier = Modifier.width(150.dp)
                    )
                }
                else -> {
                    StyledText("Колода не сохранена", size = 12.sp, weight = FontWeight.Bold, maxLines = 1)
                    Spacer(Modifier.height(5.dp))
                    StyledText(
                        text = "Скачайте карточки, фото и звук в память часов, чтобы повторять без интернета.",
                        size = 9.sp,
                        color = Muted,
                        maxLines = 4,
                        textAlign = TextAlign.Center,
                        lineHeight = 12.sp,
                        modifier = Modifier.width(122.dp)
                    )
                    Spacer(Modifier.height(9.dp))
                    PillButton(
                        text = "Скачать",
                        onClick = { vm.syncOffline(true) },
                        modifier = Modifier.width(96.dp),
                        height = 36.dp,
                        textSize = 12.sp
                    )
                }
            }
            if (mine && !syncing && off.error != null) {
                Spacer(Modifier.height(6.dp))
                StyledText(off.error, size = 9.sp, color = Bad, maxLines = 2, textAlign = TextAlign.Center)
            }
        }
        StyledText(
            text = "Офлайн-колода",
            size = 10.5.sp,
            weight = FontWeight.Bold,
            color = Ink,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 24.dp)
        )
        RoundIconButton(
            onClick = onClose,
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 40.dp, top = 22.dp)
        ) {
            StyledText("✓", size = 11.sp, color = AccentBright, weight = FontWeight.Bold, maxLines = 1, textAlign = TextAlign.Center)
        }
    }
}

/** Round icon button: the visible circle is [size], the touch area is 10 dp bigger for a finger. */
@Composable
private fun RoundIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .size(size + 10.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Button
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier.size(size).clip(CircleShape).background(Fill),
            contentAlignment = Alignment.Center,
            content = content
        )
    }
}

/** One "label ... value" line of the offline panel. */
@Composable
private fun CounterRow(label: String, value: String) {
    Row(
        modifier = Modifier.width(130.dp).padding(vertical = 1.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        StyledText(label, size = 9.sp, color = Subtle, maxLines = 1)
        StyledText(value, size = 9.sp, color = Ink, weight = FontWeight.SemiBold, maxLines = 1)
    }
}

// ---------------------------------------------------------------- Decks

@Composable
fun DecksScreen(state: UiState, vm: AppViewModel) {
    BackHandler { vm.closeDecks() }
    val haptic = LocalHapticFeedback.current
    val home = state.home
    val done = home?.doneToday ?: 0
    val target = home?.goalTarget ?: 30
    val goal = if (target > 0) (done.toFloat() / target).coerceIn(0f, 1f) else 0f
    val decks = home?.decks.orEmpty()
    val selectedRequester = remember { BringIntoViewRequester() }
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    // The list opens right at the chosen deck (it can sit far down a long list); a little
    // extra scroll lifts it above the bottom fade so the row is fully visible.
    LaunchedEffect(state.deckId, decks.size) {
        if (decks.isNotEmpty()) {
            delay(150)
            runCatching { selectedRequester.bringIntoView() }
            delay(100)
            runCatching { scroll.animateScrollBy(with(density) { 46.dp.toPx() }) }
        }
    }
    Box(Modifier.fillMaxSize().background(Bg)) {
        Column(Modifier.fillMaxSize().padding(top = 62.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 34.dp)
            ) {
                DeckRow(
                    name = "Все колоды",
                    due = state.dueTotal ?: home?.remainingTotal,
                    depth = 0,
                    selected = state.deckId == null,
                    modifier = if (state.deckId == null) Modifier.bringIntoViewRequester(selectedRequester) else Modifier,
                    onClick = { vm.selectDeck(null, null) }
                )
                Spacer(Modifier.height(3.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Faint))
                Spacer(Modifier.height(3.dp))
                if (decks.isEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        if (state.homeLoading || state.deckDueLoading) {
                            Spinner(Modifier.size(24.dp))
                        } else {
                            StyledText("Нет колод", size = 10.sp, color = Muted, maxLines = 1)
                        }
                    }
                } else {
                    decks.forEach { d ->
                        DeckRow(
                            name = d.name,
                            due = state.deckDue[d.id],
                            depth = d.depth,
                            selected = state.deckId == d.id,
                            modifier = if (state.deckId == d.id) Modifier.bringIntoViewRequester(selectedRequester) else Modifier,
                            onClick = { vm.selectDeck(d.id, d.name) }
                        )
                    }
                }
            }
        }
        // Soft fade at the bottom edge: the list scrolls out smoothly instead of being cut by the bezel.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(26.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Bg)))
        )
        StyledText(
            text = "Колоды",
            size = 14.sp,
            weight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 40.dp)
        )
        RoundIconButton(
            onClick = { vm.closeDecks() },
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 31.dp, top = 28.dp),
            size = 28.dp
        ) {
            StyledText("×", size = 15.sp, color = Subtle, weight = FontWeight.SemiBold, maxLines = 1, textAlign = TextAlign.Center)
        }
        BezelProgress(goal, modifier = Modifier.fillMaxSize())
    }
}

/** One deck in the Anki-style tree: indent by depth, due count on the right. */
@Composable
private fun DeckRow(name: String, due: Int?, depth: Int, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) Fill else Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .padding(start = 7.dp + (depth * 10).dp, end = 8.dp, top = 4.5.dp, bottom = 4.5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(4.dp).clip(CircleShape).background(if (selected) Accent else Color.Transparent))
        Spacer(Modifier.width(5.dp))
        StyledText(
            text = name,
            size = 10.5.sp,
            color = if (selected) Ink else if (depth == 0) Subtle else Ink.copy(alpha = 0.88f),
            weight = if (selected || depth == 0) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 2,
            lineHeight = 13.sp,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(6.dp))
        StyledText(
            text = due?.let { formatCount(it) } ?: "…",
            size = 11.sp,
            color = when {
                selected -> AccentBright
                (due ?: 0) > 0 -> Ink
                else -> Muted
            },
            weight = FontWeight.SemiBold,
            maxLines = 1,
            lineHeight = 14.sp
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
                Spinner(Modifier.size(30.dp))
                Spacer(Modifier.height(8.dp))
                StyledText("Загрузка…", size = 10.sp, color = Muted, maxLines = 1)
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
                    // Card photo fills the whole watch face and stays bright: only a light
                    // tone veil and a soft edge vignette. The darkening (same strength as
                    // the old veil) is drawn right behind the text block only.
                    val bg = cardPhoto
                    val photoOn = bg != null && state.review.photoBack
                    val photoDim = if (photoOn) photoAlpha.value else 0f
                    if (photoOn && bg != null) {
                        Box(Modifier.fillMaxSize().graphicsLayer { alpha = photoAlpha.value }) {
                            Image(
                                bitmap = bg,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                Modifier.fillMaxSize().background(
                                    Brush.radialGradient(
                                        0f to Color.Black.copy(alpha = 0.06f),
                                        0.60f to Color.Black.copy(alpha = 0.12f),
                                        1f to Color.Black.copy(alpha = 0.40f)
                                    )
                                )
                            )
                        }
                    }
                    BackContent(card = card, prefs = state.review, dimAlpha = photoDim)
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
            Row(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GradeWord(
                    text = "Снова",
                    color = if (activeDir > 0) Ink else Subtle,
                    emphasized = activeDir > 0,
                    onClick = { vm.grade(1) }
                )
                GradeWord(
                    text = "Знаю",
                    color = if (activeDir < 0) AccentBright else Accent,
                    emphasized = activeDir < 0,
                    onClick = { vm.grade(3) }
                )
            }
        }

        // Top bar: sound (answer side only), progress counter, settings and close buttons.
        val playing = state.audioPlaying != null
        if (state.revealed) {
            val hasSound = sideClip != null
            RoundIconButton(
                onClick = { vm.replayCardAudio() },
                enabled = hasSound,
                modifier = Modifier.align(Alignment.TopStart).padding(start = 40.dp, top = 22.dp)
            ) {
                SpeakerIcon(
                    color = when {
                        playing -> AccentBright
                        hasSound -> Subtle
                        else -> Muted.copy(alpha = 0.3f)
                    },
                    playing = playing,
                    width = 11.dp
                )
            }
        }
        StyledText(
            text = "${state.index + 1}/${state.queue.size}",
            size = 9.sp,
            color = Muted,
            weight = FontWeight.SemiBold,
            maxLines = 1,
            textAlign = TextAlign.Center,
            shadow = Shadow(Color.Black.copy(alpha = 0.9f), Offset(0f, 1f), 5f),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 34.dp)
        )
        // Live gesture hint in the free space ABOVE the counter (never over the furigana):
        // what the watch feels right now and what a gesture just did.
        val hintText = confirm?.second ?: liveGestureText(gesture)
        if (hintText != null) {
            StyledText(
                text = hintText,
                size = 8.5.sp,
                color = if (confirm != null) AccentBright else Accent,
                weight = FontWeight.Bold,
                maxLines = 1,
                textAlign = TextAlign.Center,
                lineHeight = 11.sp,
                shadow = Shadow(Color.Black.copy(alpha = 0.95f), Offset(0f, 1f), 5f),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp)
            )
        }
        RoundIconButton(
            onClick = { vm.stopAudio(); showSettings = true },
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 66.dp, top = 22.dp)
        ) {
            GearIcon(color = Subtle, width = 11.5.dp)
        }
        RoundIconButton(
            onClick = { vm.closeReview() },
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 40.dp, top = 22.dp)
        ) {
            StyledText("×", size = 12.5.sp, color = Subtle, weight = FontWeight.SemiBold, maxLines = 1, textAlign = TextAlign.Center)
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
// The card is laid out as blocks with base sizes at scale 1. For every candidate
// scale the text is really measured and the widest box that still fits the round
// screen is found (content is centred, so its corners must stay inside the circle).
// Short cards get big type, long ones shrink down to the readable minimum; only
// very long answers need scrolling.

private const val CircleRadiusDp = 95.5f
private const val CardMaxHeightDp = 108f
private const val CardMaxWidthDp = 184f
private const val CardMinWidthDp = 128f
private const val CardScrollWidthDp = 154f

private data class FitResult(val scale: Float, val widthPx: Int)

private data class FitBlock(
    val text: AnnotatedString,
    val size: Float,
    val weight: FontWeight = FontWeight.Normal,
    val color: Color = Ink,
    val lineFactor: Float = 1.3f,
    val gap: Float = 0f,
    val tracking: Float = 0f
)

private fun measureHeightPx(
    measurer: TextMeasurer,
    blocks: List<FitBlock>,
    scale: Float,
    widthPx: Int,
    density: Density
): Int {
    var total = 0f
    blocks.forEachIndexed { i, b ->
        if (i > 0) total += with(density) { (b.gap * scale).dp.roundToPx() }
        val style = TextStyle(
            color = b.color,
            fontSize = (b.size * scale).sp,
            fontWeight = b.weight,
            lineHeight = (b.size * scale * b.lineFactor).sp,
            letterSpacing = (b.tracking * scale).sp,
            textAlign = TextAlign.Center,
            fontFamily = Inter
        )
        val res = measurer.measure(
            text = b.text,
            style = style,
            overflow = TextOverflow.Clip,
            softWrap = true,
            constraints = Constraints(maxWidth = widthPx)
        )
        total += res.size.height
    }
    return total.toInt()
}

/** Widest box (px) for this scale whose corners stay inside the watch circle, or null. */
private fun fitWidthPx(
    measurer: TextMeasurer,
    blocks: List<FitBlock>,
    scale: Float,
    density: Density
): Int? {
    val radiusPx = with(density) { CircleRadiusDp.dp.toPx() }
    val maxHeightPx = with(density) { CardMaxHeightDp.dp.roundToPx() }
    val minWidthPx = with(density) { CardMinWidthDp.dp.roundToPx() }
    var w = with(density) { CardMaxWidthDp.dp.roundToPx() }
    repeat(8) {
        val h = measureHeightPx(measurer, blocks, scale, w, density)
        if (h > maxHeightPx) return null
        val half = h / 2f
        val allowed = 2f * sqrt((radiusPx * radiusPx - half * half).coerceAtLeast(0f))
        if (allowed >= w) return w
        w = floor(allowed).toInt() - 1
        if (w < minWidthPx) return null
    }
    return null
}

private fun fitCard(
    measurer: TextMeasurer,
    blocks: List<FitBlock>,
    density: Density,
    start: Float,
    min: Float,
    step: Float
): FitResult {
    var s = start
    while (true) {
        val w = fitWidthPx(measurer, blocks, s, density)
        if (w != null) return FitResult(s, w)
        if (s <= min + 0.0001f) {
            return FitResult(min, with(density) { CardScrollWidthDp.dp.roundToPx() })
        }
        s = (s - step).coerceAtLeast(min)
    }
}

@Composable
private fun FitColumn(blocks: List<FitBlock>, scale: Float, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        blocks.forEachIndexed { i, b ->
            // key(b): a weight-only change (bold on/off) must rebuild the text node,
            // otherwise the old glyphs stay on screen until the next scroll or flip.
            key(b) {
                if (i > 0) Spacer(Modifier.height((b.gap * scale).dp))
                StyledAnnotated(
                    text = b.text,
                    size = (b.size * scale).sp,
                    weight = b.weight,
                    color = b.color,
                    textAlign = TextAlign.Center,
                    lineHeight = (b.size * scale * b.lineFactor).sp,
                    letterSpacing = (b.tracking * scale).sp
                )
            }
        }
    }
}

private fun frontBlocks(card: Card, prefs: ReviewPrefs): List<FitBlock> {
    val out = ArrayList<FitBlock>()
    out.add(FitBlock(AnnotatedString(card.front), 30f, weight = FontWeight.Bold, color = Ink, lineFactor = 1.12f, tracking = -0.5f))
    val reading = card.reading?.trim().orEmpty()
    if (card.kind == "grammar" && reading.isNotEmpty() && reading != card.front) {
        out.add(FitBlock(AnnotatedString(reading), 10.5f, color = Subtle, lineFactor = 1.3f, gap = 2.5f))
    }
    return if (prefs.bold) out.map { it.copy(weight = FontWeight.Bold) } else out
}

/**
 * Answer blocks in reading order, one column that always fits the round screen: 
 *  1) the word (furigana above it) — the biggest, bright;
 *  2) the Japanese context (example sentence) — right under the word, still large;
 *  3) at the bottom — the dictionary entry (translation), the example translation and the note:
 *     smaller type and calmer colour, the same scale as the rest (the whole card auto-fits).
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
        if (prefs.showExample && !card.example.isNullOrBlank()) {
            out.add(FitBlock(AnnotatedString(card.example), 10.5f, color = Ink.copy(alpha = 0.86f), lineFactor = 1.32f, gap = 5f))
        }
        if (prefs.showExampleRu && !card.exampleRu.isNullOrBlank()) {
            out.add(FitBlock(AnnotatedString(card.exampleRu), 9.5f, color = Muted, lineFactor = 1.32f, gap = 2f))
        }
    } else {
        // 1. Furigana: the reading sits right above the word, like in real Japanese text.
        if (showReading && prefs.furiganaTop) {
            out.add(FitBlock(AnnotatedString(reading), 11.5f, weight = FontWeight.SemiBold, color = AccentBright, lineFactor = 1.1f))
            out.add(FitBlock(AnnotatedString(card.front), 19f, weight = FontWeight.Bold, color = Ink, lineFactor = 1.1f, tracking = -0.3f, gap = 0.5f))
        } else {
            out.add(FitBlock(AnnotatedString(card.front), 19f, weight = FontWeight.Bold, color = Ink, lineFactor = 1.1f, tracking = -0.3f))
            if (showReading) {
                out.add(FitBlock(AnnotatedString(reading), 11f, weight = FontWeight.SemiBold, color = AccentBright, lineFactor = 1.15f, gap = 1.5f))
            }
        }
        // 2. Japanese context.
        if (prefs.showExample && !card.example.isNullOrBlank()) {
            out.add(FitBlock(AnnotatedString(card.example), 11.5f, color = Ink.copy(alpha = 0.95f), lineFactor = 1.32f, gap = 5f))
        }
        // 3. Dictionary entry and translations at the bottom: smaller and quieter.
        if (prefs.showMeaning && card.meaning.isNotBlank()) {
            out.add(FitBlock(AnnotatedString(card.meaning), 9.4f, color = Ink.copy(alpha = 0.88f), lineFactor = 1.3f, gap = 5f))
        }
        if (prefs.showExampleRu && !card.exampleRu.isNullOrBlank()) {
            out.add(FitBlock(AnnotatedString(card.exampleRu), 8.6f, color = Subtle, lineFactor = 1.32f, gap = 2.5f))
        }
        if (prefs.showNote && !card.note.isNullOrBlank()) {
            out.add(FitBlock(AnnotatedString(card.note), 8.2f, color = Muted, lineFactor = 1.3f, gap = 2.5f))
        }
    }
    if (out.isEmpty()) {
        out.add(FitBlock(AnnotatedString(card.front), 19f, weight = FontWeight.Bold, color = Ink, lineFactor = 1.1f))
    }
    return if (prefs.bold) out.map { it.copy(weight = FontWeight.Bold) } else out
}

@Composable
private fun FrontContent(card: Card, prefs: ReviewPrefs, haptic: HapticFeedback, onReveal: () -> Unit) {
    val blocks = remember(card.key, card.front, card.reading, card.kind, prefs) { frontBlocks(card, prefs) }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val fit = remember(blocks, density, prefs.textScale) {
        val auto = fitCard(measurer, blocks, density, start = 1.55f, min = 0.30f, step = 0.05f)
        // Font setting: 100% is the auto-fit size. Bigger is tried, but the front always stays
        // whole inside the circle; smaller simply makes the text smaller.
        if (prefs.textScale == 1f) auto
        else fitCard(measurer, blocks, density, start = auto.scale * prefs.textScale, min = auto.scale * 0.4f, step = 0.05f)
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
            }
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            FitColumn(blocks, fit.scale, Modifier.width(with(density) { fit.widthPx.toDp() }))
        }
        Box(modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp)) {
            PillButton(
                text = "Показать ответ",
                onClick = onReveal,
                modifier = Modifier.width(98.dp),
                height = 26.dp,
                background = Ink,
                foreground = Bg,
                textSize = 10.5.sp,
                horizontalPadding = 4.dp
            )
        }
    }
}

/** Largest scale in [start..min] (step [step]) at which the blocks fit the circle, or null. */
private fun tryFit(
    measurer: TextMeasurer,
    blocks: List<FitBlock>,
    density: Density,
    start: Float,
    min: Float,
    step: Float
): FitResult? {
    var s = start
    while (true) {
        val w = fitWidthPx(measurer, blocks, s, density)
        if (w != null) return FitResult(s, w)
        if (s <= min + 0.0001f) return null
        s = (s - step).coerceAtLeast(min)
    }
}

/** One screen of the answer: blocks, their fitted scale and width; scroll = last resort. */
private data class BackPage(
    val blocks: List<FitBlock>,
    val scale: Float,
    val widthPx: Int,
    val scroll: Boolean
)

private const val BackMaxScale = 1.20f   // start scale: short cards get bigger text (× font setting)
private const val BackMinScale = 0.88f   // smallest scale that still reads like a normal card

/**
 * The answer is always shown at a normal, readable size: the full column
 * (word → Japanese context → dictionary entry) is measured and the largest scale at
 * which it fits the round screen is chosen, but never below [BackMinScale] (word ≈ 17 sp,
 * dictionary ≈ 8 sp). If the answer does not fit even at that size, it keeps that size
 * and simply scrolls down with a finger — no tiny text, no pages.
 */
@Composable
private fun BackContent(card: Card, prefs: ReviewPrefs, dimAlpha: Float = 0f) {
    val blocks = remember(card.key, card.kind, card.front, card.reading, card.meaning, card.note, card.example, card.exampleRu, prefs) {
        backBlocks(card, prefs)
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val page = remember(blocks, density, prefs.textScale) {
        val start = maxOf(BackMaxScale * prefs.textScale, BackMinScale)
        val fit = tryFit(measurer, blocks, density, start, BackMinScale, 0.03f)
        if (fit != null) {
            BackPage(blocks, fit.scale, fit.widthPx, scroll = false)
        } else {
            BackPage(blocks, BackMinScale, with(density) { CardScrollWidthDp.dp.roundToPx() }, scroll = true)
        }
    }
    val screenHdp = LocalConfiguration.current.screenHeightDp.dp
    val viewportHdp = screenHdp - 50.dp - 16.dp
    // key(card.key): every card starts at the top of its own scroll, not where the last one was.
    key(card.key) {
        BackPageView(page, measurer, density, screenHdp, viewportHdp, dimAlpha)
    }
}

/** One page of the answer, centred on the screen (the same geometry as the one-page card). */
@Composable
private fun BackPageView(page: BackPage, measurer: TextMeasurer, density: Density, screenHdp: Dp, viewportHdp: Dp, dimAlpha: Float = 0f) {
    val scroll = rememberScrollState()
    // «Снова»/«Знаю» stand on a transparent field with a shadow, so the answer may go
    // down behind them: the area ends near the bottom edge. When the text fits,
    // a bottom spacer keeps it centred where the circle fit expects it (screen centre).
    val contentHdp = with(density) { measureHeightPx(measurer, page.blocks, page.scale, page.widthPx, density).toDp() }
    val spacerDp = if (contentHdp <= viewportHdp) {
        val viewportCenter = 50.dp + viewportHdp / 2
        ((viewportCenter - screenHdp / 2) * 2).coerceAtLeast(0.dp)
    } else 0.dp
    // The soft dark cloud right behind the text block when the card photo is the
    // background: the text stays as readable as under the old veil, while the photo
    // outside the text area stays bright. It is an ellipse hugging the text block
    // (semi-axes = block half-size + pad, ×1.3 so the block corners sit at 0.77 of
    // the radius): dark and even up to 0.77, then it fades out to the photo.
    val dimMod = if (dimAlpha > 0f) {
        Modifier.drawBehind {
            val cx = size.width / 2f
            val cy = size.height / 2f - spacerDp.toPx() / 2f
            // A scrolling answer fills the screen: the dark cloud covers the visible area only.
            val blobH = if (page.scroll) viewportHdp else contentHdp
            val rx = (page.widthPx / 2f + 14.dp.toPx()) * 1.3f
            val ry = (blobH.toPx() / 2f + 14.dp.toPx()) * 1.3f
            withTransform({
                translate(cx, cy)
                scale(rx, ry, pivot = Offset.Zero)
            }) {
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to Color.Black.copy(alpha = 0.88f * dimAlpha),
                        0.77f to Color.Black.copy(alpha = 0.84f * dimAlpha),
                        1f to Color.Transparent,
                        center = Offset.Zero,
                        radius = 1f
                    ),
                    radius = 1f,
                    center = Offset.Zero
                )
            }
        }
    } else Modifier
    Box(Modifier.fillMaxSize().padding(top = 50.dp, bottom = 16.dp).then(dimMod)) {
        Column(
            modifier = Modifier.fillMaxSize().then(if (page.scroll) Modifier.verticalScroll(scroll) else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            FitColumn(page.blocks, page.scale, Modifier.width(with(density) { page.widthPx.toDp() }))
            // A long answer keeps the normal size and scrolls: the extra bottom space lets
            // the last line move up above the «Снова»/«Знаю» words. A fitting answer just
            // keeps the bottom spacer that centres it where the circle fit expects it.
            if (page.scroll) Spacer(Modifier.height(40.dp)) else if (spacerDp > 0.dp) Spacer(Modifier.height(spacerDp))
        }
        // Fade the cut edge while the long answer can still be scrolled up or down.
        if (page.scroll && scroll.maxValue > 0) {
            if (scroll.value > 0) {
                Box(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().height(16.dp)
                        .background(Brush.verticalGradient(listOf(Bg, Color.Transparent)))
                )
            }
            if (scroll.value < scroll.maxValue) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(18.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Bg)))
                )
            }
        }
    }
}

/** «Снова» / «Знаю»: only the word is drawn — no plate, no rectangle. Under the word there
 *  is a soft round dark cloud (fully transparent at its edge), so the answer text behind is
 *  dimmed only right under the word and stays visible all around. The touch area is much
 *  bigger than the word (86 × 44 dp), easy to hit with the thumb of the same hand. */
@Composable
private fun GradeWord(
    text: String,
    color: Color,
    emphasized: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .width(86.dp)
            .height(44.dp)
            .drawBehind {
                val core = if (emphasized) 0.92f else 0.72f
                drawRect(
                    brush = Brush.radialGradient(
                        0f to Color.Black.copy(alpha = core),
                        0.45f to Color.Black.copy(alpha = core * 0.6f),
                        1f to Color.Transparent,
                        center = center,
                        radius = size.width * 0.5f
                    )
                )
            }
            .clip(RoundedCornerShape(50))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        StyledText(
            text = text,
            size = 10.5.sp,
            weight = FontWeight.Bold,
            color = color,
            maxLines = 1,
            textAlign = TextAlign.Center,
            lineHeight = 13.sp,
            shadow = Shadow(
                color = Color.Black.copy(alpha = if (emphasized) 0.95f else 0.85f),
                offset = Offset(0f, 1.5f),
                blurRadius = if (emphasized) 8f else 5f
            )
        )
    }
}

// ---------------------------------------------------------------- Review settings

/** Review-time settings: font size and bold, furigana, and which answer blocks to show. */
@Composable
private fun ReviewSettingsPanel(prefs: ReviewPrefs, gesture: GestureStatus, onChange: (ReviewPrefs) -> Unit, onClose: () -> Unit) {
    val haptic = LocalHapticFeedback.current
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
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 46.dp, bottom = 36.dp)
                .verticalScroll(rememberScrollState())
                .padding(start = 34.dp, end = 34.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StyledText("Шрифт", size = 10.sp, color = Subtle, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StepButton("−", enabled = prefs.textScale > 0.801f) {
                        onChange(prefs.copy(textScale = prefs.textScale - 0.05f))
                    }
                    StyledText(
                        text = "${(prefs.textScale * 100).roundToInt()}%",
                        size = 9.5.sp,
                        weight = FontWeight.Bold,
                        color = Ink,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.width(32.dp)
                    )
                    StepButton("+", enabled = prefs.textScale < 1.499f) {
                        onChange(prefs.copy(textScale = prefs.textScale + 0.05f))
                    }
                }
            }
            ToggleRow("Жирный шрифт", prefs.bold) { onChange(prefs.copy(bold = it)) }
            ToggleRow("Фуригана сверху", prefs.furiganaTop) { onChange(prefs.copy(furiganaTop = it)) }
            ToggleRow("Жесты запястья", prefs.gestures) { onChange(prefs.copy(gestures = it)) }
            // Live test line: move your wrist right here and watch what the detector sees.
            val test = panelGestureText(gesture)
            StyledText(
                text = test ?: "Тряхни или мотни кистью",
                size = 9.sp,
                weight = FontWeight.SemiBold,
                color = when {
                    gesture.fired.isNotEmpty() -> AccentBright
                    test != null -> Accent
                    else -> Muted
                },
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 1.dp, bottom = 3.dp)
            )
            Spacer(Modifier.height(3.dp))
            StyledText(
                text = "ОБРАТНАЯ СТОРОНА",
                size = 8.sp,
                color = Muted,
                weight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
                maxLines = 1,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)
            )
            ToggleRow("Фуригана", prefs.showReading) { onChange(prefs.copy(showReading = it)) }
            ToggleRow("Перевод", prefs.showMeaning) { onChange(prefs.copy(showMeaning = it)) }
            ToggleRow("Заметка", prefs.showNote) { onChange(prefs.copy(showNote = it)) }
            ToggleRow("Пример", prefs.showExample) { onChange(prefs.copy(showExample = it)) }
            ToggleRow("Перевод примера", prefs.showExampleRu) { onChange(prefs.copy(showExampleRu = it)) }
            ToggleRow("Фото фоном", prefs.photoBack) { onChange(prefs.copy(photoBack = it)) }
        }
        StyledText(
            text = "Настройки",
            size = 10.5.sp,
            weight = FontWeight.Bold,
            color = Ink,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 24.dp)
        )
        RoundIconButton(
            onClick = onClose,
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 40.dp, top = 22.dp)
        ) {
            StyledText("✓", size = 11.sp, color = AccentBright, weight = FontWeight.Bold, maxLines = 1, textAlign = TextAlign.Center)
        }
    }
}

/** One settings line: label on the left, small switch on the right; the whole row is tappable. */
@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .clip(RoundedCornerShape(50))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onChange(!checked)
            }
            .padding(horizontal = 4.dp, vertical = 3.6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        StyledText(label, size = 10.sp, color = if (checked) Ink else Muted, maxLines = 1, lineHeight = 12.sp)
        Box(
            modifier = Modifier
                .size(width = 26.dp, height = 14.dp)
                .clip(RoundedCornerShape(50))
                .background(if (checked) Accent else FillHi),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(
                Modifier
                    .padding(horizontal = 2.dp)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (checked) OnAccent else Subtle)
            )
        }
    }
}

/** Small round −/+ button for the font size. */
@Composable
private fun StepButton(glyph: String, enabled: Boolean, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(Fill)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        StyledText(
            text = glyph,
            size = 12.sp,
            weight = FontWeight.Bold,
            color = if (enabled) Ink else Muted.copy(alpha = 0.3f),
            maxLines = 1,
            textAlign = TextAlign.Center
        )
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
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            RingProgress(progress = 1f, modifier = Modifier.size(58.dp), stroke = 5.dp, color = Accent) {
                StyledText("✓", size = 24.sp, color = AccentBright, weight = FontWeight.Bold, maxLines = 1, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(7.dp))
            StyledText(
                text = if (hasMore) "Порция готова" else "На сегодня всё",
                size = 17.sp,
                weight = FontWeight.Bold,
                maxLines = 2,
                textAlign = TextAlign.Center,
                letterSpacing = (-0.2).sp
            )
            Spacer(Modifier.height(2.dp))
            StyledText(
                text = "${state.answered} ${pluralRu(state.answered, "карточка", "карточки", "карточек")} за сессию",
                size = 10.sp,
                color = Muted,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(9.dp))
            if (hasMore) {
                PillButton(
                    text = if (state.queueLoading) "Загрузка…" else "Продолжить",
                    sub = "ещё ${formatCount(left)} ${pluralRu(left, "ждёт", "ждут", "ждут")}",
                    onClick = { vm.startReview() },
                    enabled = !state.queueLoading,
                    modifier = Modifier.width(132.dp),
                    height = 42.dp,
                    textSize = 13.sp,
                    subSize = 8.5.sp
                )
                Spacer(Modifier.height(1.dp))
                TextLink("На главную", onClick = { vm.backToHome() }, color = Muted, textSize = 11.sp)
            } else {
                PillButton(
                    text = "На главную",
                    onClick = { vm.backToHome() },
                    modifier = Modifier.width(132.dp),
                    height = 42.dp,
                    textSize = 13.sp
                )
            }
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
            modifier = Modifier.fillMaxSize().padding(start = 28.dp, end = 28.dp, top = 16.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            StyledText("波乗り", size = 27.sp, color = Accent, weight = FontWeight.Bold, letterSpacing = 1.sp, maxLines = 1, lineHeight = 31.sp)
            Spacer(Modifier.height(2.dp))
            StyledText("Наминори на часах", size = 10.sp, color = Ink, weight = FontWeight.SemiBold, maxLines = 1, textAlign = TextAlign.Center)
            Spacer(Modifier.height(7.dp))
            StyledText(
                text = if (hasToken) "Токен сохранён. Введите новый, чтобы заменить." else "Введите API-токен из настроек Naminori → «API-токены»",
                size = 9.sp,
                color = Muted,
                maxLines = 4,
                textAlign = TextAlign.Center,
                lineHeight = 12.sp
            )
            Spacer(Modifier.height(9.dp))
            PillButton(
                text = "Ввести токен",
                onClick = { openInput() },
                modifier = Modifier.width(124.dp),
                height = 40.dp,
                textSize = 12.sp
            )
            val shownError = error ?: localError
            if (!shownError.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                StyledText(shownError, size = 8.5.sp, color = Bad, maxLines = 2, textAlign = TextAlign.Center, lineHeight = 11.sp)
            }
            if (hasToken) {
                Spacer(Modifier.height(1.dp))
                TextLink("Отмена", onClick = onCancel, color = Muted, textSize = 11.sp)
            }
        }
        BezelProgress(0f, modifier = Modifier.fillMaxSize())
    }
}

// ---------------------------------------------------------------- Loading

@Composable
fun LoadingScreen() {
    Box(Modifier.fillMaxSize().background(Bg), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            StyledText("波乗り", size = 28.sp, color = Accent, weight = FontWeight.Bold, letterSpacing = 1.sp, maxLines = 1, lineHeight = 32.sp)
            Spacer(Modifier.height(10.dp))
            Spinner(Modifier.size(26.dp))
        }
        BezelProgress(0f, modifier = Modifier.fillMaxSize())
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
