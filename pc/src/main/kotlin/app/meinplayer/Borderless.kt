package app.meinplayer

import com.sun.jna.Pointer
import com.sun.jna.platform.win32.BaseTSD.LONG_PTR
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.platform.win32.WinUser

/**
 * Vollbild unter Windows: dasselbe Fenster ohne Rahmen, so groß wie der Bildschirm.
 * Der Weg über Java blendet es aus und wieder ein; dabei stürzt Direct3D auf neueren Windows-Versionen ab.
 */
class Borderless(private val handle: () -> Long) {
    private var before: Long? = null

    fun set(on: Boolean) {
        val api = User32.INSTANCE
        val window = HWND(Pointer(handle()))
        if (on) {
            if (before != null) return
            val style = api.GetWindowLongPtr(window, WinUser.GWL_STYLE).toLong()
            val screen = WinUser.MONITORINFO()
            if (!api.GetMonitorInfo(api.MonitorFromWindow(window, WinUser.MONITOR_DEFAULTTONEAREST), screen).booleanValue()) return
            before = style
            api.SetWindowLongPtr(window, WinUser.GWL_STYLE, LONG_PTR(style and FRAME.inv()).toPointer())
            screen.rcMonitor.run { api.SetWindowPos(window, null, left, top, right - left, bottom - top, WinUser.SWP_FRAMECHANGED or WinUser.SWP_NOZORDER) }
        } else {
            val style = before ?: return
            before = null
            api.SetWindowLongPtr(window, WinUser.GWL_STYLE, LONG_PTR(style).toPointer())
            api.SetWindowPos(window, null, 0, 0, 0, 0, WinUser.SWP_FRAMECHANGED or WinUser.SWP_NOZORDER or WinUser.SWP_NOMOVE or WinUser.SWP_NOSIZE)
        }
    }

    private companion object { const val FRAME = (WinUser.WS_CAPTION or WinUser.WS_THICKFRAME).toLong() }
}
