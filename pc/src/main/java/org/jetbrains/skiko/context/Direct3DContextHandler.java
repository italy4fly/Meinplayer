package org.jetbrains.skiko.context;

import app.meinplayer.Drawing;
import app.meinplayer.Log;
import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.PointerByReference;
import java.lang.ref.Reference;
import org.jetbrains.skia.DirectContext;
import org.jetbrains.skia.PixelGeometry;
import org.jetbrains.skia.Surface;
import org.jetbrains.skia.SurfaceProps;
import org.jetbrains.skia.impl.NativeKt;
import org.jetbrains.skiko.RenderException;
import org.jetbrains.skiko.SkiaLayer;
import org.jetbrains.skiko.redrawer.Direct3DRedrawer;

/**
 * Ersetzt die gleichnamige Klasse aus Skiko 0.9.37 (Apache 2.0, JetBrains); das Programm steht im Klassenpfad vor der Bibliothek.
 * Das Original prüft nicht, ob Windows nach einer neuen Fenstergröße neue Bildpuffer hergibt. Tut es das nicht, stürzt die ganze App ab.
 * Hier wird es noch einmal versucht und sonst ein neues Fenster geöffnet.
 * Beim Wechsel von Skiko prüfen, ob das noch nötig ist: Die Abstände unten gelten nur für diese Version.
 */
public final class Direct3DContextHandler extends ContextBasedContextHandler {
    private static final int BUFFERS = 2;
    /** Wo Skiko in seiner Beschreibung der Grafikkarte die Kette der Bildpuffer ablegt. */
    private static final int SWAP_CHAIN = 0x38;
    private static final int RELEASE = 0x10, GET_BUFFER = 0x48, RESIZE_BUFFERS = 0x68;
    private static final int BGRA = 28;

    private final SkiaLayer window;
    private final Surface[] surfaces = new Surface[BUFFERS];
    private int width, height, resized;

    public Direct3DContextHandler(SkiaLayer layer) { super(layer, "Direct3D"); window = layer; }

    private Direct3DRedrawer redrawer() { return (Direct3DRedrawer) window.getRedrawer$skiko(); }

    @Override protected DirectContext makeContext() { return redrawer().makeContext(); }

    @Override protected void initCanvas() {
        DirectContext context = getContext();
        if (context == null) return;
        float scale = window.getContentScale();
        int w = Math.max(1, (int) (window.getWidth() * scale)), h = Math.max(1, (int) (window.getHeight() * scale));
        if (w != width || h != height || surfaces[0] == null) {
            width = w;
            height = h;
            disposeCanvas();
            // Erst wenn die Grafikkarte fertig ist, gibt sie die alten Puffer wirklich frei.
            context.flush();
            context.submit(true);
            boolean first = redrawer().changeSize(w, h);
            if (!first) check(context);
            try {
                for (int i = 0; i < BUFFERS; i++) surfaces[i] = redrawer().makeSurface(NativeKt.getPtr(context), w, h, new SurfaceProps(false, window.getPixelGeometry()), i);
            } finally { Reference.reachabilityFence(context); }
            if (first) redrawer().initFence();
        }
        Surface now = surfaces[redrawer().getBufferIndex()];
        setSurface(now);
        setCanvas(now.getCanvas());
    }

    private void check(DirectContext context) {
        Pointer chain = chain();
        boolean pretend = Integer.getInteger("meinplayer.grafikfehler", 0) == ++resized;
        if (!pretend && usable(chain)) return;
        int answer = 0;
        for (int n = 1; n <= 4 && !pretend; n++) {
            context.submit(true);
            try { Thread.sleep(10L * n); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            answer = call(chain, RESIZE_BUFFERS, BUFFERS, width, height, BGRA, 0);
            if (answer >= 0 && usable(chain)) { Log.INSTANCE.write("Bildpuffer erst beim " + (n + 1) + ". Mal, " + width + "x" + height); return; }
        }
        Log.INSTANCE.write("Keine Bildpuffer für " + width + "x" + height + ": " + Integer.toHexString(answer) + ". Direct3D wird abgelöst.");
        Drawing.INSTANCE.failed();
        throw new RenderException("Keine Bildpuffer", null);
    }

    private Pointer chain() {
        try {
            java.lang.reflect.Field device = Direct3DRedrawer.class.getDeclaredField("device");
            device.setAccessible(true);
            return new Pointer(device.getLong(redrawer())).getPointer(SWAP_CHAIN);
        } catch (ReflectiveOperationException e) { throw new RenderException("Unbekannte Fassung von Skiko", e); }
    }

    private static boolean usable(Pointer chain) {
        for (int i = 0; i < BUFFERS; i++) {
            PointerByReference buffer = new PointerByReference();
            if (call(chain, GET_BUFFER, i, RESOURCE, buffer) < 0 || buffer.getValue() == null) return false;
            call(buffer.getValue(), RELEASE);
        }
        return true;
    }

    /** Ruft eine Methode eines COM-Objekts auf. */
    private static int call(Pointer object, int method, Object... arguments) {
        Object[] all = new Object[arguments.length + 1];
        all[0] = object;
        System.arraycopy(arguments, 0, all, 1, arguments.length);
        return Function.getFunction(object.getPointer(0).getPointer(method)).invokeInt(all);
    }

    /** Kennung von ID3D12Resource. */
    private static final Memory RESOURCE = new Memory(16);
    static {
        RESOURCE.setInt(0, 0x696442be);
        RESOURCE.setShort(4, (short) 0xa72e);
        RESOURCE.setShort(6, (short) 0x4059);
        RESOURCE.write(8, new byte[] {(byte) 0xbc, 0x79, 0x5b, 0x5c, (byte) 0x98, 0x04, 0x0f, (byte) 0xad}, 0, 8);
    }

    @Override protected void flush() {
        DirectContext context = getContext();
        Surface surface = getSurface();
        if (context == null || surface == null) return;
        try { flush(NativeKt.getPtr(context), NativeKt.getPtr(surface)); } finally { Reference.reachabilityFence(context); Reference.reachabilityFence(surface); }
    }

    @Override protected void disposeCanvas() {
        for (int i = 0; i < BUFFERS; i++) if (surfaces[i] != null) { surfaces[i].close(); surfaces[i] = null; }
    }

    @Override public String rendererInfo() { return super.rendererInfo() + "Video card: " + redrawer().getAdapterName() + "\n"; }

    private native void flush(long context, long surface);
}
