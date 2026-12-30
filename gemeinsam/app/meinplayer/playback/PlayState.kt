package app.meinplayer.playback

enum class Status { IDLE, LOADING, PLAYING, PAUSED, ENDED, ERROR }

data class PlayState(
    val item: Playable? = null,
    val status: Status = Status.IDLE,
    /** Name des Fernsehers, falls dort abgespielt wird. */
    val device: String? = null,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val notice: String? = null,
    val error: String? = null,
    /** Zu [error]: Der Anbieter lehnt ab, vermutlich läuft auf einem anderen Gerät etwas. */
    val busy: Boolean = false,
) {
    val casting get() = device != null
    val canSeek get() = item?.isLive == false && durationMs > 0
}
