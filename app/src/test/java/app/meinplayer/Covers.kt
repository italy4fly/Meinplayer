package app.meinplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import coil3.imageDecoderEnabled
import java.io.ByteArrayOutputStream

/** Den neuen Bild-Decoder von Android gibt es ohne Gerät nicht. */
@OptIn(coil3.annotation.DelicateCoilApi::class)
fun DemoServer.showCovers(context: android.content.Context) {
    covers = true
    painter = { a, b ->
        val image = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
        val paint = Paint(1)
        Canvas(image).run {
            drawColor(a); paint.color = 0xFF101014.toInt(); drawRect(0f, 220f, 200f, 300f, paint)
            paint.color = b; drawCircle(120f, 110f, 62f, paint); paint.color = Color.WHITE; drawRect(20f, 240f, 150f, 256f, paint)
        }
        ByteArrayOutputStream().also { image.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
    // Ein breites Szenenbild: Himmel, Sonne, Hügel.
    widePainter = { a, b ->
        val image = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        val paint = Paint(1)
        Canvas(image).run {
            drawColor(a); paint.color = b; drawCircle(450f, 170f, 80f, paint); paint.color = 0xFF16202A.toInt(); drawOval(-100f, 240f, 420f, 520f, paint); drawOval(250f, 270f, 800f, 560f, paint)
        }
        ByteArrayOutputStream().also { image.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
    coil3.SingletonImageLoader.setUnsafe(coil3.ImageLoader.Builder(context).components { add(coil3.network.okhttp.OkHttpNetworkFetcherFactory(callFactory = { context.graph.imageHttp })) }.imageDecoderEnabled(false).build())
}
