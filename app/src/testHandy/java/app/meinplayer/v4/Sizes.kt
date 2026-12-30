package app.meinplayer.v4

// Die gemeinsamen Tests aus src/testV4 laufen hier auf einem Tablet und einem verbreiteten, eher schmalen Handy.

internal const val WIDTH = 800
internal const val HEIGHT = 1280
/** Der grosse Bildschirm: ein Tablet hochkant. */
internal const val INSIDE = "w${WIDTH}dp-h${HEIGHT}dp-320dpi"
internal const val NARROW = 360
internal const val TALL = 780
/** Der kleine: ein Handy. */
internal const val OUTSIDE = "w${NARROW}dp-h${TALL}dp-320dpi"
/** Dasselbe quer. */
internal const val ACROSS = "w${TALL}dp-h${NARROW}dp-320dpi"
