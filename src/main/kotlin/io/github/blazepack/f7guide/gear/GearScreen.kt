package io.github.blazepack.f7guide.gear

import io.github.blazepack.f7guide.F7GuideMod
import io.github.blazepack.f7guide.core.DungeonClass
import io.github.blazepack.f7guide.core.gear.CheckResult
import io.github.blazepack.f7guide.core.gear.CheckType
import io.github.blazepack.f7guide.core.gear.EntryKind
import io.github.blazepack.f7guide.core.gear.EntryResult
import io.github.blazepack.f7guide.core.gear.GearEvaluator
import io.github.blazepack.f7guide.core.gear.GearReport
import io.github.blazepack.f7guide.core.gear.GearSheet
import io.github.blazepack.f7guide.core.gear.GemQuality
import io.github.blazepack.f7guide.core.gear.SheetLoader
import io.github.blazepack.f7guide.core.gear.Tier
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The M7 gear checker: pick a class on the left (star one as your favorite, it opens first), and
 * see what that class needs, with what you have ticked off. Open with `/f7guide gear`.
 *
 * Styled after SkyBlock's own tooltips (deep navy, light frame) so it reads like part of the game.
 */
class GearScreen(private var viewing: DungeonClass) : Screen(Component.literal("M7 Gear Check")) {

    companion object {
        fun open(clazz: DungeonClass?) {
            F7GuideMod.mc.setScreenAndShow(GearScreen(clazz ?: favorite() ?: DungeonClass.HEALER))
        }

        fun favorite(): DungeonClass? =
            F7GuideMod.config.favoriteClass?.let { DungeonClass.parse(it) }?.takeIf { it in GearSheets.classes }

        // Palette
        private const val BG = 0xF00B1220.toInt()
        private const val PANEL = 0xFF101A2C.toInt()
        private const val CARD = 0xFF16233A.toInt()
        private const val CARD_HOVER = 0xFF1D2D4A.toInt()
        private const val FRAME = 0xFF5D6F94.toInt()
        private const val FRAME_DIM = 0xFF2A3956.toInt()
        private const val WHITE = 0xFFFFFFFF.toInt()
        private const val TEXT = 0xFFDDE3F0.toInt()
        private const val DIM = 0xFF8792AB.toInt()
        private const val FAINT = 0xFF56607A.toInt()
        private const val GREEN = 0xFF55FF55.toInt()
        private const val YELLOW = 0xFFFFFF55.toInt()
        private const val RED = 0xFFFF5555.toInt()
        private const val GOLD = 0xFFFFAA00.toInt()

        private const val RAIL = 104
        private const val ROW_GAP = 4

        private fun accent(c: DungeonClass): Int = when (c) {
            DungeonClass.HEALER -> 0xFFFF7FD4.toInt()
            DungeonClass.MAGE -> 0xFF5FD7FF.toInt()
            DungeonClass.BERSERK -> 0xFFFF6B5F.toInt()
            DungeonClass.ARCHER -> 0xFF7DFF6B.toInt()
            DungeonClass.TANK -> 0xFFC8C8D8.toInt()
            DungeonClass.UNKNOWN -> FRAME
        }

        private fun classIcon(c: DungeonClass): ItemStack = ItemStack(
            when (c) {
                DungeonClass.HEALER -> Items.GOLDEN_APPLE
                DungeonClass.MAGE -> Items.BLAZE_ROD
                DungeonClass.BERSERK -> Items.IRON_SWORD
                DungeonClass.ARCHER -> Items.BOW
                DungeonClass.TANK -> Items.IRON_CHESTPLATE
                DungeonClass.UNKNOWN -> Items.PAPER
            },
        )

        private fun short(t: Tier) = when (t) {
            Tier.STARTER -> "Starter"
            Tier.MAJOR -> "Major"
            Tier.MINOR -> "Minor"
            Tier.MAX -> "Max dmg"
            Tier.EXORBITANT -> "Exorbitant"
        }

        private fun nice(c: DungeonClass) = c.name.lowercase().replaceFirstChar { it.uppercase() }

        private fun dim(color: Int, alpha: Int): Int = (alpha shl 24) or (color and 0xFFFFFF)
    }

    private enum class Tab(val label: String) { GEAR("Gear"), LOADOUTS("Loadouts"), PET_RULES("Pet Rules") }

    private class Hit(val x1: Int, val y1: Int, val x2: Int, val y2: Int, val action: () -> Unit) {
        fun contains(x: Double, y: Double) = x >= x1 && x < x2 && y >= y1 && y < y2
    }

    private class Chip(val text: String, val color: Int, val met: Boolean, val tip: List<String>, val warn: Boolean = false)

    private var tab = Tab.GEAR
    private var tierFilter: Tier? = null
    private var missingOnly = false
    private var scroll = 0.0
    private var scrollTarget = 0.0
    private var contentHeight = 0
    private var viewHeight = 0
    private val opened = System.currentTimeMillis()

    private var report: GearReport? = null
    private var reportKey = ""

    private val hits = mutableListOf<Hit>()

    /** The scrolling area this frame; rows outside it are hidden and must not react to the mouse. */
    private var clipTop = 0
    private var clipBottom = 0
    private var tip: List<String>? = null
    private val icons = HashMap<String, ItemStack>()

    override fun isPauseScreen() = false

    // ---------------------------------------------------------------- data

    private fun sheet(): GearSheet? = GearSheets[viewing]

    private fun currentReport(): GearReport? {
        val sheet = sheet() ?: return null
        val key = "${viewing}:${ItemScanner.revision}:${F7GuideMod.config.gearTicks.hashCode()}:${System.identityHashCode(sheet)}"
        if (key != reportKey) {
            report = GearEvaluator.evaluate(sheet, ItemScanner.gear(F7GuideMod.config.gearTicks))
            reportKey = key
        }
        return report
    }

    private fun icon(name: String?): ItemStack {
        val key = name ?: "paper"
        return icons.getOrPut(key) {
            val item = runCatching { BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(key)) }.getOrNull()
            if (item == null || item == Items.AIR) ItemStack(Items.PAPER) else ItemStack(item)
        }
    }

    // ---------------------------------------------------------------- drawing helpers

    private fun GuiGraphicsExtractor.frame(x1: Int, y1: Int, x2: Int, y2: Int, fill: Int, border: Int) {
        // Rounded-ish pixel frame like SkyBlock tooltips: the corners are left open.
        fill(x1 + 1, y1, x2 - 1, y2, fill)
        fill(x1, y1 + 1, x1 + 1, y2 - 1, fill)
        fill(x2 - 1, y1 + 1, x2, y2 - 1, fill)
        fill(x1 + 1, y1, x2 - 1, y1 + 1, border)
        fill(x1 + 1, y2 - 1, x2 - 1, y2, border)
        fill(x1, y1 + 1, x1 + 1, y2 - 1, border)
        fill(x2 - 1, y1 + 1, x2, y2 - 1, border)
    }

    private fun GuiGraphicsExtractor.str(s: String, x: Int, y: Int, color: Int, shadow: Boolean = true) =
        text(font, s, x, y, color, shadow)

    private fun width(s: String) = font.width(s)

    private fun ellipsize(s: String, max: Int): String {
        if (width(s) <= max) return s
        var t = s
        while (t.isNotEmpty() && width("$t…") > max) t = t.dropLast(1)
        return "$t…"
    }

    private fun wrap(s: String, max: Int): List<String> {
        val out = mutableListOf<String>()
        var line = ""
        for (word in s.split(' ')) {
            val next = if (line.isEmpty()) word else "$line $word"
            if (width(next) > max && line.isNotEmpty()) {
                out += line
                line = word
            } else line = next
        }
        if (line.isNotEmpty()) out += line
        return out
    }

    private fun hover(mx: Int, my: Int, x1: Int, y1: Int, x2: Int, y2: Int) = mx >= x1 && mx < x2 && my >= y1 && my < y2

    /** [hover] for things inside the scrolling area. */
    private fun hoverIn(mx: Int, my: Int, x1: Int, y1: Int, x2: Int, y2: Int) =
        my in clipTop until clipBottom && hover(mx, my, x1, y1, x2, y2)

    private fun click(x1: Int, y1: Int, x2: Int, y2: Int, action: () -> Unit) {
        hits += Hit(x1, y1, x2, y2, action)
    }

    private fun clickSound() {
        F7GuideMod.mc.soundManager.playDelayed(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1f, 0.5f), 0)
    }

    // ---------------------------------------------------------------- render

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick)
        hits.clear()
        tip = null

        val pw = min(width - 16, 540)
        val ph = height - 16
        val px = (width - pw) / 2
        val py = 8
        graphics.frame(px - 1, py - 1, px + pw + 1, py + ph + 1, BG, FRAME)

        drawHeader(graphics, px, py, pw, mouseX, mouseY)
        drawRail(graphics, px + 6, py + 26, py + ph - 6, mouseX, mouseY)

        val cx = px + RAIL + 12
        val cw = pw - RAIL - 18
        drawTabs(graphics, cx, py + 26, cw, mouseX, mouseY)
        drawContent(graphics, cx, py + 48, cw, py + ph - 6, mouseX, mouseY)

        tip?.let { lines ->
            graphics.setComponentTooltipForNextFrame(font, lines.map { Component.literal(it) }, mouseX, mouseY)
        }
    }

    private fun drawHeader(g: GuiGraphicsExtractor, px: Int, py: Int, pw: Int, mx: Int, my: Int) {
        val a = accent(viewing)
        g.fill(px, py, px + pw, py + 20, PANEL)
        g.fill(px, py + 20, px + pw, py + 21, dim(a, 0x90))
        g.str("§l✦ M7 GEAR CHECK", px + 8, py + 6, GOLD)
        val fav = favorite()
        val sub = if (fav != null) "Favorite: ${nice(fav)} ★" else "Star a class to make it your favorite"
        g.str(sub, px + 8 + width("§l✦ M7 GEAR CHECK") + 10, py + 6, DIM, false)

        val close = "✕"
        val cx = px + pw - 16
        val hot = hover(mx, my, cx - 4, py + 2, cx + 12, py + 18)
        g.str(close, cx, py + 6, if (hot) RED else DIM)
        click(cx - 4, py + 2, cx + 12, py + 18) { onClose() }
    }

    private fun drawRail(g: GuiGraphicsExtractor, x: Int, top: Int, bottom: Int, mx: Int, my: Int) {
        var y = top
        g.str("CLASSES", x + 2, y, FAINT, false)
        y += 11
        val fav = favorite()
        for (c in GearSheets.classes) {
            val a = accent(c)
            val selected = c == viewing
            val hot = hover(mx, my, x, y, x + RAIL, y + 22)
            g.frame(x, y, x + RAIL, y + 22, if (selected) dim(a, 0x38) else if (hot) CARD_HOVER else CARD, if (selected) a else FRAME_DIM)
            if (selected) g.fill(x + 1, y + 3, x + 3, y + 19, a)
            g.item(classIcon(c), x + 5, y + 3)
            val ready = GearSheets[c]?.ready == true
            g.str(nice(c), x + 24, y + 7, if (selected) WHITE else if (ready) TEXT else DIM)

            val starX = x + RAIL - 14
            val starHot = hover(mx, my, starX - 3, y + 3, starX + 11, y + 19)
            val isFav = c == fav
            val pulse = if (isFav) (0.75 + 0.25 * Math.sin((System.currentTimeMillis() - opened) / 300.0)) else 1.0
            val starColor = when {
                isFav -> dim(GOLD, (255 * pulse).roundToInt().coerceIn(0, 255))
                starHot -> YELLOW
                else -> FAINT
            }
            g.str(if (isFav) "★" else "☆", starX, y + 7, starColor)
            if (starHot) tip = listOf(if (isFav) "Unstar ${nice(c)}" else "Make ${nice(c)} your favorite", "§7The checker opens on your favorite class.")
            click(starX - 3, y + 3, starX + 11, y + 19) {
                F7GuideMod.config.favoriteClass = if (isFav) null else c.name
                F7GuideMod.config.save()
                clickSound()
            }
            click(x, y, starX - 3, y + 22) {
                if (viewing != c) {
                    viewing = c
                    scroll = 0.0
                    scrollTarget = 0.0
                    tierFilter = null
                    clickSound()
                }
            }
            y += 25
        }

        // What the checker has seen so far.
        y += 6
        if (y + 12 > bottom) return
        g.str("SEEN", x + 2, y, FAINT, false)
        y += 11
        val now = System.currentTimeMillis()
        for (s in ItemScanner.Source.entries) {
            if (s == ItemScanner.Source.ARMOR) continue
            if (y + 10 > bottom - 22) break
            val seen = ItemScanner.lastSeen(s)
            g.str(if (seen != null) "✔" else "○", x + 3, y, if (seen != null) GREEN else FAINT, false)
            g.str(ellipsize(s.label, RAIL - 16), x + 13, y, if (seen != null) TEXT else DIM, false)
            if (hover(mx, my, x, y - 1, x + RAIL, y + 9)) {
                tip = if (seen != null) listOf(s.label, "§7Last seen ${ago(now - seen)}.", "§8To refresh: ${s.hint}.")
                else listOf(s.label, "§cNot seen yet.", "§7To scan: ${s.hint}.")
            }
            y += 10
        }
        val stats = ItemScanner.cache.stats
        y = max(y + 4, bottom - 20)
        stats["MAGICAL_POWER"]?.let { g.str("MP ${"%,d".format(Locale.US, it)}", x + 3, y, 0xFFC28BFF.toInt(), false) }
        stats["CATACOMBS"]?.let { g.str("Cata $it", x + 3, y + 10, 0xFFFF7777.toInt(), false) }
    }

    private fun ago(ms: Long): String = when {
        ms < 60_000 -> "just now"
        ms < 3_600_000 -> "${ms / 60_000} min ago"
        ms < 86_400_000 -> "${ms / 3_600_000} h ago"
        else -> "${ms / 86_400_000} days ago"
    }

    private fun drawTabs(g: GuiGraphicsExtractor, x: Int, y: Int, w: Int, mx: Int, my: Int) {
        var tx = x
        val a = accent(viewing)
        for (t in Tab.entries) {
            val tw = width(t.label) + 16
            val selected = t == tab
            val hot = hover(mx, my, tx, y, tx + tw, y + 16)
            g.frame(tx, y, tx + tw, y + 16, if (selected) dim(a, 0x40) else if (hot) CARD_HOVER else CARD, if (selected) a else FRAME_DIM)
            g.str(t.label, tx + 8, y + 4, if (selected) WHITE else TEXT, false)
            click(tx, y, tx + tw, y + 16) {
                if (tab != t) {
                    tab = t
                    scroll = 0.0
                    scrollTarget = 0.0
                    clickSound()
                }
            }
            tx += tw + 4
        }
        val sheet = sheet()
        val label = "${nice(viewing)}${if (sheet?.ready == true) "" else " · coming soon"}"
        g.str(label, x + w - width(label), y + 4, accent(viewing))
    }

    private fun drawContent(g: GuiGraphicsExtractor, x: Int, top: Int, w: Int, bottom: Int, mx: Int, my: Int) {
        val sheet = sheet()
        if (sheet == null || !sheet.ready) {
            drawComingSoon(g, x, top, w, bottom, sheet)
            return
        }
        val report = currentReport() ?: return

        var areaTop = top
        if (tab == Tab.GEAR) areaTop = drawTierBar(g, report, x, top, w, mx, my) + 6

        viewHeight = bottom - areaTop
        val maxScroll = max(0, contentHeight - viewHeight).toDouble()
        scrollTarget = scrollTarget.coerceIn(0.0, maxScroll)
        scroll += (scrollTarget - scroll) * 0.4
        if (kotlin.math.abs(scrollTarget - scroll) < 0.5) scroll = scrollTarget

        clipTop = areaTop
        clipBottom = bottom
        g.enableScissor(x, areaTop, x + w, bottom)
        val start = areaTop - scroll.roundToInt()
        val inView = { y1: Int, y2: Int -> y2 > areaTop && y1 < bottom }
        val end = when (tab) {
            Tab.GEAR -> drawGear(g, report, x, start, w - 6, mx, my, inView, areaTop, bottom)
            Tab.LOADOUTS -> drawLoadouts(g, report, x, start, w - 6, mx, my, inView)
            Tab.PET_RULES -> drawPetRules(g, report, x, start, w - 6, mx, my, inView)
        }
        g.disableScissor()
        contentHeight = end - start

        // Scrollbar
        if (contentHeight > viewHeight) {
            val trackX = x + w - 3
            g.fill(trackX, areaTop, trackX + 2, bottom, FRAME_DIM)
            val thumbH = max(16, viewHeight * viewHeight / contentHeight)
            val thumbY = areaTop + ((viewHeight - thumbH) * (scroll / max(1.0, maxScroll))).roundToInt()
            g.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, accent(viewing))
        }
    }

    private fun drawComingSoon(g: GuiGraphicsExtractor, x: Int, top: Int, w: Int, bottom: Int, sheet: GearSheet?) {
        val cy = (top + bottom) / 2 - 24
        g.item(classIcon(viewing), x + w / 2 - 8, cy)
        val title = "${nice(viewing)} list coming soon"
        g.str(title, x + (w - width(title)) / 2, cy + 22, accent(viewing))
        var y = cy + 36
        for (line in (sheet?.intro ?: listOf("No list for this class yet.")).flatMap { wrap(it, w - 40) }) {
            g.str(line, x + (w - width(line)) / 2, y, DIM, false)
            y += 10
        }
        val tipLine = "You can still star it as your favorite."
        g.str(tipLine, x + (w - width(tipLine)) / 2, y + 6, FAINT, false)
    }

    /** Five cards, one per tier: how many of that tier's goals you have. Click one to show only its lines. */
    private fun drawTierBar(g: GuiGraphicsExtractor, report: GearReport, x: Int, y: Int, w: Int, mx: Int, my: Int): Int {
        val gap = 4
        val toggleW = 62
        val cardW = (w - toggleW - gap * 5) / 5
        val anim = min(1.0, (System.currentTimeMillis() - opened) / 600.0)
        var cx = x
        for (t in Tier.entries) {
            val (met, total) = report.tierTotals[t] ?: (0 to 0)
            val selected = tierFilter == t
            val hot = hover(mx, my, cx, y, cx + cardW, y + 26)
            g.frame(cx, y, cx + cardW, y + 26, if (selected) dim(t.color, 0x30) else if (hot) CARD_HOVER else CARD, if (selected) t.color else FRAME_DIM)
            g.fill(cx + 4, y + 5, cx + 8, y + 9, t.color)
            g.str(ellipsize(short(t), cardW - 14), cx + 11, y + 3, TEXT, false)
            val count = "$met/$total"
            g.str(count, cx + cardW - 4 - width(count), y + 13, if (total > 0 && met == total) GREEN else DIM, false)
            val barW = cardW - 8 - width(count) - 4
            g.fill(cx + 4, y + 16, cx + 4 + barW, y + 19, FRAME_DIM)
            if (total > 0) g.fill(cx + 4, y + 16, cx + 4 + (barW * met / total.toDouble() * anim).roundToInt(), y + 19, t.color)
            if (hot) tip = listOf("${t.dot} ${t.label}", "§7$met of $total done.", if (selected) "§8Click to show everything." else "§8Click to show only these lines.")
            click(cx, y, cx + cardW, y + 26) {
                tierFilter = if (selected) null else t
                scrollTarget = 0.0
                clickSound()
            }
            cx += cardW + gap
        }
        val hot = hover(mx, my, cx, y, cx + toggleW, y + 26)
        g.frame(cx, y, cx + toggleW, y + 26, if (missingOnly) dim(RED, 0x30) else if (hot) CARD_HOVER else CARD, if (missingOnly) RED else FRAME_DIM)
        g.str(if (missingOnly) "☑ Missing" else "☐ Missing", cx + 5, y + 4, TEXT, false)
        g.str("only", cx + 5, y + 14, DIM, false)
        click(cx, y, cx + toggleW, y + 26) {
            missingOnly = !missingOnly
            scrollTarget = 0.0
            clickSound()
        }
        if (hot) tip = listOf("Show only what you still need")
        return y + 26
    }

    // ---------------------------------------------------------------- gear tab

    private fun visible(r: EntryResult): Boolean {
        if (r.entry.kind == EntryKind.INFO) return tierFilter == null && !missingOnly
        if (missingOnly && r.complete) return false
        val f = tierFilter ?: return true
        return r.goals.any { it.tier == f && (!missingOnly || !it.met) }
    }

    private fun drawGear(
        g: GuiGraphicsExtractor, report: GearReport, x: Int, startY: Int, w: Int, mx: Int, my: Int,
        inView: (Int, Int) -> Boolean, areaTop: Int, areaBottom: Int,
    ): Int {
        var y = startY
        val mouseIn = my in areaTop until areaBottom
        report.sheet.intro.forEach { para ->
            for (line in wrap(para, w - 4)) {
                if (inView(y, y + 10)) g.str(line, x + 2, y, DIM, false)
                y += 10
            }
        }
        y += 4
        var shown = 0
        for (section in report.sections) {
            val rows = section.entries.filter(::visible)
            if (rows.isEmpty()) continue
            if (inView(y, y + 14)) {
                g.str(section.section.title.uppercase(), x + 2, y + 3, GOLD)
                val done = rows.count { it.complete }
                val count = "$done/${rows.size}"
                g.str(count, x + w - width(count) - 2, y + 3, DIM, false)
                g.fill(x + 6 + width(section.section.title.uppercase()), y + 7, x + w - width(count) - 8, y + 8, FRAME_DIM)
            }
            y += 16
            for (r in rows) {
                y = drawEntry(g, report.sheet, r, x, y, w, mx, my, mouseIn, inView) + ROW_GAP
                shown++
            }
            if (tierFilter == null && !missingOnly) {
                for (note in section.section.notes) {
                    for (line in wrap(note, w - 8)) {
                        if (inView(y, y + 10)) g.str(line, x + 4, y, FAINT, false)
                        y += 10
                    }
                }
            }
            y += 6
        }
        if (shown == 0) {
            val msg = if (missingOnly) "Nothing missing here. Nice!" else "Nothing to show."
            g.str(msg, x + (w - width(msg)) / 2, y + 20, GREEN)
            y += 40
        }
        return y
    }

    private fun drawEntry(
        g: GuiGraphicsExtractor, sheet: GearSheet, r: EntryResult, x: Int, y: Int, w: Int,
        mx: Int, my: Int, mouseIn: Boolean, inView: (Int, Int) -> Boolean,
    ): Int {
        val e = r.entry
        val textX = x + 26
        val chips = chipsFor(r)
        // Lay out chips first so the card knows its height.
        val chipRows = layoutChips(chips, textX, w - 30)
        val noteLines = e.note?.let { wrap(it, w - 32) } ?: emptyList()
        val h = 20 + chipRows.size * 12 + noteLines.size * 10 + if (chipRows.isEmpty() && noteLines.isEmpty()) 0 else 3

        if (!inView(y, y + h)) return y + h
        val hot = mouseIn && hover(mx, my, x, y, x + w, y + h)
        val status = statusColor(r)
        g.frame(x, y, x + w, y + h, if (hot) CARD_HOVER else CARD, if (hot) dim(status, 0xC0) else FRAME_DIM)
        g.fill(x + 1, y + 2, x + 2, y + h - 2, status)
        g.item(icon(e.icon), x + 5, y + 2)

        val glyph = statusGlyph(r)
        g.str(glyph, textX, y + 6, status)
        val right = rightText(r)
        val labelMax = w - 30 - width(glyph) - 4 - (if (right.isEmpty()) 0 else width(right) + 8)
        val label = ellipsize(e.label + if (e.optional) " (optional)" else "", labelMax)
        g.str(label, textX + width(glyph) + 4, y + 6, if (r.complete) WHITE else TEXT)
        if (right.isNotEmpty()) g.str(right, x + w - 5 - width(right), y + 6, DIM, false)

        if (mouseIn && hover(mx, my, x, y, x + w, y + 18)) tip = entryTip(r)

        var cy = y + 19
        for (row in chipRows) {
            for ((chip, cx) in row) {
                val cw = width(chip.text) + 6
                val fill = when {
                    chip.warn -> dim(RED, 0x55)
                    chip.met -> dim(chip.color, 0x48)
                    else -> 0xFF0E1626.toInt()
                }
                g.frame(cx, cy, cx + cw, cy + 11, fill, if (chip.met || chip.warn) chip.color else dim(chip.color, 0x70))
                g.str(chip.text, cx + 3, cy + 2, if (chip.met) WHITE else if (chip.warn) RED else dim(chip.color, 0xB0), false)
                if (mouseIn && hover(mx, my, cx, cy, cx + cw, cy + 11)) tip = chip.tip
            }
            cy += 12
        }
        for (line in noteLines) {
            g.str(line, textX, cy + 1, FAINT, false)
            cy += 10
        }

        if (e.kind == EntryKind.MANUAL && mouseIn) {
            click(x, max(y, clipTop), x + w, min(y + h, clipBottom)) {
                val key = GearEvaluator.manualKey(sheet, e)
                val levels = max(1, e.steps.size)
                val next = ((F7GuideMod.config.gearTicks[key] ?: 0) + 1) % (levels + 1)
                if (next == 0) F7GuideMod.config.gearTicks.remove(key) else F7GuideMod.config.gearTicks[key] = next
                F7GuideMod.config.save()
                clickSound()
            }
        }
        return y + h
    }

    private fun layoutChips(chips: List<Chip>, x: Int, w: Int): List<List<Pair<Chip, Int>>> {
        val rows = mutableListOf<MutableList<Pair<Chip, Int>>>()
        var cx = x
        for (chip in chips) {
            val cw = width(chip.text) + 6
            if (rows.isEmpty() || (cx + cw > x + w && rows.last().isNotEmpty())) {
                rows += mutableListOf<Pair<Chip, Int>>()
                cx = x
            }
            rows.last() += chip to cx
            cx += cw + 3
        }
        return rows
    }

    private fun statusColor(r: EntryResult): Int = when {
        r.entry.kind == EntryKind.INFO -> FRAME
        r.checks.any { it.violated } -> RED
        r.complete -> GREEN
        r.entry.kind == EntryKind.MANUAL && !r.owned -> DIM
        r.owned || r.stepsMet.any { it } -> YELLOW
        else -> RED
    }

    private fun statusGlyph(r: EntryResult): String = when {
        r.entry.kind == EntryKind.INFO -> "•"
        r.checks.any { it.violated } -> "⚠"
        r.complete -> "✔"
        r.entry.kind == EntryKind.MANUAL -> if (r.owned) "◐" else "☐"
        r.owned || r.stepsMet.any { it } -> "◐"
        else -> "✖"
    }

    private fun rightText(r: EntryResult): String = when (r.entry.kind) {
        EntryKind.STAT -> r.value?.let { "%,d".format(Locale.US, it) } ?: "not seen"
        EntryKind.MANUAL -> "click to tick"
        EntryKind.PET -> r.match?.pet?.let { "Lvl ${it.level}" + (it.heldItem?.let { h -> " · " + SheetLoader.prettyId(h) } ?: "") } ?: "not seen"
        EntryKind.INFO -> ""
        else -> r.match?.source?.takeIf { it.isNotEmpty() }?.let { "in $it" } ?: "not seen"
    }

    private fun entryTip(r: EntryResult): List<String> {
        val out = mutableListOf(r.entry.label)
        val m = r.match
        when {
            r.entry.kind == EntryKind.MANUAL -> out += "§7Can't be read from items. Click to tick it off."
            r.entry.kind == EntryKind.STAT && r.value == null -> out += when (r.entry.stat) {
                "MAGICAL_POWER" -> "§7Open your Accessory Bag so this can be read."
                "CATACOMBS" -> "§7Turn on the Dungeons widget in your tab list (/tab) so this can be read."
                else -> "§7Not seen yet."
            }
            m != null -> {
                out += "§7Found: §f${m.name.ifEmpty { m.id }}"
                if (m.source.isNotEmpty()) out += "§7In: §f${m.source}"
                if (m.stars > 0) out += "§7Stars: §6${m.stars}"
            }
            r.entry.kind == EntryKind.ITEM || r.entry.kind == EntryKind.PET ->
                out += "§cNot found. §7Open the menu it's kept in (see SEEN on the left)."
            else -> {}
        }
        r.entry.note?.let { out += "§8$it" }
        return out
    }

    private fun chipsFor(r: EntryResult): List<Chip> {
        val e = r.entry
        val out = mutableListOf<Chip>()
        val entryTier = e.tier ?: r.goals.firstOrNull()?.tier
        when (e.kind) {
            EntryKind.ITEM, EntryKind.PET -> {
                val own = e.tier
                if (own != null && e.checks.isEmpty()) {
                    out += Chip(own.dot + " " + short(own), own.color, r.owned, listOf("${own.dot} ${own.label}", if (r.owned) "§aYou have it." else "§cNot found yet."))
                }
                for (c in r.checks) out += chipsForCheck(c, r.owned, entryTier)
            }
            EntryKind.STAT, EntryKind.LADDER, EntryKind.MANUAL -> {
                if (e.steps.isEmpty()) {
                    val t = e.tier
                    if (t != null) out += Chip("${t.dot} ${short(t)}", t.color, r.stepsMet.firstOrNull() == true, listOf("${t.dot} ${t.label}"))
                }
                e.steps.forEachIndexed { i, s ->
                    val t = s.tier ?: e.tier
                    val text = s.label ?: if (e.kind == EntryKind.STAT) "%,d".format(Locale.US, s.min) else "${i + 1}"
                    val met = r.stepsMet.getOrElse(i) { false }
                    out += Chip(text, t?.color ?: DIM, met, listOfNotNull(
                        text + (t?.let { " — ${it.dot} ${it.label}" } ?: ""),
                        if (met) "§aDone." else if (e.kind == EntryKind.MANUAL) "§7Click the line to tick it." else "§cNot yet.",
                    ))
                }
            }
            EntryKind.INFO -> {}
        }
        return out
    }

    private fun chipsForCheck(c: CheckResult, owned: Boolean, entryTier: Tier?): List<Chip> {
        val check = c.check
        val value = c.value
        val have = when {
            !owned -> "§7You don't have the item yet."
            value == null -> null
            check.type == CheckType.GEMS -> "§7Yours: ${GemQuality.name(value)}"
            check.type == CheckType.STARS -> "§7Yours: ${value}★"
            else -> "§7Yours: ${check.label} $value"
        }
        if (check.type == CheckType.NO_ENCHANT || check.type == CheckType.NO_FLAG) {
            val bad = owned && c.violated
            return listOf(Chip(
                (if (bad) "✖ " else "") + check.label, if (bad) RED else DIM, !bad && owned,
                listOfNotNull(check.label, if (!owned) null else if (bad) "§cYour item has this." else "§aGood, your item doesn't have it.", check.note?.let { "§8$it" }),
                warn = bad,
            ))
        }
        if (check.steps.isEmpty()) {
            val t = check.tier ?: entryTier
            return listOf(Chip(check.label, t?.color ?: DIM, c.met[0], listOfNotNull(
                check.label + (t?.let { " — ${it.dot} ${it.label}" } ?: ""),
                if (c.met[0]) "§aDone." else have ?: "§cNot on your item.",
                check.note?.let { "§8$it" },
            )))
        }
        return check.steps.mapIndexed { i, s ->
            val t = s.tier ?: check.tier ?: entryTier
            val text = s.label ?: when (check.type) {
                CheckType.STARS -> "${s.min}★"
                else -> "${check.label} ${s.min}"
            }
            Chip(text, t?.color ?: DIM, c.met[i], listOfNotNull(
                text + (t?.let { " — ${it.dot} ${it.label}" } ?: ""),
                if (c.met[i]) "§aDone." else have ?: "§cNot yet.",
                check.note?.let { "§8$it" },
            ))
        }
    }

    // ---------------------------------------------------------------- loadouts tab

    /** Cards placed into two columns (one when narrow), each going under the shorter column. */
    private fun masonry(x: Int, y: Int, w: Int, heights: List<Int>, draw: (Int, Int, Int, Int) -> Unit): Int {
        val cols = if (w >= 340) 2 else 1
        val colW = (w - (cols - 1) * 6) / cols
        val colY = IntArray(cols) { y }
        heights.forEachIndexed { i, h ->
            val c = colY.indices.minBy { colY[it] }
            draw(i, x + c * (colW + 6), colY[c], colW)
            colY[c] += h + 6
        }
        return colY.max()
    }

    private fun drawLoadouts(g: GuiGraphicsExtractor, report: GearReport, x: Int, y0: Int, w: Int, mx: Int, my: Int, inView: (Int, Int) -> Boolean): Int {
        val loadouts = report.loadouts
        val heights = loadouts.map { 18 + it.entries.size * 11 + 6 }
        var y = masonry(x, y0, w, heights) { i, cx, cy, cw ->
            val l = loadouts[i]
            if (!inView(cy, cy + heights[i])) return@masonry
            g.frame(cx, cy, cx + cw, cy + heights[i], PANEL, FRAME)
            g.str(l.loadout.name, cx + 6, cy + 5, GREEN)
            val owned = l.entries.count { it.entry.kind != EntryKind.INFO && it.complete }
            val total = l.entries.count { it.entry.kind != EntryKind.INFO }
            val count = "$owned/$total"
            g.str(count, cx + cw - 6 - width(count), cy + 5, if (owned == total) GREEN else DIM, false)
            var ly = cy + 18
            var lastGroup = ""
            for (r in l.entries) {
                val slot = r.entry.slot ?: ""
                val group = when (slot) { "Necklace", "Cloak", "Belt", "Gloves/Bracelet" -> "eq"; "Pet", "HOTM", "HOTF", "Power Stone", "Tuning Template Slot" -> "misc"; else -> "armor" }
                if (lastGroup.isNotEmpty() && group != lastGroup) g.fill(cx + 6, ly - 2, cx + cw - 6, ly - 1, FRAME_DIM)
                lastGroup = group
                val color = if (r.entry.kind == EntryKind.INFO) (if (r.entry.label == "None") FAINT else 0xFF55FF55.toInt()) else statusColor(r)
                val glyph = if (r.entry.kind == EntryKind.INFO) " " else statusGlyph(r)
                g.str(glyph, cx + 6, ly, color, false)
                val head = "$slot: "
                g.str(head, cx + 16, ly, DIM, false)
                g.str(ellipsize(r.entry.label, cw - 22 - width(head)), cx + 16 + width(head), ly, if (r.entry.kind == EntryKind.INFO) color else TEXT, false)
                if (hoverIn(mx, my, cx, ly - 1, cx + cw, ly + 10) && r.entry.kind != EntryKind.INFO) {
                    tip = entryTip(r) + r.checks.map { c ->
                        val ok = c.fullyMet
                        (if (ok) "§a✔ " else "§c✖ ") + c.check.label + (c.check.steps.lastOrNull()?.label?.let { " $it" } ?: "")
                    }
                }
                ly += 11
            }
        }
        y += 4
        for (note in report.sheet.loadoutNotes) {
            for ((i, line) in wrap(note, w - 14).withIndex()) {
                if (inView(y, y + 10)) {
                    if (i == 0) g.str("▸", x + 2, y, GOLD, false)
                    g.str(line, x + 12, y, DIM, false)
                }
                y += 10
            }
            y += 4
        }
        return y
    }

    // ---------------------------------------------------------------- pet rules tab

    private fun petType(equip: String): String = equip.replace(Regex("""\[Lvl \d+]"""), "").trim().uppercase().replace(' ', '_')

    private fun drawPetRules(g: GuiGraphicsExtractor, report: GearReport, x: Int, y0: Int, w: Int, mx: Int, my: Int, inView: (Int, Int) -> Boolean): Int {
        val rules = report.sheet.petRules
        val cols = if (w >= 340) 2 else 1
        val colW = (w - (cols - 1) * 6) / cols
        val bodies = rules.map { rule ->
            buildList {
                add("§aWhen:" to WHITE)
                wrap(rule.whenText, colW - 16).forEach { add(it to 0xFFB8C0D4.toInt()) }
                add("" to 0)
                add("§aEquip: §f${rule.equip}" to WHITE)
                rule.heldItem?.let { add("§aHeld Item: §d$it" to WHITE) }
                if (rule.except.isNotEmpty()) {
                    add("" to 0)
                    add("§eExcept if:" to WHITE)
                    rule.except.forEach { ex -> wrap(ex, colW - 16).forEach { add(it to 0xFFB8C0D4.toInt()) } }
                }
            }
        }
        val owned = ItemScanner.gear(emptyMap()).items.mapNotNull { it.pet?.type }.toSet()
        val heights = bodies.map { 20 + it.size * 10 + 6 }
        var y = masonry(x, y0, w, heights) { i, cx, cy, cw ->
            if (!inView(cy, cy + heights[i])) return@masonry
            val rule = rules[i]
            g.frame(cx, cy, cx + cw, cy + heights[i], PANEL, FRAME)
            g.str(rule.title, cx + 7, cy + 6, GREEN)
            val have = petType(rule.equip) in owned
            val mark = if (have) "✔ owned" else "✖ not seen"
            g.str(mark, cx + cw - 7 - width(mark), cy + 6, if (have) GREEN else FAINT, false)
            if (hoverIn(mx, my, cx, cy, cx + cw, cy + 18)) {
                tip = listOf(rule.equip, if (have) "§aYou have this pet." else "§7Not seen in /pets yet.", "§8Set this up in /autopet. The mod doesn't change pets.")
            }
            var ly = cy + 20
            for ((line, color) in bodies[i]) {
                if (line.isNotEmpty()) g.str(line, cx + 7, ly, color, false)
                ly += 10
            }
        }
        y += 4
        for (note in report.sheet.petRuleNotes) {
            for ((i, line) in wrap(note, w - 14).withIndex()) {
                if (inView(y, y + 10)) {
                    if (i == 0) g.str("▸", x + 2, y, GOLD, false)
                    g.str(line, x + 12, y, DIM, false)
                }
                y += 10
            }
            y += 4
        }
        return y
    }

    // ---------------------------------------------------------------- input

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (event.button() == 0) {
            // Last registered wins: chips and stars are drawn on top of their rows.
            hits.lastOrNull { it.contains(event.x(), event.y()) }?.let {
                it.action()
                return true
            }
        }
        return super.mouseClicked(event, doubleClick)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, horizontalAmount: Double, verticalAmount: Double): Boolean {
        scrollTarget -= verticalAmount * 28
        return true
    }
}
