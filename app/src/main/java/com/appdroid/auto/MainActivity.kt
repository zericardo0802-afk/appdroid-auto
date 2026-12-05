package com.appdroid.auto

import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        findViewById<Button>(R.id.grant).setOnClickListener {
            requestPermissions(arrayOf(VideoRepository.readPermission()), 1)
        }
        findViewById<SwitchCompat>(R.id.allow_in_motion).apply {
            isChecked = Settings.allowInMotion(this@MainActivity)
            setOnCheckedChangeListener { _, checked ->
                Settings.setAllowInMotion(this@MainActivity, checked)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    private fun refresh() {
        val granted = ContextCompat.checkSelfPermission(
            this, VideoRepository.readPermission()
        ) == PackageManager.PERMISSION_GRANTED
        val status = findViewById<TextView>(R.id.status)
        val button = findViewById<Button>(R.id.grant)
        if (granted) {
            val count = VideoRepository.listVideos(this, 1000).size
            status.text = "Acesso aos vídeos liberado. $count vídeo(s) encontrados no celular."
            button.isEnabled = false
        } else {
            status.text = "O app precisa de acesso aos vídeos do celular para mostrar a lista no carro."
            button.isEnabled = true
        }
    }
}
