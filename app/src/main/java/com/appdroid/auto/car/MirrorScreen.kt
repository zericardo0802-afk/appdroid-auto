package com.appdroid.auto.car

import android.graphics.Color
import android.os.Handler
import android.os.Looper
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.hardware.CarHardwareManager
import androidx.car.app.hardware.common.CarValue
import androidx.car.app.hardware.common.OnCarDataAvailableListener
import androidx.car.app.hardware.info.Speed
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.appdroid.auto.R
import com.appdroid.auto.Settings
import com.appdroid.auto.mirror.AutoAccessibility
import com.appdroid.auto.mirror.MirrorService
import com.appdroid.auto.mirror.TouchService
import kotlin.math.abs
import kotlin.math.hypot

/** Mostra na central o que está na tela do celular (YouTube, por exemplo). */
class MirrorScreen(carContext: CarContext) : Screen(carContext), DefaultLifecycleObserver {

    private var container: SurfaceContainer? = null
    private var moving = false

    private val onMirrorChanged: () -> Unit = {
        container?.let { show(it) }
        invalidate()
    }

    private val surfaceCallback = object : SurfaceCallback {
        override fun onSurfaceAvailable(c: SurfaceContainer) {
            container = c
            show(c)
        }

        override fun onSurfaceDestroyed(c: SurfaceContainer) {
            container = null
            MirrorService.detach(forget = true)
        }

        override fun onClick(x: Float, y: Float) {
            if (!checkTouchReady()) return
            val p = toPhone(x, y) ?: return
            TouchService.tap(p.first, p.second)
        }

        override fun onScroll(distanceX: Float, distanceY: Float) {
            if (!TouchService.isEnabled) return
            scrollX += distanceX
            scrollY += distanceY
            handler.removeCallbacks(flushScroll)
            handler.postDelayed(flushScroll, 120)
        }

        override fun onFling(velocityX: Float, velocityY: Float) {
            if (!TouchService.isEnabled) return
            handler.removeCallbacks(flushScroll)
            scrollX = 0f
            scrollY = 0f
            val speed = hypot(velocityX, velocityY)
            if (speed < 1f) return
            // Arrasto rápido no sentido do movimento do dedo.
            val length = 0.35f * minOf(phoneW(), phoneH())
            swipeFromCenter(velocityX / speed * length, velocityY / speed * length, 90)
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var scrollX = 0f
    private var scrollY = 0f
    private var inPanMode = false
    private var warnedTouch = false

    /** Junta os pequenos arrastos da central num único arrasto no celular. */
    private val flushScroll = Runnable {
        val c = container
        val sx = scrollX
        val sy = scrollY
        scrollX = 0f
        scrollY = 0f
        if (c == null || (abs(sx) < 2 && abs(sy) < 2)) return@Runnable
        val scale = scale(c)
        // distanceX/Y é o quanto o conteúdo andou ao contrário do dedo.
        swipeFromCenter(-sx / scale, -sy / scale, 300)
    }

    private fun phoneW() = TouchService.phoneScreenSize(carContext).x.toFloat()
    private fun phoneH() = TouchService.phoneScreenSize(carContext).y.toFloat()

    private fun scale(c: SurfaceContainer): Float =
        minOf(c.width / phoneW(), c.height / phoneH())

    /** Converte um ponto da central para o ponto correspondente na tela do celular. */
    private fun toPhone(x: Float, y: Float): Pair<Float, Float>? {
        val c = container ?: return null
        val pw = phoneW()
        val ph = phoneH()
        val s = scale(c)
        val offX = (c.width - pw * s) / 2f
        val offY = (c.height - ph * s) / 2f
        val px = (x - offX) / s
        val py = (y - offY) / s
        if (px < 0 || py < 0 || px > pw || py > ph) return null // toque na borda preta
        return px to py
    }

    private fun swipeFromCenter(dx: Float, dy: Float, durationMs: Long) {
        val cx = phoneW() / 2f
        val cy = phoneH() / 2f
        val tx = (cx + dx).coerceIn(1f, phoneW() - 1f)
        val ty = (cy + dy).coerceIn(1f, phoneH() - 1f)
        TouchService.swipe(cx, cy, tx, ty, durationMs)
    }

    private fun checkTouchReady(): Boolean {
        if (TouchService.isEnabled) return true
        if (!warnedTouch) {
            warnedTouch = true
            CarToast.makeText(
                carContext,
                "Para tocar pela central, ative \"Toque pela central\" no app do celular.",
                CarToast.LENGTH_LONG,
            ).show()
        }
        return false
    }

    private fun icon(res: Int) =
        CarIcon.Builder(IconCompat.createWithResource(carContext, res)).build()

    private val speedListener = OnCarDataAvailableListener<Speed> { speed ->
        val value = speed.displaySpeedMetersPerSecond
        if (value.status != CarValue.STATUS_SUCCESS) return@OnCarDataAvailableListener
        val mps = value.value ?: return@OnCarDataAvailableListener
        val nowMoving = mps > MAX_PARKED_SPEED_MPS
        if (nowMoving != moving) {
            moving = nowMoving
            if (moving) {
                CarToast.makeText(
                    carContext, "Imagem oculta: o carro está em movimento.", CarToast.LENGTH_LONG
                ).show()
            }
            container?.let { show(it) }
        }
    }

    init {
        lifecycle.addObserver(this)
    }

    override fun onCreate(owner: LifecycleOwner) {
        AutoAccessibility.ensureEnabled(carContext)
        if (!MirrorService.isActive) MirrorService.notifyStartNeeded(carContext)
        MirrorService.addListener(onMirrorChanged)
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(surfaceCallback)
        if (carContext.carAppApiLevel >= 3 && !Settings.allowInMotion(carContext)) {
            try {
                carContext.getCarService(CarHardwareManager::class.java).carInfo
                    .addSpeedListener(ContextCompat.getMainExecutor(carContext), speedListener)
            } catch (e: Exception) {
            }
        }
    }

    override fun onDestroy(owner: LifecycleOwner) {
        handler.removeCallbacks(flushScroll)
        MirrorService.removeListener(onMirrorChanged)
        MirrorService.detach(forget = true)
        if (carContext.carAppApiLevel >= 3) {
            try {
                carContext.getCarService(CarHardwareManager::class.java).carInfo
                    .removeSpeedListener(speedListener)
            } catch (e: Exception) {
            }
        }
    }

    private fun show(c: SurfaceContainer) {
        val surface = c.surface ?: return
        if (moving) {
            MirrorService.detach(forget = false)
        } else {
            MirrorService.attach(carContext, surface, c.width, c.height, c.dpi)
        }
    }

    override fun onGetTemplate(): Template {
        if (!MirrorService.isActive) {
            return MessageTemplate.Builder(
                "No celular, toque na notificação do Appdroid Auto (ou abra o app) e depois em " +
                    "\"Começar agora\". A imagem aparece aqui sozinha."
            )
                .setTitle("Espelhar celular")
                .setHeaderAction(Action.APP_ICON)
                .addAction(
                    Action.Builder()
                        .setTitle("Vídeos")
                        .setOnClickListener { screenManager.push(VideoListScreen(carContext)) }
                        .build()
                )
                .build()
        }
        val actions = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle("Vídeos")
                    .setOnClickListener { screenManager.push(VideoListScreen(carContext)) }
                    .build()
            )
        if (TouchService.isEnabled) {
            actions.addAction(
                Action.Builder()
                    .setIcon(icon(R.drawable.ic_phone_back))
                    .setOnClickListener { TouchService.back() }
                    .build()
            )
            actions.addAction(
                Action.Builder()
                    .setIcon(icon(R.drawable.ic_phone_home))
                    .setOnClickListener { TouchService.home() }
                    .build()
            )
        }
        val builder = NavigationTemplate.Builder()
            .setActionStrip(actions.build())
            .setBackgroundColor(CarColor.createCustom(Color.BLACK, Color.BLACK))
        if (TouchService.isEnabled && carContext.carAppApiLevel >= 2) {
            // Botão "mover": o Android Auto só envia arrastos no modo de movimento.
            builder.setMapActionStrip(ActionStrip.Builder().addAction(Action.PAN).build())
            builder.setPanModeListener { inPanMode = it }
        }
        return builder.build()
    }

    companion object {
        private const val MAX_PARKED_SPEED_MPS = 1.4f
    }
}
