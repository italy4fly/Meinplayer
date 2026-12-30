package app.meinplayer.v4

// Die gemeinsamen Tests aus src/testV4 laufen hier auf den beiden Bildschirmen des Pixel Fold.

internal const val WIDTH = 852
internal const val HEIGHT = 883
/** Der grosse Bildschirm: aufgeklappt. */
internal const val INSIDE = "w${WIDTH}dp-h${HEIGHT}dp-390dpi"
internal const val NARROW = 411
internal const val TALL = 892
/** Der kleine: zugeklappt. */
internal const val OUTSIDE = "w${NARROW}dp-h${TALL}dp-420dpi"
/** Dasselbe quer. */
internal const val ACROSS = "w${TALL}dp-h${NARROW}dp-420dpi"
