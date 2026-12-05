package com.appdroid.auto

import android.app.Activity
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.appdroid.auto.mirror.MirrorService

class MainActivity : AppCompatActivity() {

    private val captureRequest =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == Activity.RESULT_OK && data != null) {
                MirrorService.start(this, result.resultCode, data)
            }
        }

    private val onMirrorChanged: () -> Unit = { runOnUiThread { refreshMirror() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        findViewById<Button>(R.id.grant).setOnClickListener {
            requestPermissions(arrayOf(VideoRepository.readPermission()), 1)
        }
        findViewById<Button>(R.id.mirror).setOnClickListener {
            if (MirrorService.isActive) {
                MirrorService.stop(this)
            } else {
                if (Build.VERSION.SDK_INT >= 33) {
                    requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 2)
                }
                val manager = getSystemService(MediaProjectionManager::class.java)
                captureRequest.launch(manager.createScreenCaptureIntent())
            }
        }
        MirrorService.addListener(onMirrorChanged)
        findViewById<TextView>(R.id.version).text = "Versão ${BuildConfig.VERSION_NAME}"
        findViewById<Button>(R.id.check_update).setOnClickListener { checkForUpdate(manual = true) }
        if (savedInstanceState == null) checkForUpdate(manual = false)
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
        refreshMirror()
        val apk = pendingApk
        if (apk != null && Updater.canInstall(this)) {
            pendingApk = null
            Updater.install(this, apk)
        }
    }

    override fun onDestroy() {
        MirrorService.removeListener(onMirrorChanged)
        super.onDestroy()
    }

    private var pendingApk: java.io.File? = null

    private fun checkForUpdate(manual: Boolean) {
        Thread {
            val release = try { Updater.findNewer() } catch (e: Exception) { null }
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                if (release == null) {
                    if (manual) Toast.makeText(this, "O app já está na versão mais recente.", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                AlertDialog.Builder(this)
                    .setTitle("Nova versão disponível")
                    .setMessage("A versão ${release.tag} está disponível. Você está na ${BuildConfig.VERSION_NAME}. Quer atualizar agora?")
                    .setPositiveButton("Atualizar") { _, _ -> downloadAndInstall(release) }
                    .setNegativeButton("Agora não", null)
                    .show()
            }
        }.start()
    }

    private fun downloadAndInstall(release: Updater.Release) {
        Toast.makeText(this, "Baixando atualização...", Toast.LENGTH_SHORT).show()
        Thread {
            val apk = try { Updater.download(this, release) } catch (e: Exception) { null }
            runOnUiThread {
                if (apk == null) {
                    Toast.makeText(this, "Não consegui baixar a atualização.", Toast.LENGTH_LONG).show()
                } else if (!Updater.canInstall(this)) {
                    pendingApk = apk
                    Toast.makeText(this, "Permita que o Appdroid Auto instale apps e volte para cá.", Toast.LENGTH_LONG).show()
                    Updater.openInstallPermissionSettings(this)
                } else {
                    Updater.install(this, apk)
                }
            }
        }.start()
    }

    private fun refreshMirror() {
        findViewById<Button>(R.id.mirror).text =
            if (MirrorService.isActive) "Parar espelhamento" else "Espelhar tela do celular"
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
