package com.appdroid.auto.car

import android.graphics.Color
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
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.appdroid.auto.Settings
import com.appdroid.auto.mirror.MirrorService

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
    }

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
                "No celular, abra o Appdroid Auto e toque em \"Espelhar tela do celular\". " +
                    "Depois abra o YouTube no celular."
            )
                .setTitle("Espelhar celular")
                .setHeaderAction(Action.BACK)
                .addAction(
                    Action.Builder()
                        .setTitle("Atualizar")
                        .setOnClickListener { invalidate() }
                        .build()
                )
                .build()
        }
        return NavigationTemplate.Builder()
            .setActionStrip(
                ActionStrip.Builder()
                    .addAction(
                        Action.Builder()
                            .setTitle("Voltar")
                            .setOnClickListener { screenManager.pop() }
                            .build()
                    )
                    .build()
            )
            .setBackgroundColor(CarColor.createCustom(Color.BLACK, Color.BLACK))
            .build()
    }

    companion object {
        private const val MAX_PARKED_SPEED_MPS = 1.4f
    }
}
