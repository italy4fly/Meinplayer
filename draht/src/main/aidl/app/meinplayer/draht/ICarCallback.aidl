package app.meinplayer.draht;

/** Siehe Ear in Host.kt. Neues nur hinten anhängen. */
oneway interface ICarCallback {
    void ended(String ticket, String no);
    void changed();
}
