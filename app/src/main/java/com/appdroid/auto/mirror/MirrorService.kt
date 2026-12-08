package com.appdroid.auto.mirror

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Surface
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.appdroid.auto.MainActivity
import com.appdroid.auto.R

/**
 * Mantém a captura da tela do celular ativa e a desenha na surface do carro.
 *
 * No Android 14+ cada autorização de captura só pode criar uma tela virtual.
 * Por isso a tela virtual é criada uma vez e só trocamos a surface de destino
 * quando a tela do carro aparece, some ou muda de tamanho.
 */
class MirrorService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopMirroring()
            return START_NOT_STICKY
        }

        startForegroundCompat()

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        @Suppress("DEPRECATION")
        val data: Intent? = intent?.getParcelableExtra(EXTRA_DATA)
        if (data == null) {
            stopMirroring()
            return START_NOT_STICKY
        }

        val manager = getSystemService(MediaProjectionManager::class.java)
        val mp = manager.getMediaProjection(resultCode, data)
        if (mp == null) {
            stopMirroring()
            return START_NOT_STICKY
        }
        projection?.stop()
        projection = mp
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                releaseDisplay()
                projection = null
                listeners.forEach { it() }
                ServiceCompat.stopForeground(this@MirrorService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }, Handler(Looper.getMainLooper()))
        getSystemService(NotificationManager::class.java).cancel(START_NOTIFICATION_ID)
        listeners.forEach { it() }
        // Se o carro já estiver mostrando a tela de espelhamento, conecta agora.
        target?.let { attach(this, it.surface, it.width, it.height, it.dpi) }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        projection?.stop()
        projection = null
        releaseDisplay()
        super.onDestroy()
    }

    private fun stopMirroring() {
        projection?.stop()
        projection = null
        releaseDisplay()
        listeners.forEach { it() }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startForegroundCompat() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Espelhamento", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, MirrorService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_play_pause)
            .setContentTitle("Appdroid Auto")
            .setContentText("Espelhando a tela do celular no carro")
            .setContentIntent(open)
            .addAction(0, "Parar", stop)
            .setOngoing(true)
            .build()
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification,
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0,
        )
    }

    data class Target(val surface: Surface, val width: Int, val height: Int, val dpi: Int)

    companion object {
        private const val CHANNEL = "mirror"
        private const val NOTIFICATION_ID = 42
        private const val ACTION_STOP = "com.appdroid.auto.STOP_MIRROR"
        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_DATA = "data"

        private var projection: MediaProjection? = null
        private var display: VirtualDisplay? = null
        private var target: Target? = null
        private val listeners = mutableSetOf<() -> Unit>()

        val isActive: Boolean get() = projection != null

        fun addListener(l: () -> Unit) { listeners += l }
        fun removeListener(l: () -> Unit) { listeners -= l }

        fun start(context: Context, resultCode: Int, data: Intent) {
            val i = Intent(context, MirrorService::class.java)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_DATA, data)
            androidx.core.content.ContextCompat.startForegroundService(context, i)
        }

        private const val START_CHANNEL = "mirror_start"
        private const val START_NOTIFICATION_ID = 43

        /** Avisa no celular que falta autorizar o espelhamento (o carro não pode abrir o app). */
        fun notifyStartNeeded(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                    NotificationChannel(START_CHANNEL, "Iniciar espelhamento", NotificationManager.IMPORTANCE_HIGH)
                )
            }
            val open = PendingIntent.getActivity(
                context, 2,
                Intent(context, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_START_MIRROR, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(context, START_CHANNEL)
                .setSmallIcon(R.drawable.ic_play_pause)
                .setContentTitle("Espelhar no carro")
                .setContentText("Toque aqui e depois em \"Começar agora\".")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            try { nm.notify(START_NOTIFICATION_ID, n) } catch (e: SecurityException) { }
        }

        fun stop(context: Context) {
            if (!isActive) return
            context.startService(Intent(context, MirrorService::class.java).setAction(ACTION_STOP))
        }

        /** Chamado pela tela do carro quando a surface fica disponível. */
        fun attach(context: Context, surface: Surface, width: Int, height: Int, dpi: Int) {
            target = Target(surface, width, height, dpi)
            val mp = projection ?: return
            val vd = display
            if (vd == null) {
                display = mp.createVirtualDisplay(
                    "AppdroidAutoMirror", width, height, dpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    surface, null, null,
                )
            } else {
                vd.resize(width, height, dpi)
                vd.surface = surface
            }
        }

        /** Para de desenhar no carro sem encerrar a captura (tela some ou carro andando). */
        fun detach(forget: Boolean) {
            display?.surface = null
            if (forget) target = null
        }

        private fun releaseDisplay() {
            display?.release()
            display = null
        }
    }
}
