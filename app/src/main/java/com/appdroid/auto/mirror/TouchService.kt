package com.appdroid.auto.mirror

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.provider.Settings
import android.view.Display
import android.view.accessibility.AccessibilityEvent

/**
 * Serviço de acessibilidade que "toca" na tela do celular.
 * Recebe toques feitos na central (já convertidos para a posição no celular)
 * e os reproduz com gestos do sistema.
 */
class TouchService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    private fun stroke(path: Path, durationMs: Long) {
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        dispatchGesture(gesture, null, null)
    }

    companion object {
        private var instance: TouchService? = null

        val isEnabled: Boolean get() = instance != null

        /** O usuário ligou o serviço nas configurações de acessibilidade? */
        fun isEnabledInSettings(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return enabled.split(':').any {
                it.equals("${context.packageName}/${TouchService::class.java.name}", ignoreCase = true) ||
                    it.equals("${context.packageName}/.mirror.TouchService", ignoreCase = true)
            }
        }

        /** Tamanho real da tela do celular na orientação atual. */
        @Suppress("DEPRECATION")
        fun phoneScreenSize(context: Context): Point {
            val display = context.getSystemService(DisplayManager::class.java)
                .getDisplay(Display.DEFAULT_DISPLAY)
            return Point().also { display.getRealSize(it) }
        }

        fun tap(x: Float, y: Float) {
            val s = instance ?: return
            s.stroke(Path().apply { moveTo(x, y) }, 50)
        }

        fun swipe(fromX: Float, fromY: Float, toX: Float, toY: Float, durationMs: Long) {
            val s = instance ?: return
            s.stroke(Path().apply { moveTo(fromX, fromY); lineTo(toX, toY) }, durationMs)
        }

        fun back() { instance?.performGlobalAction(GLOBAL_ACTION_BACK) }
        fun home() { instance?.performGlobalAction(GLOBAL_ACTION_HOME) }
    }
}
