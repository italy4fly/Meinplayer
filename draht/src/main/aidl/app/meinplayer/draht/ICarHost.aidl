package app.meinplayer.draht;

import android.os.ParcelFileDescriptor;
import app.meinplayer.draht.ICarCallback;
import app.meinplayer.draht.Opened;

/** Was jeder Aufruf bedeutet, steht in Host.kt; die Texte sind die Klassen aus Wire.kt als JSON. Reihenfolge nie ändern, Neues nur hinten anhängen und die Protokollnummer erhöhen. */
interface ICarHost {
    String hello(int protocol, ICarCallback callback);
    String home();
    String rows(String area);
    String movie(int id);
    String episodes(int series, int season, int from, boolean phone);
    String channels(@nullable String group, int from);
    @nullable ParcelFileDescriptor picture(String key, int width);
    String start(String wish);
    String again(String ticket, long at, String hitch);
    Opened open(String ticket, int part, long position, long length);
    String report(String ticket, long at, long duration, String state);
    void stop(@nullable String ticket, long at, long duration, boolean finished);
    String child(String profile);
}
