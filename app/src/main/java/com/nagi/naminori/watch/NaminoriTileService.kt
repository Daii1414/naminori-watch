package com.nagi.naminori.watch

import android.content.ComponentName
import android.content.Context
import androidx.concurrent.futures.ResolvableFuture
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.DimensionBuilders.wrap
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.LayoutElementBuilders.Box
import androidx.wear.protolayout.LayoutElementBuilders.Column
import androidx.wear.protolayout.LayoutElementBuilders.FontStyle
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.LayoutElementBuilders.Spacer
import androidx.wear.protolayout.LayoutElementBuilders.Text
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Watch tile "Наминори": the number of cards due for the selected deck and one button.
 * A tap anywhere opens the app and starts the review at once (MainActivity.EXTRA_QUICK_REVIEW).
 *
 * The tile is drawn from the snapshot saved by the app (Store.setTile), so it shows
 * at once and works offline. In the background the snapshot is refreshed from
 * `/api/v1/due`; when the number or the deck changed, the tile asks to be redrawn.
 */
class NaminoriTileService : TileService() {
    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        val ctx = applicationContext
        val tile = buildTile(ctx)
        io.execute { refresh(ctx) }
        return ResolvableFuture.create<TileBuilders.Tile>().apply { set(tile) }
    }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        ResolvableFuture.create<ResourceBuilders.Resources>().apply {
            set(ResourceBuilders.Resources.Builder().setVersion(RESOURCES).build())
        }

    private fun refresh(ctx: Context) {
        val token = Store.getToken(ctx)
        if (token.isBlank()) return
        val deckId = Store.getDeckId(ctx)
        try {
            val due = NaminoriApi.fetchDue(token, deckId)
            val label = if (deckId == null) ALL_DECKS else (Store.getDeckName(ctx) ?: "")
            if (Store.setTile(ctx, due, label)) requestUpdate(ctx)
        } catch (_: Exception) {
            // Keep the last snapshot: the tile still works offline.
        }
    }

    private fun buildTile(ctx: Context): TileBuilders.Tile {
        val hasToken = Store.getToken(ctx).isNotBlank()
        val snap = Store.getTile(ctx)
        val layout = when {
            !hasToken -> tile(ctx, null, "Введите токен в приложении", null, "Открыть", quick = false)
            snap == null || snap.due == null -> tile(ctx, "Наминори", null, snap?.label?.takeIf { it != ALL_DECKS }, "Повторять", quick = true)
            snap.due <= 0 -> tile(ctx, "0", "на сегодня всё готово", snap.label.takeIf { it.isNotBlank() }, "Открыть", quick = false)
            else -> tile(ctx, formatCount(snap.due), "к повторению", snap.label.takeIf { it.isNotBlank() }, "Повторять", quick = true)
        }
        return TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES)
            .setFreshnessIntervalMillis(FRESH_MS)
            .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout))
            .build()
    }

    /** Tile layout in the app style: black background, big white number, orange pill button. */
    private fun tile(
        ctx: Context,
        title: String?,
        caption: String?,
        label: String?,
        button: String,
        quick: Boolean
    ): LayoutElement {
        val big = title ?: "Наминори"
        val numeric = title != null && title.all { it.isDigit() || it == ' ' }
        val extras: Map<String, ActionBuilders.AndroidExtra> =
            if (quick) mapOf(MainActivity.EXTRA_QUICK_REVIEW to ActionBuilders.booleanExtra(true)) else emptyMap()
        val action = ActionBuilders.launchAction(ComponentName(ctx, MainActivity::class.java), extras)

        val col = Column.Builder()
            .setWidth(wrap())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(text(big, if (numeric) 42f else 26f, INK, bold = true))
        if (!caption.isNullOrBlank()) {
            col.addContent(gap(1f))
            col.addContent(text(caption, 11.5f, MUTED))
        }
        if (!label.isNullOrBlank()) {
            col.addContent(gap(4f))
            col.addContent(text(label, 10.5f, SUBTLE))
        }
        col.addContent(gap(9f))
        col.addContent(
            Box.Builder()
                .setModifiers(
                    ModifiersBuilders.Modifiers.Builder()
                        .setBackground(
                            ModifiersBuilders.Background.Builder()
                                .setColor(argb(ACCENT))
                                .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(40f)).build())
                                .build()
                        )
                        .setPadding(
                            ModifiersBuilders.Padding.Builder()
                                .setStart(dp(20f))
                                .setEnd(dp(20f))
                                .setTop(dp(7f))
                                .setBottom(dp(7f))
                                .build()
                        )
                        .build()
                )
                .addContent(text(button, 14.5f, ON_ACCENT, bold = true))
                .build()
        )

        return Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(ModifiersBuilders.Background.Builder().setColor(argb(BG)).build())
                    .setPadding(
                        ModifiersBuilders.Padding.Builder()
                            .setStart(dp(12f))
                            .setEnd(dp(12f))
                            .setTop(dp(12f))
                            .setBottom(dp(12f))
                            .build()
                    )
                    .setClickable(
                        ModifiersBuilders.Clickable.Builder()
                            .setId("open")
                            .setOnClick(action)
                            .setMinimumClickableHeight(dp(48f))
                            .setMinimumClickableWidth(dp(48f))
                            .build()
                    )
                    .build()
            )
            .addContent(col.build())
            .build()
    }

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false, maxLines: Int = 1): Text =
        Text.Builder()
            .setText(s)
            .setFontStyle(
                FontStyle.Builder()
                    .setSize(sp(size))
                    .setWeight(if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL)
                    .setColor(argb(color))
                    .build()
            )
            .setMaxLines(maxLines)
            .setOverflow(LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE_END)
            .setMultilineAlignment(LayoutElementBuilders.TEXT_ALIGN_CENTER)
            .build()

    private fun gap(h: Float): Spacer = Spacer.Builder().setHeight(dp(h)).build()

    companion object {
        private const val RESOURCES = "1"
        private const val FRESH_MS = 30 * 60 * 1000L
        private const val ALL_DECKS = "Все колоды"

        private val io: ExecutorService = Executors.newSingleThreadExecutor()

        private val BG = 0xFF000000.toInt()
        private val INK = 0xFFFFFFFF.toInt()
        private val MUTED = 0x8CFFFFFF.toInt()
        private val SUBTLE = 0xADFFFFFF.toInt()
        private val ACCENT = 0xFFF08A2C.toInt()
        private val ON_ACCENT = 0xFF140A03.toInt()

        /** Ask the system to redraw the tile (after the due count or the selected deck changed). */
        fun requestUpdate(context: Context) {
            try {
                TileService.getUpdater(context).requestUpdate(NaminoriTileService::class.java)
            } catch (_: Exception) {
            }
        }
    }
}
