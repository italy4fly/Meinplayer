package app.abyssal

import app.abyssal.game.GameEvent
import app.abyssal.game.GameState

class FakeFeedback : Feedback {
    val events = mutableListOf<GameEvent>()
    var clicks = 0
    override fun event(event: GameEvent) { events += event }
    override fun click() { clicks++ }
    override fun ambience(state: GameState) = Unit
    override fun configure(settings: Settings) = Unit
    override fun resume() = Unit
    override fun suspend() = Unit
}
