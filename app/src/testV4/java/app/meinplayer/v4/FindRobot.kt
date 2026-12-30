package app.meinplayer.v4

import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import androidx.window.testing.layout.FoldingFeature
import androidx.window.testing.layout.WindowLayoutInfoPublisherRule
import app.meinplayer.AppRobot
import app.meinplayer.BuildConfig
import app.meinplayer.Finder
import app.meinplayer.Graph
import app.meinplayer.core.ProgramGuide
import app.meinplayer.core.search.Collector
import app.meinplayer.downloads.Net
import app.meinplayer.downloads.nets
import app.meinplayer.ui.NavViewModel
import app.meinplayer.ui.Tab
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/** Bedient die neue Suche. Gesammelt wird hier nichts: Was über Titel bekannt ist, bestimmt jeder Test selbst. */
abstract class FindRobot : AppRobot() {
    override val guides = listOf(ProgramGuide.Feed(server.guide, "DE"))
    private val net = MutableStateFlow(Net(true, wifi = true, metered = false))
    @get:Rule(order = -1) val on = object : ExternalResource() {
        override fun before() { Graph.withSearch = true; Graph.netFactory = { net }; Finder.collectorFactory = { s, next, ask -> Collector(s, next, ask, perDay = 0) } }
        override fun after() { Graph.withSearch = BuildConfig.SEARCH; Graph.netFactory = ::nets; Finder.collectorFactory = { s, next, ask -> Collector(s, next, ask) } }
    }
    @get:Rule(order = -2) val hinge = WindowLayoutInfoPublisherRule()
    protected val nav get() = ViewModelProvider(ui.activity)[NavViewModel::class.java]
    protected val finder get() = graph.finder!!

    protected fun main(block: () -> Unit) { ui.runOnUiThread(block); ui.waitForIdle() }
    protected fun <T> await(block: suspend () -> T): T { val j = graph.scope.async { block() }; until { j.isCompleted }; return runBlocking { j.await() } }
    protected fun seen(text: String) = ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes(false).isNotEmpty() || ui.onAllNodesWithContentDescription(text, substring = true).fetchSemanticsNodes(false).isNotEmpty()
    private fun eventually(what: String, ok: () -> Boolean) = try { until(ok) } catch (e: Throwable) { runCatching { shot("fehler-suche") }; throw AssertionError("Nicht eingetreten: $what", e) }
    protected fun shows(text: String) = eventually("„$text“ sichtbar") { seen(text) }
    protected fun gone(text: String) = eventually("„$text“ weg") { !seen(text) }
    /** Lässt Bewegungen, Bilder und Rechnungen zur Ruhe kommen. */
    protected fun settle() { repeat(12) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)); Thread.sleep(15) }; ui.waitForIdle() }

    protected fun flat() { hinge.overrideWindowLayoutInfo(WindowLayoutInfo(listOf(FoldingFeature(ui.activity, state = FoldingFeature.State.FLAT, orientation = FoldingFeature.Orientation.VERTICAL)))); ui.waitForIdle() }
    protected fun turn(size: String) { RuntimeEnvironment.setQualifiers(size); ui.activityRule.scenario.recreate(); ui.waitForIdle() }
    protected fun begin(wide: Boolean = false) {
        server.guideTitles = listOf("Tatort: Das Haus am See", "Tagesschau", "Der Bergdoktor", "Quiz am Abend")
        login(); if (wide && BuildConfig.HINGE) flat()
        until { graph.repository.programGuide.state.value.let { it.loadedAt > 0 && !it.loading } }
    }
    /** Öffnet die Seiten einiger Filme: Danach weiss die App, wer mitspielt. */
    protected fun learn(vararg ids: Int) { ids.forEach { await { graph.repository.movieDetails(it) } }; until { finder.known >= ids.size } }

    protected fun toSearch() { main { nav.select(Tab.SEARCH) } }
    protected fun type(text: String) { if (nav.tab != Tab.SEARCH) toSearch(); ui.onNode(hasSetTextAction()).performTextReplacement(text); ui.waitForIdle() }
    protected fun click(text: String) { ui.onAllNodes((hasText(text, substring = true) or hasContentDescription(text, substring = true)) and hasClickAction()).onLast().performClick(); ui.waitForIdle() }
    protected fun clickFirst(text: String) { ui.onAllNodes((hasText(text, substring = true) or hasContentDescription(text, substring = true)) and hasClickAction() and !hasSetTextAction()).onFirst().performClick(); ui.waitForIdle() }
    protected fun back() { ui.runOnUiThread { ui.activity.onBackPressedDispatcher.onBackPressed() }; ui.waitForIdle() }
    private val vertical = hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
    protected fun reach(text: String) { ui.onAllNodes(vertical).onLast().performScrollToNode(hasText(text, substring = true)); ui.waitForIdle() }
    /** Schiebt weiter, bis das Gesuchte über der Leiste unten steht statt darunter. */
    protected fun lift() { ui.onAllNodes(vertical).onLast().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 320f) }; settle() }
    /** Alles, was auf dem Bildschirm steht. */
    protected fun words(): List<String> = ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes(false).flatMap { it.config[SemanticsProperties.Text].map { t -> t.text } }
}
