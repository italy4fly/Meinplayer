package app.meinplayer.v4

import app.meinplayer.BuildConfig
import org.junit.Assume.assumeTrue

/** Aufgestellt wie ein Laptop kann nur ein Gerät mit Scharnier dastehen: In der Handy-App gibt es dazu nichts zu prüfen. */
internal fun needsHinge() = assumeTrue("Nur mit Scharnier", BuildConfig.HINGE)

/** Die Mitte des grossen Bildschirms: Dort liegt das Scharnier, und ohne eines trennen sich dort die Spalten. */
internal const val SEAM = WIDTH / 2

/** Mitten in einem Test: Was danach kommt, gilt auch ohne Scharnier und soll dort nicht ausfallen. */
internal inline fun onHinge(part: () -> Unit) { if (BuildConfig.HINGE) part() }

/** So nennt sich dieses Gerät den anderen gegenüber, wenn es einen Zugang übernimmt. */
internal val HERE = if (BuildConfig.HINGE) "dem Fold" else "dem Tablet"
