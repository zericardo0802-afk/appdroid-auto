package com.appdroid.auto.car

import android.app.Presentation
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.view.ViewGroup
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
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.appdroid.auto.R
import com.appdroid.auto.Settings
import com.appdroid.auto.VideoItem

/**
 * Toca o vídeo na tela do carro.
 *
 * Os templates do Android Auto não exibem vídeo. Por isso o app se registra como
 * app de navegação, que recebe uma "surface" (a área de desenho do mapa). O vídeo é
 * desenhado nessa surface por meio de uma tela virtual com um PlayerView dentro.
 */
class PlayerScreen(
    carContext: CarContext,
    private val video: VideoItem,
) : Screen(carContext), DefaultLifecycleObserver {

    private var player: ExoPlayer? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var moving = false

    private val surfaceCallback = object : SurfaceCallback {
        override fun onSurfaceAvailable(container: SurfaceContainer) {
            attachToSurface(container)
        }

        override fun onSurfaceDestroyed(container: SurfaceContainer) {
            detachFromSurface()
        }
    }

    private val speedListener = OnCarDataAvailableListener<Speed> { speed ->
        val value = speed.displaySpeedMetersPerSecond ?: speed.rawSpeedMetersPerSecond
        if (value.status != CarValue.STATUS_SUCCESS) return@OnCarDataAvailableListener
        val metersPerSecond = value.value ?: return@OnCarDataAvailableListener
        val nowMoving = metersPerSecond > MAX_PARKED_SPEED_MPS
        if (nowMoving && !moving) {
            player?.pause()
            CarToast.makeText(
                carContext, "Vídeo pausado: o carro está em movimento.", CarToast.LENGTH_LONG
            ).show()
        }
        moving = nowMoving
        invalidate()
    }

    init {
        lifecycle.addObserver(this)
    }

    override fun onCreate(owner: LifecycleOwner) {
        player = ExoPlayer.Builder(carContext).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            setMediaItem(MediaItem.fromUri(video.uri))
            prepare()
            playWhenReady = true
        }
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(surfaceCallback)
        startSpeedWatch()
    }

    override fun onDestroy(owner: LifecycleOwner) {
        stopSpeedWatch()
        detachFromSurface()
        player?.release()
        player = null
    }

    private fun attachToSurface(container: SurfaceContainer) {
        val surface = container.surface ?: return
        detachFromSurface()
        val displayManager = carContext.getSystemService(DisplayManager::class.java)
        val display = displayManager.createVirtualDisplay(
            "AppdroidAutoVideo",
            container.width,
            container.height,
            container.dpi,
            surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
        )
        virtualDisplay = display

        val p = Presentation(carContext, display.display)
        val playerView = PlayerView(p.context).apply {
            useController = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setBackgroundColor(Color.BLACK)
            setShutterBackgroundColor(Color.BLACK)
            keepScreenOn = true
            player = this@PlayerScreen.player
        }
        p.setContentView(
            playerView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        p.show()
        presentation = p
    }

    private fun detachFromSurface() {
        presentation?.dismiss()
        presentation = null
        virtualDisplay?.release()
        virtualDisplay = null
    }

    private fun startSpeedWatch() {
        if (carContext.carAppApiLevel < 3) return
        if (Settings.allowInMotion(carContext)) return
        try {
            carContext.getCarService(CarHardwareManager::class.java).carInfo
                .addSpeedListener(ContextCompat.getMainExecutor(carContext), speedListener)
        } catch (e: Exception) {
            // Velocidade indisponível neste carro ou sem permissão.
        }
    }

    private fun stopSpeedWatch() {
        if (carContext.carAppApiLevel < 3) return
        try {
            carContext.getCarService(CarHardwareManager::class.java).carInfo
                .removeSpeedListener(speedListener)
        } catch (e: Exception) {
        }
    }

    private fun togglePlay() {
        val p = player ?: return
        if (p.isPlaying) {
            p.pause()
        } else if (moving) {
            CarToast.makeText(
                carContext, "Disponível só com o carro parado.", CarToast.LENGTH_LONG
            ).show()
        } else {
            p.play()
        }
        invalidate()
    }

    private fun seekBy(deltaMs: Long) {
        val p = player ?: return
        p.seekTo((p.currentPosition + deltaMs).coerceAtLeast(0))
    }

    private fun icon(res: Int) =
        CarIcon.Builder(IconCompat.createWithResource(carContext, res)).build()

    override fun onGetTemplate(): Template {
        val actions = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle("Voltar")
                    .setOnClickListener { screenManager.pop() }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setIcon(icon(R.drawable.ic_rewind))
                    .setOnClickListener { seekBy(-10_000) }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setIcon(icon(R.drawable.ic_play_pause))
                    .setOnClickListener { togglePlay() }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setIcon(icon(R.drawable.ic_forward))
                    .setOnClickListener { seekBy(10_000) }
                    .build()
            )
            .build()

        return NavigationTemplate.Builder()
            .setActionStrip(actions)
            .setBackgroundColor(CarColorBlack)
            .build()
    }

    companion object {
        /** Acima de ~5 km/h o carro é considerado em movimento. */
        private const val MAX_PARKED_SPEED_MPS = 1.4f
        private val CarColorBlack = androidx.car.app.model.CarColor.createCustom(
            Color.BLACK, Color.BLACK
        )
    }
}
