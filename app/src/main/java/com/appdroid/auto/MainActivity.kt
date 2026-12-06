package com.appdroid.auto

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import com.appdroid.auto.mirror.MirrorService
import com.appdroid.auto.mirror.TouchService
import java.io.File

class MainActivity : AppCompatActivity() {

    private val captureRequest =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == Activity.RESULT_OK && data != null) {
                MirrorService.start(this, result.resultCode, data)
            }
        }

    private val onMirrorChanged: () -> Unit = { runOnUiThread { refreshMirror() } }

    /** APK esperando a permissão de "instalar apps" para ser instalado. */
    private var pendingApk: File? = null
    private var activationPrompted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<TextView>(R.id.version).text = "Versão ${BuildConfig.VERSION_NAME}"
        findViewById<Button>(R.id.activate).setOnClickListener { activateForAndroidAuto() }
        findViewById<Button>(R.id.check_update).setOnClickListener { checkForUpdate(manual = true) }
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
        findViewById<SwitchCompat>(R.id.allow_in_motion).apply {
            isChecked = Settings.allowInMotion(this@MainActivity)
            setOnCheckedChangeListener { _, checked ->
                Settings.setAllowInMotion(this@MainActivity, checked)
            }
        }
        findViewById<Button>(R.id.touch).setOnClickListener {
            startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Toast.makeText(
                this, "Toque em \"Appdroid Auto: toque pela central\" e ative.", Toast.LENGTH_LONG
            ).show()
        }
        MirrorService.addListener(onMirrorChanged)

        if (savedInstanceState == null) {
            if (Updater.isActivatedForAndroidAuto(this)) {
                checkForUpdate(manual = false)
            } else {
                promptActivation()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
        refreshMirror()
        refreshActivation()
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

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    // ---- Ativação no Android Auto ----

    private fun refreshActivation() {
        val active = Updater.isActivatedForAndroidAuto(this)
        findViewById<TextView>(R.id.activation_status).text = if (active) {
            "✅ Ativado no Android Auto. Conecte no carro e procure o Appdroid Auto na central."
        } else {
            "⚠️ Ainda não ativado no Android Auto. O Android Auto esconde apps instalados por arquivo. Toque em \"Ativar no Android Auto\" e confirme a instalação."
        }
        findViewById<Button>(R.id.activate).visibility = if (active) View.GONE else View.VISIBLE
    }

    private fun promptActivation() {
        if (activationPrompted) return
        activationPrompted = true
        AlertDialog.Builder(this)
            .setTitle("Ativar no Android Auto")
            .setMessage(
                "Para o app aparecer no Android Auto, ele precisa ser reinstalado uma vez por " +
                    "aqui. Toque em Ativar e depois em Instalar (ou Atualizar) na tela do Android."
            )
            .setPositiveButton("Ativar") { _, _ -> activateForAndroidAuto() }
            .setNegativeButton("Depois", null)
            .show()
    }

    private fun activateForAndroidAuto() {
        val apk = try { Updater.copySelf(this) } catch (e: Exception) {
            Toast.makeText(this, "Não consegui preparar a reinstalação.", Toast.LENGTH_LONG).show()
            return
        }
        installWhenAllowed(apk)
    }

    private fun installWhenAllowed(apk: File) {
        if (Updater.canInstall(this)) {
            Updater.install(this, apk)
        } else {
            pendingApk = apk
            Toast.makeText(
                this, "Permita que o Appdroid Auto instale apps e volte para cá.", Toast.LENGTH_LONG
            ).show()
            Updater.openInstallPermissionSettings(this)
        }
    }

    // ---- Atualização ----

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
                when {
                    apk == null ->
                        Toast.makeText(this, "Não consegui baixar a atualização.", Toast.LENGTH_LONG).show()
                    !Updater.sameSignature(this, apk) -> showManualUpdate(release)
                    else -> installWhenAllowed(apk)
                }
            }
        }.start()
    }

    /** A versão nova foi assinada com outra chave: o Android só aceita após desinstalar. */
    private fun showManualUpdate(release: Updater.Release) {
        AlertDialog.Builder(this)
            .setTitle("Atualização manual")
            .setMessage(
                "Esta versão não pode ser instalada por cima da atual. Desinstale o Appdroid Auto, " +
                    "baixe o APK na página que vai abrir, instale e abra o app para ativá-lo de novo."
            )
            .setPositiveButton("Abrir página") { _, _ ->
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.pageUrl)))
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ---- Vídeos e espelhamento ----

    private fun refreshMirror() {
        findViewById<Button>(R.id.mirror).text =
            if (MirrorService.isActive) "Parar espelhamento" else "Espelhar tela do celular"
        val touchOn = TouchService.isEnabledInSettings(this)
        findViewById<TextView>(R.id.touch_status).text = if (touchOn) {
            "✅ Toque pela central ativado: toques na tela espelhada controlam o celular."
        } else {
            "Toque pela central desativado. Ative para controlar o celular tocando na tela do carro."
        }
        findViewById<Button>(R.id.touch).visibility = if (touchOn) View.GONE else View.VISIBLE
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
