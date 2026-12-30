package app.meinplayer.v4

import android.app.Application
import android.app.job.JobScheduler
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import app.meinplayer.BuildConfig
import app.meinplayer.Graph
import app.meinplayer.graph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Solange die Downloads in Arbeit sind, merkt die normale App nichts davon. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DownloadSwitchTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test fun manifestFollowsTheSwitch() {
        val p = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or PackageManager.GET_PERMISSIONS)
        val found = p.services.orEmpty().map { it.name } + p.receivers.orEmpty().map { it.name } + p.requestedPermissions.orEmpty()
        for (part in listOf("app.meinplayer.downloads.DownloadJob", "app.meinplayer.downloads.DownloadService", "app.meinplayer.downloads.DownloadButtons", "android.permission.RUN_USER_INITIATED_JOBS", "android.permission.FOREGROUND_SERVICE_DATA_SYNC")) assertEquals(part, BuildConfig.DOWNLOADS, part in found)
    }

    @Test fun nothingRunsWithoutTheSwitch() {
        Graph.withDownloads = false
        try { assertNull(app.graph.downloads); assertNull(app.graph.keeper); assertNull(app.graph.player.offline); assertTrue(app.getSystemService(JobScheduler::class.java).allPendingJobs.isEmpty()); assertTrue(!File(app.filesDir, "downloads").exists()) } finally { Graph.withDownloads = BuildConfig.DOWNLOADS }
    }

    @Test fun switchedOnItIsThere() { Graph.withDownloads = true; try { assertNotNull(app.graph.downloads) } finally { Graph.withDownloads = BuildConfig.DOWNLOADS } }
}

/** Und man sieht auch nichts davon. */
@Config(qualifiers = OUTSIDE)
class DownloadHiddenTest : app.meinplayer.AppRobot() {
    @get:org.junit.Rule(order = -1) val off = object : org.junit.rules.ExternalResource() {
        override fun before() { Graph.withDownloads = false }
        override fun after() { Graph.withDownloads = BuildConfig.DOWNLOADS }
    }
    private fun nothing(where: String) = ui.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("Download") { n ->
        val c = n.config
        (c.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }.orEmpty().map { it.text } + c.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription) { null }.orEmpty()).any { "ownload" in it || "herunterladen" in it || "Folgen laden" in it || "WLAN" in it }
    }, useUnmergedTree = true).fetchSemanticsNodes().let { assertTrue("$where: ${it.map { n -> n.config }}", it.isEmpty()) }

    @Test fun nothingToSeeWithoutTheSwitch() {
        login(); val nav = androidx.lifecycle.ViewModelProvider(ui.activity)[app.meinplayer.ui.NavViewModel::class.java]
        fun open(s: app.meinplayer.ui.Screen) { ui.runOnUiThread { nav.open(s) }; ui.waitForIdle() }
        nothing("Start"); runCatching { scrollTo("Downloads") }.let { assertTrue(it.isFailure) }
        open(app.meinplayer.ui.Screen.MovieDetail(2)); waitFor("Blutsbrüder"); nothing("Film")
        open(app.meinplayer.ui.Screen.SeriesDetail(1)); waitFor("Winden"); nothing("Serie")
        open(app.meinplayer.ui.Screen.Settings); waitFor("Wiedergabe"); nothing("Einstellungen")
    }
}
