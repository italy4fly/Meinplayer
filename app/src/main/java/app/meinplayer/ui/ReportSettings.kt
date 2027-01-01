package app.meinplayer.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.meinplayer.graph

/** Nur da, wenn wirklich etwas schiefging, und nur für Erwachsene. Von selbst verlässt kein Bericht das Gerät. */
@Composable
fun ReportSettings() {
    val context = LocalContext.current
    val box = context.graph.box
    val any by box.any.collectAsStateWithLifecycle()
    val family by context.graph.user.family.collectAsStateWithLifecycle()
    if (!any || family.active.child) return
    Group("Fehlerbericht") {
        Entry("Fehlerbericht teilen", "Die App ist auf einen Fehler gestossen. Der Bericht zeigt nur, wo im Programm es passiert ist. Zugangsdaten und Adressen sind entfernt. Er wird nur verschickt, wenn du ihn teilst.") { share(context, box.text()) }
        TextButton({ box.clear() }, Modifier.padding(horizontal = 4.dp)) { Text("Löschen") }
    }
}

private fun share(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, "MeinPlayer Fehlerbericht").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(send, "Fehlerbericht teilen")) }
}
