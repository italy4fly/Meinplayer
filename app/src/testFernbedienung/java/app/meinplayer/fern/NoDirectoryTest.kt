package app.meinplayer.fern

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Die Fernbedienung sucht nicht in Filmen: Das grosse Genreverzeichnis hat in ihr nichts verloren. */
@RunWith(RobolectricTestRunner::class)
class NoDirectoryTest {
    @Test fun `das Genreverzeichnis ist nicht dabei`() = assertFalse("filme.bin" in ApplicationProvider.getApplicationContext<Application>().assets.list("").orEmpty())
}
