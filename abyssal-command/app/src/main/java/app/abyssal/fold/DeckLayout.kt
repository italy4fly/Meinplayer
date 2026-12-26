package app.abyssal.fold

import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.window.core.layout.WindowSizeClass
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo

/** Welches der drei Layouts gezeigt wird. Alle Rechtecke in Pixeln relativ zum Fenster. */
sealed interface DeckLayout {
    val label: String
        get() = when (this) {
            is Tabletop -> "Tabletop"
            is Expanded -> if (hinge == null) "Aufgeklappt" else "Buchhaltung"
            Cover -> "Aussendisplay"
        }

    /** Halb geöffnet auf dem Tisch: Sicht oberhalb, Kommandopult unterhalb von [hinge]. */
    data class Tabletop(val hinge: IntRect) : DeckLayout

    /** Innendisplay. [hinge] ist nur in Buchhaltung gesetzt; dann teilt sich das Layout dort in Spalten. */
    data class Expanded(val hinge: IntRect? = null) : DeckLayout

    /** Aussendisplay oder ein ähnlich schmales Fenster. */
    data object Cover : DeckLayout
}

/** Übersteuerung im Pausenmenü, um die Modi ohne Faltgerät zu testen. */
enum class LayoutOverride(val label: String) {
    AUTO("Automatisch"), TABLETOP("Tabletop"), EXPANDED("Aufgeklappt"), COVER("Aussendisplay")
}

val WindowSizeClass.isCompactWindow: Boolean
    get() = !isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND) ||
        !isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)

fun resolveDeckLayout(
    window: IntSize,
    compact: Boolean,
    info: WindowLayoutInfo?,
    override: LayoutOverride,
): DeckLayout {
    val fold = info?.displayFeatures?.filterIsInstance<FoldingFeature>()?.firstOrNull()
    val horizontal = fold?.orientation == FoldingFeature.Orientation.HORIZONTAL
    val halfOpened = fold?.state == FoldingFeature.State.HALF_OPENED
    // Während einer Drehung kann die Falz kurz noch zur alten Fenstergrösse gehören.
    val hinge = fold?.bounds?.let { IntRect(it.left, it.top, it.right, it.bottom) }?.takeIf {
        if (horizontal) it.top > 0 && it.bottom < window.height else it.left > 0 && it.right < window.width
    }
    return when (override) {
        LayoutOverride.COVER -> DeckLayout.Cover
        LayoutOverride.EXPANDED -> DeckLayout.Expanded(hinge.takeIf { halfOpened && !horizontal })
        // Ohne echte waagrechte Falz wird eine in der Fenstermitte angenommen.
        LayoutOverride.TABLETOP -> DeckLayout.Tabletop(
            hinge?.takeIf { horizontal } ?: IntRect(0, window.height / 2, window.width, window.height / 2),
        )
        LayoutOverride.AUTO -> when {
            compact -> DeckLayout.Cover
            halfOpened && horizontal && hinge != null -> DeckLayout.Tabletop(hinge)
            halfOpened && !horizontal -> DeckLayout.Expanded(hinge)
            else -> DeckLayout.Expanded()
        }
    }
}
