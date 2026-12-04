package com.appdroid.auto.car

import android.content.pm.PackageManager
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.MessageTemplate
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

        if (!granted) {
            return MessageTemplate.Builder(
                "Abra o Appdroid Auto no celular e permita o acesso aos vídeos."
            )
                .setTitle("Appdroid Auto")
                .setHeaderAction(Action.APP_ICON)
                .addAction(
                    Action.Builder()
                        .setTitle("Atualizar")
                        .setOnClickListener { invalidate() }
                        .build()
                )
                .build()
        }

        val limit = try {
            carContext.getCarService(ConstraintManager::class.java)
                .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        } catch (e: Exception) {
            6
        }
        val videos = VideoRepository.listVideos(carContext, limit)

        val list = ItemList.Builder()
        if (videos.isEmpty()) {
            list.setNoItemsMessage("Nenhum vídeo encontrado no celular.")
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
            .setTitle("Vídeos do celular")
            .setHeaderAction(Action.APP_ICON)
            .setSingleList(list.build())
            .build()
    }
}
