package io.github.blazepack.f7guide.gear

import com.mojang.blaze3d.platform.InputConstants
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
import io.github.blazepack.f7guide.ui.Colors.alpha
import io.github.blazepack.f7guide.ui.Colors.lerp
import io.github.blazepack.f7guide.ui.Frame
import io.github.blazepack.f7guide.ui.Rounded
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The M7 gear checker: pick a class on the left (star one as your favorite; it opens first) and
 * see what it needs, with what you already have ticked off. Open with `/f7guide gear`.
 *
 * Drawn with smooth rounded shapes (ui/Rounded.kt). The layout runs in [layout] both to draw and
 * to handle a click, so every button is clickable exactly where it is drawn.
 */
class GearScreen(private var viewing: DungeonClass) : Screen(Component.literal("M7 Gear Check")) {

    companion object {
        fun open(clazz: DungeonClass?) {
            if (ProfileApi.configured()) ProfileApi.refresh()
            F7GuideMod.mc.setScreenAndShow(GearScreen(clazz ?: favorite() ?: DungeonClass.HEALER))
        }

        fun favorite(): DungeonClass? =
            F7GuideMod.config.favoriteClass?.let { DungeonClass.parse(it) }?.takeIf { it in GearSheets.classes }

        // Theme
        private const val PANEL_TOP = 0xF7161A24.toInt()
        private const val PANEL_BOTTOM = 0xF70D1017.toInt()
        private const val SIDEBAR = 0x66000000
        private const val SURFACE = 0xFF1B202C.toInt()
        private const val SURFACE_HOVER = 0xFF232A3A.toInt()
        private const val SURFACE_DEEP = 0xFF12161F.toInt()
        private const val HAIRLINE = 0x1FFFFFFF
        private const val WHITE = 0xFFFFFFFF.toInt()
        private const val BLACK = 0xFF000000.toInt()
        private const val TEXT = 0xFFE9EDF5.toInt()
        private const val DIM = 0xFF8C95A8.toInt()
        private const val FAINT = 0xFF5A6276.toInt()
        private const val GOOD = 0xFF4ADE80.toInt()
        private const val WARN = 0xFFFACC15.toInt()
        private const val BAD = 0xFFF87171.toInt()
        private const val GOLD = 0xFFFBBF24.toInt()

        private const val SIDEBAR_W = 132
        private const val R = 8f

        fun tierColor(t: Tier?): Int = when (t) {
            Tier.STARTER -> 0xFF4ADE80.toInt()
            Tier.MAJOR -> 0xFFFACC15.toInt()
            Tier.MINOR -> 0xFFFB923C.toInt()
            Tier.MAX -> 0xFFF87171.toInt()
            Tier.EXORBITANT -> 0xFFB4B4C8.toInt()
            null -> DIM
        }

        private fun short(t: Tier) = when (t) {
            Tier.STARTER -> "Starter"
            Tier.MAJOR -> "Major"
            Tier.MINOR -> "Minor"
            Tier.MAX -> "Max dmg"
            Tier.EXORBITANT -> "Exorbitant"
        }

        fun accent(c: DungeonClass): Int = when (c) {
            DungeonClass.HEALER -> 0xFFF472B6.toInt()
            DungeonClass.MAGE -> 0xFF38BDF8.toInt()
            DungeonClass.BERSERK -> 0xFFF87171.toInt()
            DungeonClass.ARCHER -> 0xFF4ADE80.toInt()
            DungeonClass.TANK -> 0xFFA5B4FC.toInt()
            DungeonClass.UNKNOWN -> 0xFF94A3B8.toInt()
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

        private fun nice(c: DungeonClass) = c.name.lowercase().replaceFirstChar { it.uppercase() }
    }

    private enum class Tab(val label: String) { GEAR("Gear"), LOADOUTS("Loadouts"), PET_RULES("Pet Rules") }

    private class Chip(
        val text: String, val color: Int, val met: Boolean, val tip: List<String>,
        val warn: Boolean = false, val onClick: (() -> Unit)? = null,
    )

    private var tab = Tab.GEAR
    private var tierFilter: Tier? = null
    private var missingOnly = false

    private var scroll = 0f
    private var scrollTarget = 0f
    private var maxScroll = 0f

    private var report: GearReport? = null
    private var reportKey = ""
    private val icons = HashMap<String, ItemStack>()

    /** Animated values: they ease towards their targets while drawing. */
    private val anims = HashMap<String, Float>().apply { put("intro", 0f) }
    private var lastFrame = System.nanoTime()
    private var dt = 0f

    private var tip: List<String>? = null

    override fun isPauseScreen() = false

    // ================================================================ state

    private fun sheet(): GearSheet? = GearSheets[viewing]

    private fun currentReport(): GearReport? {
        val sheet = sheet() ?: return null
        val key = "$viewing:${ItemScanner.revision}:${F7GuideMod.config.gearTicks}:${System.identityHashCode(sheet)}"
        if (key != reportKey) {
            report = GearEvaluator.evaluate(sheet, ItemScanner.gear(F7GuideMod.config.gearTicks))
            reportKey = key
        }
        return report
    }

    private fun icon(name: String?): ItemStack = icons.getOrPut(name ?: "paper") {
        val item = runCatching { BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(name ?: "paper")) }.getOrNull()
        if (item == null || item == Items.AIR) ItemStack(Items.PAPER) else ItemStack(item)
    }

    /** Eases the named value towards [target]. Only moves while drawing, so clicks see what was drawn. */
    private fun Frame.anim(key: String, target: Float, speed: Float = 14f): Float {
        val cur = anims[key] ?: target
        if (!painting) return cur
        val next = if (abs(target - cur) < 0.002f) target else cur + (target - cur) * min(1f, dt * speed)
        anims[key] = next
        return next
    }

    private fun Frame.hoverAnim(key: String, x0: Int, y0: Int, x1: Int, y1: Int): Float =
        anim("h:$key", if (hover(x0, y0, x1, y1)) 1f else 0f)

    private fun clickSound() {
        F7GuideMod.mc.soundManager.playDelayed(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.4f, 0.35f), 0)
    }

    private fun switchClass(c: DungeonClass) {
        if (viewing == c) return
        viewing = c
        scroll = 0f
        scrollTarget = 0f
        tierFilter = null
        clickSound()
    }

    private fun switchTab(t: Tab) {
        if (tab == t) return
        tab = t
        scroll = 0f
        scrollTarget = 0f
        clickSound()
    }

    private fun toggleFavorite(c: DungeonClass) {
        F7GuideMod.config.favoriteClass = if (favorite() == c) null else c.name
        F7GuideMod.config.save()
        clickSound()
    }

    private fun setTicks(sheet: GearSheet, entryId: String, ticks: Int) {
        val e = sheet.sections.flatMap { it.entries }.firstOrNull { it.id == entryId } ?: return
        val key = GearEvaluator.manualKey(sheet, e)
        if (ticks <= 0) F7GuideMod.config.gearTicks.remove(key) else F7GuideMod.config.gearTicks[key] = ticks
        F7GuideMod.config.save()
        clickSound()
    }

    // ================================================================ render + input

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick)
        val now = System.nanoTime()
        dt = ((now - lastFrame) / 1e9f).coerceIn(0f, 0.1f)
        lastFrame = now
        scroll += (scrollTarget - scroll) * min(1f, dt * 16f)
        if (abs(scrollTarget - scroll) < 0.3f) scroll = scrollTarget

        tip = null
        val frame = Frame(graphics, mouseX, mouseY)
        layout(frame)
        tip?.let { drawTooltip(frame, it) }
        frame.flush()
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            val x = event.x()
            val y = event.y()
            val frame = Frame(null, x.toInt(), y.toInt())
            layout(frame)
            val hit = frame.hits.lastOrNull { x >= it.x0 && x < it.x1 && y >= it.y0 && y < it.y1 }
            if (hit != null) {
                hit.action()
                return true
            }
        }
        return super.mouseClicked(event, doubleClick)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, horizontalAmount: Double, verticalAmount: Double): Boolean {
        scrollTarget = (scrollTarget - verticalAmount.toFloat() * 30f).coerceIn(0f, maxScroll)
        return true
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val classes = GearSheets.classes
        when (event.key()) {
            InputConstants.KEY_1 -> switchTab(Tab.GEAR)
            InputConstants.KEY_2 -> switchTab(Tab.LOADOUTS)
            InputConstants.KEY_3 -> switchTab(Tab.PET_RULES)
            InputConstants.KEY_UP -> classes.getOrNull(classes.indexOf(viewing) - 1)?.let(::switchClass)
            InputConstants.KEY_DOWN -> classes.getOrNull(classes.indexOf(viewing) + 1)?.let(::switchClass)
            else -> return super.keyPressed(event)
        }
        return true
    }

    // ================================================================ layout

    private fun layout(f: Frame) {
        val pw = min(width - 24, 620)
        val ph = min(height - 24, 380)
        val px = (width - pw) / 2
        // Fade and slide in when opened.
        val intro = f.anim("intro", 1f, 9f)
        val py = (height - ph) / 2 + ((1f - intro) * 12f).roundToInt()

        f.shadow(px, py, px + pw, py + ph, alpha(BLACK, 0.55f * intro), 18f, 12f)
        f.gradientV(px, py, px + pw, py + ph, PANEL_TOP, PANEL_BOTTOM, 12f)
        f.outline(px, py, px + pw, py + ph, HAIRLINE, 1f, 12f)

        sidebar(f, px, py, ph)
        val cx = px + SIDEBAR_W + 16
        val cw = pw - SIDEBAR_W - 30
        header(f, cx, py + 12, px + pw)
        content(f, cx, py + 54, cw, py + ph - 10)
    }

    // ---------------------------------------------------------------- sidebar: brand, classes, scan status

    private fun sidebar(f: Frame, px: Int, py: Int, ph: Int) {
        f.rect(px, py, px + SIDEBAR_W, py + ph, SIDEBAR, 12f)
        f.rect(px + SIDEBAR_W - 1, py + 10, px + SIDEBAR_W, py + ph - 10, HAIRLINE)

        val a = accent(viewing)
        val bx = px + 12
        val by = py + 12
        f.shadow(bx, by, bx + 22, by + 22, alpha(a, 0x70), 8f, 6f)
        f.gradientV(bx, by, bx + 22, by + 22, lerp(a, WHITE, 0.15f), lerp(a, BLACK, 0.25f), 6f)
        f.textCentered("M7", bx + 11, by + 7, 0xFF0B0E14.toInt())
        f.text("Gear Check", bx + 30, by + 3, TEXT)
        f.text("F7 Boss Guide", bx + 30, by + 13, FAINT)

        var y = py + 48
        f.text("CLASSES", px + 14, y, FAINT)
        y += 12
        val fav = favorite()
        for (c in GearSheets.classes) {
            val x0 = px + 8
            val x1 = px + SIDEBAR_W - 8
            val selected = c == viewing
            val h = f.hoverAnim("class$c", x0, y, x1, y + 24)
            val sel = f.anim("sel$c", if (selected) 1f else 0f)
            val ac = accent(c)
            f.rect(x0, y, x1, y + 24, lerp(alpha(SURFACE_HOVER, (h * 255).toInt()), alpha(ac, 0x2E), sel), 7f)
            if (sel > 0.01f) f.rect(x0, y + 12 - 8 * sel, x0 + 3, y + 12 + 8 * sel, ac, 1.5f)
            f.item(classIcon(c), x0 + 6, y + 4)
            val ready = GearSheets[c]?.ready == true
            f.text(nice(c), x0 + 27, y + 8, lerp(if (ready) DIM else FAINT, TEXT, max(sel, h)))
            f.onClick(x0, y, x1 - 22, y + 24) { switchClass(c) }

            // Favorite star
            val sx0 = x1 - 20
            val sy0 = y + 4
            val isFav = c == fav
            val sh = f.hoverAnim("star$c", sx0, sy0, sx0 + 16, sy0 + 16)
            val fa = f.anim("fav$c", if (isFav) 1f else 0f, 10f)
            f.rect(sx0, sy0, sx0 + 16, sy0 + 16, lerp(alpha(WHITE, (sh * 0x22).toInt()), alpha(GOLD, 0x33), fa), 5f)
            f.textCentered(if (isFav) "★" else "☆", sx0 + 8, sy0 + 4, lerp(lerp(FAINT, TEXT, sh), GOLD, fa))
            if (f.hover(sx0, sy0, sx0 + 16, sy0 + 16)) {
                tip = listOf(if (isFav) "Remove ${nice(c)} as favorite" else "Make ${nice(c)} your favorite", "§7The checker always opens on your favorite.")
            }
            f.onClick(sx0, sy0, sx0 + 16, sy0 + 16) { toggleFavorite(c) }
            y += 27
        }

        // What the checker has seen
        y += 8
        val bottom = py + ph - 10
        val sources = ItemScanner.Source.entries.filter { it != ItemScanner.Source.ARMOR }
        val seenCount = sources.count { ItemScanner.lastSeen(it) != null }
        if (y + 30 > bottom) return
        f.text("SCANNED", px + 14, y, FAINT)
        val count = "$seenCount/${sources.size}"
        f.text(count, px + SIDEBAR_W - 14 - f.width(count), y, if (seenCount == sources.size) GOOD else FAINT)
        y += 12
        val now = System.currentTimeMillis()
        for (s in sources) {
            if (y + 10 > bottom - 40) break
            val seen = ItemScanner.lastSeen(s)
            f.circle(px + 17, y + 4, 2.5f, if (seen != null) GOOD else alpha(FAINT, 0x90))
            f.text(f.ellipsize(s.label, SIDEBAR_W - 34), px + 25, y, if (seen != null) DIM else FAINT)
            if (f.hover(px + 8, y - 1, px + SIDEBAR_W - 8, y + 10)) {
                val (n, api) = ItemScanner.count(s)
                tip = if (seen != null) listOf(s.label, "§7$n items" + (if (api) " from the profile API" else "") + ", ${ago(now - seen)}.", "§8To refresh: ${s.hint}.")
                else listOf(s.label, "§cNot seen yet.", "§7To scan it: ${s.hint}.")
            }
            y += 11
        }

        // Profile API status: click to reload
        run {
            val ay = bottom - 34
            val (dot, label) = when (ProfileApi.state) {
                ProfileApi.State.OK -> GOOD to "API: ${ago(now - ProfileApi.loadedAt)}"
                ProfileApi.State.LOADING -> GOLD to "API: loading"
                ProfileApi.State.ERROR -> 0xFFF87171.toInt() to (if (ProfileApi.configured()) "API: failed" else "API: no key")
                ProfileApi.State.IDLE -> FAINT to "API: not loaded"
            }
            val hovered = f.hover(px + 8, ay - 2, px + SIDEBAR_W - 8, ay + 10)
            if (hovered) f.rect(px + 8, ay - 2, px + SIDEBAR_W - 8, ay + 10, alpha(TEXT, 0x14), 4f)
            f.circle(px + 17, ay + 4, 2.5f, dot)
            f.text(f.ellipsize(label, SIDEBAR_W - 34), px + 25, ay, if (hovered) TEXT else DIM)
            if (hovered) tip = listOf("Hypixel profile API", "§7" + ProfileApi.message, "§8Click to reload.")
            f.onClick(px + 8, ay - 2, px + SIDEBAR_W - 8, ay + 10) { ProfileApi.refresh(maxAgeMs = 0) }
        }

        // Stat pills
        val stats = ItemScanner.cache.stats
        val sy = bottom - 16
        var sx = px + 10
        fun pill(label: String, color: Int) {
            val w = f.width(label) + 10
            f.rect(sx, sy, sx + w, sy + 14, alpha(color, 0x26), 7f)
            f.text(label, sx + 5, sy + 3, color)
            sx += w + 4
        }
        pill("MP " + (stats["MAGICAL_POWER"]?.let { "%,d".format(Locale.US, it) } ?: "?"), 0xFFC4B5FD.toInt())
        pill("Cata " + (stats["CATACOMBS"]?.toString() ?: "?"), 0xFFFCA5A5.toInt())
        if (f.hover(px + 10, sy, sx, sy + 14)) {
            tip = listOf("Your stats", "§7Magical Power: open your Accessory Bag.", "§7Catacombs: shown in the tab list's Dungeons widget.")
        }
    }

    private fun ago(ms: Long): String = when {
        ms < 60_000 -> "just now"
        ms < 3_600_000 -> "${ms / 60_000} min ago"
        ms < 86_400_000 -> "${ms / 3_600_000} h ago"
        else -> "${ms / 86_400_000} days ago"
    }

    // ---------------------------------------------------------------- header: title, favorite, tabs, close

    private fun header(f: Frame, x: Int, y: Int, panelRight: Int) {
        val a = accent(viewing)
        f.textScaled(nice(viewing), x.toFloat(), y.toFloat(), 1.6f, TEXT)
        val titleW = (f.width(nice(viewing)) * 1.6f).roundToInt()

        val isFav = favorite() == viewing
        val label = if (isFav) "★ Favorite" else "☆ Set favorite"
        val bx0 = x + titleW + 8
        val bw = f.width(label) + 12
        val bh = f.hoverAnim("favBtn", bx0, y, bx0 + bw, y + 14)
        val fa = f.anim("favBtnOn", if (isFav) 1f else 0f, 10f)
        f.rect(bx0, y, bx0 + bw, y + 14, lerp(alpha(WHITE, 0x10 + (bh * 0x18).toInt()), alpha(GOLD, 0x30), fa), 7f)
        f.text(label, bx0 + 6, y + 3, lerp(lerp(DIM, TEXT, bh), GOLD, fa))
        f.onClick(bx0, y, bx0 + bw, y + 14) { toggleFavorite(viewing) }
        if (f.hover(bx0, y, bx0 + bw, y + 14)) {
            tip = listOf(if (isFav) "Your favorite class" else "Make ${nice(viewing)} your favorite", "§7The checker opens on your favorite. Click again to unset.")
        }

        val sheet = sheet()
        val sub = when {
            sheet == null -> "No list"
            !sheet.ready -> "List coming soon"
            else -> currentReport()?.let { r ->
                val (m, t) = r.tierTotals[Tier.STARTER] ?: (0 to 0)
                if (t > 0 && m == t) "All starter requirements done" else "$m/$t starter requirements"
            } ?: ""
        }
        f.text(sub, x, y + 19, DIM)
        f.rect(x, y + 32, x + 24, y + 34, a, 1f)

        // Segmented tabs with a sliding highlight
        val tabs = Tab.entries
        val tw = tabs.map { f.width(it.label) + 18 }
        val total = tw.sum() + 6
        val tx0 = panelRight - 34 - total
        f.rect(tx0, y - 1, tx0 + total, y + 19, SURFACE_DEEP, 9f)
        val selIndex = tabs.indexOf(tab)
        val selX = tx0 + 3 + tw.take(selIndex).sum()
        val ax = f.anim("tabX", selX.toFloat(), 16f)
        val aw = f.anim("tabW", tw[selIndex].toFloat(), 16f)
        f.rect(ax, y + 2f, ax + aw, y + 16f, alpha(a, 0x40), 7f)
        f.outline(ax, y + 2f, ax + aw, y + 16f, alpha(a, 0x90), 1f, 7f)
        var tx = tx0 + 3
        tabs.forEachIndexed { i, t ->
            val h = f.hoverAnim("tab$t", tx, y + 2, tx + tw[i], y + 16)
            f.text(t.label, tx + 9, y + 5, if (t == tab) TEXT else lerp(DIM, TEXT, h))
            f.onClick(tx, y + 2, tx + tw[i], y + 16) { switchTab(t) }
            if (f.hover(tx, y + 2, tx + tw[i], y + 16)) tip = listOf(t.label, "§8Shortcut: ${i + 1}")
            tx += tw[i]
        }

        // Close
        val cx = panelRight - 20
        val ch = f.hoverAnim("close", cx - 8, y + 1, cx + 8, y + 17)
        f.circle(cx, y + 9, 8f, lerp(alpha(WHITE, 0x0C), alpha(BAD, 0x40), ch))
        f.textCentered("✕", cx + 1, y + 5, lerp(DIM, BAD, ch))
        f.onClick(cx - 8, y + 1, cx + 8, y + 17) { onClose() }
    }

    // ---------------------------------------------------------------- content area

    private fun content(f: Frame, x: Int, top: Int, w: Int, bottom: Int) {
        val sheet = sheet()
        if (sheet == null || !sheet.ready) {
            comingSoon(f, x, top, w, bottom, sheet)
            return
        }
        val report = currentReport() ?: return

        var areaTop = top
        if (tab == Tab.GEAR) areaTop = tierStrip(f, report, x, top, w) + 8

        val viewH = bottom - areaTop
        var contentH = 0
        f.clip(x - 2, areaTop, x + w + 2, bottom) {
            val start = areaTop - scroll.roundToInt()
            val end = when (tab) {
                Tab.GEAR -> gearList(f, report, x, start, w - 8)
                Tab.LOADOUTS -> loadouts(f, report, x, start, w - 8)
                Tab.PET_RULES -> petRules(f, report, x, start, w - 8)
            }
            contentH = end - start
        }
        maxScroll = max(0, contentH - viewH).toFloat()
        if (scrollTarget > maxScroll) scrollTarget = maxScroll

        // Soft edges where the list scrolls under.
        if (scroll > 1f) f.gradientV(x - 2, areaTop, x + w + 2, areaTop + 10, alpha(PANEL_TOP, 0xC0), alpha(PANEL_TOP, 0))
        if (scroll < maxScroll - 1f) f.gradientV(x - 2, bottom - 10, x + w + 2, bottom, alpha(PANEL_BOTTOM, 0), alpha(PANEL_BOTTOM, 0xE0))

        if (maxScroll > 0f) {
            val trackX = x + w - 3
            val thumbH = max(18f, viewH * viewH / contentH.toFloat())
            val thumbY = areaTop + (viewH - thumbH) * (scroll / maxScroll)
            val h = f.hoverAnim("scrollbar", trackX - 4, areaTop, x + w + 2, bottom)
            f.rect(trackX, thumbY, trackX + 3, thumbY + thumbH, alpha(accent(viewing), 0x60 + (h * 0x60).toInt()), 1.5f)
        }
    }

    private fun comingSoon(f: Frame, x: Int, top: Int, w: Int, bottom: Int, sheet: GearSheet?) {
        val cw = min(w, 280)
        val cx0 = x + (w - cw) / 2
        val lines = (sheet?.intro ?: listOf("No list for this class yet.")).flatMap { f.wrap(it, cw - 32) }
        val ch = 96 + lines.size * 10
        val cy0 = (top + bottom) / 2 - ch / 2
        val a = accent(viewing)
        f.shadow(cx0, cy0, cx0 + cw, cy0 + ch, alpha(a, 0x30), 16f, 12f)
        f.rect(cx0, cy0, cx0 + cw, cy0 + ch, SURFACE, 12f)
        f.circle(cx0 + cw / 2, cy0 + 26, 16f, alpha(a, 0x26))
        f.item(classIcon(viewing), cx0 + cw / 2 - 12, cy0 + 14, 1.5f)
        f.textCentered("${nice(viewing)} list coming soon", cx0 + cw / 2, cy0 + 50, TEXT)
        var y = cy0 + 64
        for (line in lines) {
            f.textCentered(line, cx0 + cw / 2, y, DIM)
            y += 10
        }
        val isFav = favorite() == viewing
        val label = if (isFav) "★ This is your favorite" else "☆ Make it my favorite"
        val bw = f.width(label) + 16
        val bx = cx0 + (cw - bw) / 2
        val h = f.hoverAnim("soonFav", bx, y + 6, bx + bw, y + 22)
        f.rect(bx, y + 6, bx + bw, y + 22, lerp(alpha(a, 0x30), alpha(a, 0x55), h), 8f)
        f.text(label, bx + 8, y + 10, if (isFav) GOLD else TEXT)
        f.onClick(bx, y + 6, bx + bw, y + 22) { toggleFavorite(viewing) }
    }

    /** One card per tier with progress; click one to show only that tier. Then the "Missing only" switch. */
    private fun tierStrip(f: Frame, report: GearReport, x: Int, y: Int, w: Int): Int {
        val gap = 6
        val switchW = 74
        val cardW = (w - switchW - gap * 5) / 5
        val h = 32
        var cx = x
        for (t in Tier.entries) {
            val (met, total) = report.tierTotals[t] ?: (0 to 0)
            val tc = tierColor(t)
            val selected = tierFilter == t
            val hv = f.hoverAnim("tier$t", cx, y, cx + cardW, y + h)
            val sel = f.anim("tierSel$t", if (selected) 1f else 0f)
            f.rect(cx, y, cx + cardW, y + h, lerp(lerp(SURFACE, SURFACE_HOVER, hv), alpha(tc, 0x2A), sel), 8f)
            if (sel > 0.01f) f.outline(cx, y, cx + cardW, y + h, alpha(tc, (sel * 0xB0).toInt()), 1f, 8f)
            f.circle(cx + 8, y + 9, 3f, tc)
            f.text(f.ellipsize(short(t), cardW - 18), cx + 15, y + 5, TEXT)
            val count = "$met/$total"
            f.text(count, cx + 7, y + 18, if (total > 0 && met == total) GOOD else DIM)
            val barX0 = cx + 11 + f.width(count)
            val barX1 = cx + cardW - 7
            if (barX1 > barX0) {
                f.rect(barX0, y + 21, barX1, y + 24, alpha(WHITE, 0x14), 1.5f)
                val p = f.anim("tierP$t", if (total == 0) 0f else met / total.toFloat(), 6f)
                if (p > 0.01f) f.rect(barX0, y + 21, barX0 + (barX1 - barX0) * p, y + 24, tc, 1.5f)
            }
            if (f.hover(cx, y, cx + cardW, y + h)) {
                tip = listOf("${t.dot} ${t.label}", "§7$met of $total done.", if (selected) "§8Click to show everything again." else "§8Click to show only these.")
            }
            f.onClick(cx, y, cx + cardW, y + h) {
                tierFilter = if (selected) null else t
                scrollTarget = 0f
                clickSound()
            }
            cx += cardW + gap
        }

        val sx0 = cx
        val sx1 = x + w
        val hv = f.hoverAnim("missing", sx0, y, sx1, y + h)
        f.rect(sx0, y, sx1, y + h, lerp(SURFACE, SURFACE_HOVER, hv), 8f)
        f.text("Missing", sx0 + 7, y + 6, TEXT)
        f.text("only", sx0 + 7, y + 17, DIM)
        val on = f.anim("missingOn", if (missingOnly) 1f else 0f, 14f)
        val tx0 = sx1 - 30
        val ty0 = y + 11
        f.rect(tx0, ty0, tx0 + 22, ty0 + 11, lerp(alpha(WHITE, 0x22), accent(viewing), on), 5.5f)
        f.circle(tx0 + 5.5f + 11f * on, ty0 + 5.5f, 4f, WHITE)
        f.onClick(sx0, y, sx1, y + h) {
            missingOnly = !missingOnly
            scrollTarget = 0f
            clickSound()
        }
        if (f.hover(sx0, y, sx1, y + h)) tip = listOf("Missing only", "§7Hide lines you've already finished.")
        return y + h
    }

    // ---------------------------------------------------------------- gear tab

    private fun visible(r: EntryResult): Boolean {
        if (r.entry.kind == EntryKind.INFO) return tierFilter == null && !missingOnly
        if (missingOnly && r.complete) return false
        val t = tierFilter ?: return true
        return r.goals.any { it.tier == t && (!missingOnly || !it.met) }
    }

    private fun callout(f: Frame, text: String, x: Int, y: Int, w: Int, bar: Int): Int {
        val lines = f.wrap(text, w - 20)
        val h = lines.size * 10 + 10
        f.rect(x, y, x + w, y + h, alpha(bar, 0x12), 7f)
        f.rect(x, y + 4, x + 2, y + h - 4, alpha(bar, 0x90), 1f)
        lines.forEachIndexed { i, l -> f.text(l, x + 10, y + 5 + i * 10, DIM) }
        return y + h
    }

    private fun gearList(f: Frame, report: GearReport, x: Int, startY: Int, w: Int): Int {
        var y = startY
        if (tierFilter == null && !missingOnly) {
            for (para in report.sheet.intro) y = callout(f, para, x, y, w, accent(viewing)) + 8
        }
        var shown = 0
        for (section in report.sections) {
            val rows = section.entries.filter(::visible)
            if (rows.isEmpty()) continue
            val title = section.section.title.uppercase()
            f.text(title, x + 2, y + 2, FAINT)
            val done = rows.count { it.complete }
            val count = "$done/${rows.size}"
            val cw = f.width(count) + 10
            f.rect(x + w - cw, y, x + w, y + 12, alpha(if (done == rows.size) GOOD else WHITE, 0x18), 6f)
            f.text(count, x + w - cw + 5, y + 2, if (done == rows.size) GOOD else DIM)
            f.rect(x + 8 + f.width(title), y + 6, x + w - cw - 6, y + 7, HAIRLINE)
            y += 17
            for (r in rows) {
                y = entryCard(f, report.sheet, r, x, y, w) + 5
                shown++
            }
            if (tierFilter == null && !missingOnly) {
                for (note in section.section.notes) y = callout(f, note, x, y, w, GOLD) + 5
            }
            y += 10
        }
        if (shown == 0) {
            f.textCentered(if (missingOnly) "Nothing missing here. Nice!" else "Nothing to show.", x + w / 2, y + 30, GOOD)
            y += 60
        }
        return y
    }

    private fun entryCard(f: Frame, sheet: GearSheet, r: EntryResult, x: Int, y: Int, w: Int): Int {
        val e = r.entry
        val textX = x + 46
        val chips = chips(sheet, r)
        val rows = layoutChips(f, chips, textX, x + w - 8)
        val notes = e.note?.let { f.wrap(it, w - 56) } ?: emptyList()
        val h = 26 + rows.size * 15 + notes.size * 10 + if (rows.isEmpty() && notes.isEmpty()) 0 else 4

        val key = "${sheet.clazz}:${e.id}"
        val hv = f.hoverAnim("row$key", x, y, x + w, y + h)
        val status = statusColor(r)
        f.rect(x, y, x + w, y + h, lerp(SURFACE, SURFACE_HOVER, hv), R)
        if (hv > 0.01f) f.outline(x, y, x + w, y + h, alpha(status, (hv * 0x50).toInt()), 1f, R)

        f.circle(x + 13, y + 13, 7f, alpha(status, 0x30))
        f.textCentered(statusGlyph(r), x + 13, y + 9, status)
        f.item(icon(e.icon), x + 25, y + 5)

        val meta = rightText(r)
        val metaW = if (meta.isEmpty()) 0 else f.width(meta) + 14
        val label = f.ellipsize(e.label + if (e.optional) "  (optional)" else "", w - 56 - metaW)
        f.text(label, textX, y + 9, if (r.complete) TEXT else lerp(TEXT, DIM, 0.15f))
        if (meta.isNotEmpty()) {
            f.rect(x + w - metaW + 2, y + 6, x + w - 6, y + 20, alpha(WHITE, 0x0E), 7f)
            f.text(meta, x + w - metaW + 8, y + 9, DIM)
        }
        if (f.hover(x, y, x + w, y + 24)) tip = entryTip(r)

        // A manual line without levels: the whole card is a checkbox.
        if (e.kind == EntryKind.MANUAL && e.steps.isEmpty()) {
            f.onClick(x, y, x + w, y + h) { setTicks(sheet, e.id, if (r.owned) 0 else 1) }
        }

        var cy = y + 25
        for (row in rows) {
            for ((chip, cx) in row) chip(f, chip, cx, cy, key)
            cy += 15
        }
        for (line in notes) {
            f.text(line, textX, cy + 1, FAINT)
            cy += 10
        }
        return y + h
    }

    private fun chip(f: Frame, c: Chip, x: Int, y: Int, rowKey: String) {
        val w = f.width(c.text) + 10
        val hv = f.hoverAnim("chip$rowKey:${c.text}", x, y, x + w, y + 12)
        val fill: Int
        val border: Int
        val text: Int
        when {
            c.warn -> { fill = alpha(BAD, 0x40); border = alpha(BAD, 0xC0); text = BAD }
            c.met -> { fill = alpha(c.color, 0x38 + (hv * 0x20).toInt()); border = alpha(c.color, 0x70); text = lerp(c.color, WHITE, 0.35f) }
            else -> { fill = alpha(BLACK, 0x30 + (hv * 0x20).toInt()); border = alpha(c.color, 0x40 + (hv * 0x50).toInt()); text = alpha(c.color, 0x99 + (hv * 0x50).toInt()) }
        }
        f.rect(x, y, x + w, y + 12, fill, 6f)
        f.outline(x, y, x + w, y + 12, border, 1f, 6f)
        f.text(c.text, x + 5, y + 2, text)
        if (f.hover(x, y, x + w, y + 12)) tip = c.tip
        c.onClick?.let { action -> f.onClick(x, y, x + w, y + 12, action) }
    }

    private fun layoutChips(f: Frame, chips: List<Chip>, x0: Int, x1: Int): List<List<Pair<Chip, Int>>> {
        val rows = mutableListOf<MutableList<Pair<Chip, Int>>>()
        var cx = x0
        for (c in chips) {
            val cw = f.width(c.text) + 10
            if (rows.isEmpty() || (cx + cw > x1 && rows.last().isNotEmpty())) {
                rows += mutableListOf<Pair<Chip, Int>>()
                cx = x0
            }
            rows.last() += c to cx
            cx += cw + 4
        }
        return rows
    }

    private fun statusColor(r: EntryResult): Int = when {
        r.entry.kind == EntryKind.INFO -> DIM
        r.checks.any { it.violated } -> BAD
        r.complete -> GOOD
        r.entry.kind == EntryKind.MANUAL && !r.owned -> DIM
        r.owned || r.stepsMet.any { it } -> WARN
        else -> BAD
    }

    private fun statusGlyph(r: EntryResult): String = when {
        r.entry.kind == EntryKind.INFO -> "•"
        r.checks.any { it.violated } -> "!"
        r.complete -> "✔"
        r.entry.kind == EntryKind.MANUAL && !r.owned -> "○"
        r.owned || r.stepsMet.any { it } -> "◐"
        else -> "✖"
    }

    private fun rightText(r: EntryResult): String = when (r.entry.kind) {
        EntryKind.STAT -> r.value?.let { "%,d".format(Locale.US, it) } ?: "not seen"
        EntryKind.MANUAL -> if (r.entry.steps.isEmpty()) (if (r.owned) "done" else "click to tick") else "click a level"
        EntryKind.PET -> r.match?.pet?.let { "Lvl ${it.level}" + (it.heldItem?.let { h -> " · " + SheetLoader.prettyId(h) } ?: "") } ?: "not seen"
        EntryKind.INFO -> ""
        else -> r.match?.source?.takeIf { it.isNotEmpty() } ?: "not seen"
    }

    private fun entryTip(r: EntryResult): List<String> {
        val out = mutableListOf(r.entry.label)
        val m = r.match
        when {
            r.entry.kind == EntryKind.MANUAL -> out += "§7This can't be read from items, so you tick it yourself."
            r.entry.kind == EntryKind.STAT && r.value == null -> out += when (r.entry.stat) {
                "MAGICAL_POWER" -> "§7Open your Accessory Bag so this can be read."
                "CATACOMBS" -> "§7Turn on the Dungeons widget in your tab list so this can be read."
                else -> "§7Not seen yet."
            }
            m != null -> {
                out += "§7Found: §f${m.name.ifEmpty { m.id }}"
                if (m.source.isNotEmpty()) out += "§7In: §f${m.source}"
                if (m.stars > 0) out += "§7Stars: §6${m.stars}"
            }
            r.entry.kind == EntryKind.ITEM || r.entry.kind == EntryKind.PET ->
                out += "§cNot found yet. §7Reload the API (bottom left) or open the menu it's kept in."
            else -> {}
        }
        r.entry.note?.let { out += "§8$it" }
        return out
    }

    private fun chips(sheet: GearSheet, r: EntryResult): List<Chip> {
        val e = r.entry
        val out = mutableListOf<Chip>()
        val entryTier = e.tier ?: r.goals.firstOrNull()?.tier
        when (e.kind) {
            EntryKind.ITEM, EntryKind.PET -> {
                val own = e.tier
                if (own != null && e.checks.isEmpty()) {
                    out += Chip("${own.dot} ${short(own)}", tierColor(own), r.owned, listOf("${own.dot} ${own.label}", if (r.owned) "§aYou have it." else "§cNot found yet."))
                }
                for (c in r.checks) out += checkChips(c, r.owned, entryTier)
            }
            EntryKind.STAT, EntryKind.LADDER -> e.steps.forEachIndexed { i, s ->
                val t = s.tier ?: e.tier
                val text = s.label ?: "%,d".format(Locale.US, s.min)
                val met = r.stepsMet.getOrElse(i) { false }
                out += Chip(text, tierColor(t), met, listOfNotNull(text + (t?.let { " — ${it.dot} ${it.label}" } ?: ""), if (met) "§aDone." else "§cNot yet."))
            }
            EntryKind.MANUAL -> {
                if (e.steps.isEmpty()) {
                    val t = e.tier
                    out += Chip(
                        (if (r.owned) "✔ " else "☐ ") + (t?.let { short(it) } ?: "Done"), tierColor(t), r.owned,
                        listOfNotNull(t?.let { "${it.dot} ${it.label}" }, if (r.owned) "§aTicked. Click to untick." else "§7Click to tick it."),
                        onClick = { setTicks(sheet, e.id, if (r.owned) 0 else 1) },
                    )
                } else {
                    val ticked = r.value ?: 0
                    e.steps.forEachIndexed { i, s ->
                        val t = s.tier ?: e.tier
                        val met = i < ticked
                        val text = s.label ?: "Level ${i + 1}"
                        out += Chip(
                            (if (met) "✔ " else "") + text, tierColor(t), met,
                            listOfNotNull(text + (t?.let { " — ${it.dot} ${it.label}" } ?: ""), if (met) "§7Click to untick." else "§7Click to tick up to here."),
                            onClick = { setTicks(sheet, e.id, if (ticked == i + 1) i else i + 1) },
                        )
                    }
                }
            }
            EntryKind.INFO -> {}
        }
        return out
    }

    private fun checkChips(c: CheckResult, owned: Boolean, entryTier: Tier?): List<Chip> {
        val check = c.check
        val value = c.value
        val have = when {
            !owned -> "§7You don't have the item yet."
            value == null -> null
            check.type == CheckType.GEMS -> "§7Yours: ${GemQuality.name(value)}"
            check.type == CheckType.STARS -> "§7Yours: $value★"
            else -> "§7Yours: ${check.label} $value"
        }
        if (check.type == CheckType.NO_ENCHANT || check.type == CheckType.NO_FLAG) {
            val bad = owned && c.violated
            return listOf(
                Chip(
                    (if (bad) "✖ " else "") + check.label, if (bad) BAD else DIM, !bad && owned,
                    listOfNotNull(check.label, if (!owned) null else if (bad) "§cYour item has this." else "§aGood, your item doesn't have it.", check.note?.let { "§8$it" }),
                    warn = bad,
                ),
            )
        }
        if (check.steps.isEmpty()) {
            val t = check.tier ?: entryTier
            return listOf(
                Chip(
                    check.label, tierColor(t), c.met[0],
                    listOfNotNull(check.label + (t?.let { " — ${it.dot} ${it.label}" } ?: ""), if (c.met[0]) "§aDone." else have ?: "§cNot on your item.", check.note?.let { "§8$it" }),
                ),
            )
        }
        return check.steps.mapIndexed { i, s ->
            val t = s.tier ?: check.tier ?: entryTier
            val text = s.label ?: if (check.type == CheckType.STARS) "${s.min}★" else "${check.label} ${s.min}"
            Chip(
                text, tierColor(t), c.met[i],
                listOfNotNull(text + (t?.let { " — ${it.dot} ${it.label}" } ?: ""), if (c.met[i]) "§aDone." else have ?: "§cNot yet.", check.note?.let { "§8$it" }),
            )
        }
    }

    // ---------------------------------------------------------------- loadouts + pet rules

    /** Cards in two columns (one when narrow); each goes under the shorter column. */
    private fun masonry(x: Int, y: Int, w: Int, heights: List<Int>, draw: (Int, Int, Int, Int) -> Unit): Int {
        val cols = if (w >= 330) 2 else 1
        val colW = (w - (cols - 1) * 8) / cols
        val colY = IntArray(cols) { y }
        heights.forEachIndexed { i, h ->
            val c = colY.indices.minBy { colY[it] }
            draw(i, x + c * (colW + 8), colY[c], colW)
            colY[c] += h + 8
        }
        return colY.max()
    }

    private fun loadouts(f: Frame, report: GearReport, x: Int, y0: Int, w: Int): Int {
        val ls = report.loadouts
        if (ls.isEmpty()) {
            f.textCentered("No loadouts for this class yet.", x + w / 2, y0 + 30, DIM)
            return y0 + 60
        }
        val heights = ls.map { 44 + it.entries.size * 13 + 6 }
        var end = masonry(x, y0, w, heights) { i, cx, cy, cw ->
            val l = ls[i]
            val h = heights[i]
            val a = accent(viewing)
            val hv = f.hoverAnim("lo$i", cx, cy, cx + cw, cy + h)
            f.rect(cx, cy, cx + cw, cy + h, lerp(SURFACE, SURFACE_HOVER, hv * 0.5f), 10f)
            f.gradientH(cx, cy, cx + cw, cy + 24, alpha(a, 0x30), alpha(a, 0), 10f)
            f.text(l.loadout.name, cx + 10, cy + 8, TEXT)
            val real = l.entries.filter { it.entry.kind != EntryKind.INFO }
            val done = real.count { it.complete }
            val count = "$done/${real.size}"
            val pw = f.width(count) + 10
            f.rect(cx + cw - pw - 8, cy + 6, cx + cw - 8, cy + 18, alpha(if (done == real.size) GOOD else WHITE, 0x1C), 6f)
            f.text(count, cx + cw - pw - 3, cy + 8, if (done == real.size) GOOD else DIM)

            // Which of your own loadouts this is compared with
            val mine = l.mine
            val sub = if (mine != null) "vs your loadout \"${mine.name}\"" else "Open /loadout to compare your own"
            f.text(f.ellipsize(sub, cw - 20), cx + 10, cy + 24, if (mine != null) DIM else FAINT)
            if (f.hover(cx, cy + 22, cx + cw, cy + 34)) {
                tip = if (mine != null) listOf("Compared with your \"${mine.name}\" loadout", "§7Your loadout that matches this one best.", "§8Pieces are matched by name with items the mod has seen.")
                else listOf("Your loadouts", "§7Open /loadout (every page) so the mod can read them.", "§8Until then, lines tick off if you own the item anywhere.")
            }

            var ly = cy + 42
            var lastGroup = ""
            val slotW = 62
            for (r in l.entries) {
                val slot = r.entry.slot ?: ""
                val group = when (slot) {
                    "Necklace", "Cloak", "Belt", "Gloves/Bracelet" -> "eq"
                    "Pet", "HOTM", "HOTF", "Power Stone", "Tuning Template Slot" -> "misc"
                    else -> "armor"
                }
                if (lastGroup.isNotEmpty() && group != lastGroup) f.rect(cx + 10, ly - 2, cx + cw - 10, ly - 1, HAIRLINE)
                lastGroup = group
                val info = r.entry.kind == EntryKind.INFO
                val sc = if (info) (if (r.entry.label == "None") FAINT else 0xFF86EFAC.toInt()) else statusColor(r)
                if (!info) f.circle(cx + 13, ly + 4, 2.5f, sc)
                val slotLabel = when (slot) {
                    "Tuning Template Slot" -> "Tuning"
                    "Gloves/Bracelet" -> "Gloves"
                    else -> slot
                }
                f.text(f.ellipsize(slotLabel, slotW - 4), cx + 20, ly, FAINT)
                f.text(f.ellipsize(r.entry.label, cw - 30 - slotW), cx + 20 + slotW, ly, if (info) sc else TEXT)
                val yours = mine?.slots?.get(slot)
                if (info && yours != null && r.entry.label != "None" && f.hover(cx, ly - 2, cx + cw, ly + 11)) {
                    tip = listOf(r.entry.label, "§7Yours: $yours")
                }
                if (!info && f.hover(cx, ly - 2, cx + cw, ly + 11)) {
                    tip = entryTip(r) + listOfNotNull(yours?.let { "§7In your loadout: §f$it" }) + r.checks.map { c ->
                        (if (c.fullyMet) "§a✔ " else "§c✖ ") + c.check.label + (c.check.steps.lastOrNull()?.label?.let { " $it" } ?: "")
                    }
                }
                ly += 13
            }
        }
        for (note in report.sheet.loadoutNotes) end = callout(f, note, x, end, w, GOLD) + 6
        return end
    }

    private fun petType(equip: String): String = equip.replace(Regex("""\[Lvl \d+]"""), "").trim().uppercase().replace(' ', '_')

    private fun petRules(f: Frame, report: GearReport, x: Int, y0: Int, w: Int): Int {
        val rules = report.sheet.petRules
        if (rules.isEmpty()) {
            f.textCentered("No pet rules for this class yet.", x + w / 2, y0 + 30, DIM)
            var end = y0 + 60
            for (note in report.sheet.petRuleNotes) end = callout(f, note, x, end, w, GOLD) + 6
            return end
        }
        val cols = if (w >= 330) 2 else 1
        val colW = (w - (cols - 1) * 8) / cols
        val bodies = rules.map { rule ->
            val fields = mutableListOf(Triple("WHEN", rule.whenText, TEXT), Triple("EQUIP", rule.equip, 0xFFFDBA74.toInt()))
            rule.heldItem?.let { fields += Triple("HELD ITEM", it, 0xFFD8B4FE.toInt()) }
            rule.except.forEach { fields += Triple("EXCEPT IF", it, 0xFFFDE68A.toInt()) }
            fields.map { (k, v, c) -> Triple(k, f.wrap(v, colW - 84), c) }
        }
        val heights = bodies.map { b -> 32 + b.sumOf { it.second.size * 10 + 3 } + 6 }
        val owned = ItemScanner.gear(emptyMap()).items.mapNotNull { it.pet?.type }.toSet()
        var end = masonry(x, y0, w, heights) { i, cx, cy, cw ->
            val rule = rules[i]
            val h = heights[i]
            val a = accent(viewing)
            val hv = f.hoverAnim("pr$i", cx, cy, cx + cw, cy + h)
            f.rect(cx, cy, cx + cw, cy + h, lerp(SURFACE, SURFACE_HOVER, hv * 0.5f), 10f)
            f.gradientH(cx, cy, cx + cw, cy + 24, alpha(a, 0x30), alpha(a, 0), 10f)
            f.text("${i + 1}", cx + 10, cy + 8, a)
            f.text(rule.title, cx + 22, cy + 8, TEXT)
            val have = petType(rule.equip) in owned
            val badge = if (have) "owned" else "not seen"
            val bw = f.width(badge) + 10
            f.rect(cx + cw - bw - 8, cy + 6, cx + cw - 8, cy + 18, alpha(if (have) GOOD else WHITE, 0x1C), 6f)
            f.text(badge, cx + cw - bw - 3, cy + 8, if (have) GOOD else FAINT)
            if (f.hover(cx, cy, cx + cw, cy + 22)) {
                tip = listOf(rule.equip, if (have) "§aYou have this pet." else "§7Not seen in /pets yet.", "§8Set this up in /autopet. The mod never changes your pet.")
            }
            var ly = cy + 30
            for ((k, lines, c) in bodies[i]) {
                f.text(k, cx + 10, ly, FAINT)
                lines.forEachIndexed { j, l -> f.text(l, cx + 74, ly + j * 10, c) }
                ly += lines.size * 10 + 3
            }
        }
        for (note in report.sheet.petRuleNotes) end = callout(f, note, x, end, w, GOLD) + 6
        return end
    }

    // ---------------------------------------------------------------- tooltip

    private fun drawTooltip(f: Frame, lines: List<String>) {
        val mx = f.mx
        val my = f.my
        val accentLine = alpha(accent(viewing), 0x70)
        f.overlay { g ->
            val font = f.font
            val w = lines.maxOf { font.width(it) } + 16
            val h = lines.size * 10 + 12
            var x = mx + 12
            var y = my - 4
            if (x + w > width - 4) x = mx - w - 8
            if (y + h > height - 4) y = height - h - 4
            if (y < 4) y = 4
            val sh = 0x66000000
            Rounded.emit(g, x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), sh, sh, sh, sh, 7f, 8f, true)
            Rounded.emit(g, x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), 0xF81D2333.toInt(), 0xF81D2333.toInt(), 0xF8141824.toInt(), 0xF8141824.toInt(), 7f, 0f, false)
            Rounded.emit(g, x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), accentLine, accentLine, accentLine, accentLine, 7f, 1f, false)
            lines.forEachIndexed { i, l -> g.text(font, l, x + 8, y + 6 + i * 10, if (i == 0) TEXT else DIM, false) }
        }
    }
}
