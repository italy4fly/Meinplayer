package app.meinplayer.draht;

import android.os.ParcelFileDescriptor;

/** Siehe Source in Wire.kt. */
parcelable Opened {
    @nullable ParcelFileDescriptor data;
    long length = -1;
    @nullable String why;
}
