package app.meinplayer.car

import app.meinplayer.draht.Host
import app.meinplayer.draht.HostRules
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Die echte Haupt-App hält sich an dieselben Regeln wie die erfundene in den Tests der Auto-App. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-420dpi")
class CarHostRulesTest : HostRules() {
    private val robot = object : CarRobot() { val content get() = video("/movie/anna/geheim/2.mkv") }
    @get:Rule(order = -1) val on = robot.on
    @get:Rule(order = 0) val fakes = robot.fakes
    @get:Rule(order = 1) val ui = robot.ui

    @Before fun begin() = robot.arrive()
    @After fun end() { robot.leave(); robot.rest(); robot.tearDown() }

    override val host: Host get() = robot.host
    override val film = "movie:2"
    override val bytes get() = robot.content
    override val channel = "live:zdf"
    override fun <T> ask(what: Host.() -> T): T = robot.ask(what)
}
