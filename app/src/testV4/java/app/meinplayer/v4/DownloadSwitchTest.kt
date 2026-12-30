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
