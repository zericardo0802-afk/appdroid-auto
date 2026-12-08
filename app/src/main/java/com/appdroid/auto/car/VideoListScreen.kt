package com.appdroid.auto.car

import android.content.pm.PackageManager
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.content.ContextCompat
import com.appdroid.auto.VideoRepository

/** Tela inicial no carro: lista os vídeos salvos no celular. */
class VideoListScreen(carContext: CarContext) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val granted = ContextCompat.checkSelfPermission(
            carContext, VideoRepository.readPermission()
        ) == PackageManager.PERMISSION_GRANTED

        val limit = try {
            carContext.getCarService(ConstraintManager::class.java)
                .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        } catch (e: Exception) {
            6
        }
        val videos = if (granted) VideoRepository.listVideos(carContext, limit - 1) else emptyList()

        val list = ItemList.Builder()
        list.addItem(
            Row.Builder()
                .setTitle("Espelhar tela do celular")
                .addText("YouTube e outros apps abertos no celular")
                .setOnClickListener {
                    if (screenManager.stackSize > 1) screenManager.pop()
                    else screenManager.push(MirrorScreen(carContext))
                }
                .build()
        )
        if (!granted) {
            list.addItem(
                Row.Builder()
                    .setTitle("Vídeos do celular bloqueados")
                    .addText("Abra o app no celular e permita o acesso aos vídeos")
                    .build()
            )
        }
        videos.forEach { video ->
            list.addItem(
                Row.Builder()
                    .setTitle(video.title)
                    .addText(VideoRepository.formatDuration(video.durationMs))
                    .setOnClickListener {
                        screenManager.push(PlayerScreen(carContext, video))
                    }
                    .build()
            )
        }

        return ListTemplate.Builder()
            .setTitle("Appdroid Auto")
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}
