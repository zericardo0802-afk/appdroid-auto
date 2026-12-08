package com.appdroid.auto

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.appdroid.auto.mirror.AutoAccessibility
import com.appdroid.auto.mirror.MirrorService
import com.appdroid.auto.mirror.TouchService
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import java.io.File

class MainActivity : AppCompatActivity() {

    private val captureRequest =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == Activity.RESULT_OK && data != null) {
                MirrorService.start(this, result.resultCode, data)
            }
        }

    private val onMirrorChanged: () -> Unit = { runOnUiThread { refreshAll() } }

    /** APK esperando a permissão de "instalar apps" para ser instalado. */
    private var pendingApk: File? = null
    private var activationPrompted = false

    private lateinit var rowAa: View
    private lateinit var rowTouch: View
    private lateinit var rowVideos: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        rowAa = findViewById(R.id.row_aa)
        rowTouch = findViewById(R.id.row_touch)
        rowVideos = findViewById(R.id.row_videos)

        findViewById<TextView>(R.id.version).text = "Versão ${BuildConfig.VERSION_NAME}"
        findViewById<MaterialButton>(R.id.check_update).setOnClickListener { checkForUpdate(manual = true) }
        findViewById<MaterialButton>(R.id.mirror).setOnClickListener {
            if (MirrorService.isActive) MirrorService.stop(this) else startMirroring()
        }
        rowAa.button().setOnClickListener { activateForAndroidAuto() }
        rowTouch.button().setOnClickListener { openAccessibility() }
        rowVideos.button().setOnClickListener {
            requestPermissions(arrayOf(VideoRepository.readPermission()), 1)
        }
        findViewById<MaterialSwitch>(R.id.allow_in_motion).apply {
            isChecked = Settings.allowInMotion(this@MainActivity)
            setOnCheckedChangeListener { _, checked ->
                Settings.setAllowInMotion(this@MainActivity, checked)
            }
        }
        MirrorService.addListener(onMirrorChanged)
        AutoAccessibility.ensureEnabled(this)

        if (savedInstanceState == null) {
            if (!Updater.isActivatedForAndroidAuto(this)) {
                promptActivation()
            } else {
                checkForUpdate(manual = false)
                // Já pede o espelhamento ao abrir, para não precisar tocar no botão.
                if (!MirrorService.isActive) startMirroring()
            }
        }
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_START_MIRROR, false) == true && !MirrorService.isActive) {
            intent.removeExtra(EXTRA_START_MIRROR)
            startMirroring()
        }
    }

    override fun onResume() {
        super.onResume()
        AutoAccessibility.ensureEnabled(this)
        refreshAll()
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
        refreshAll()
    }

    // ---- Tela ----

    private fun View.button(): MaterialButton = findViewById(R.id.row_button)

    private fun setRow(row: View, ok: Boolean, title: String, sub: String, action: String?) {
        row.findViewById<ImageView>(R.id.row_icon)
            .setImageResource(if (ok) R.drawable.ic_ok else R.drawable.ic_pending)
        row.findViewById<TextView>(R.id.row_title).text = title
        row.findViewById<TextView>(R.id.row_sub).text = sub
        row.button().apply {
            visibility = if (ok || action == null) View.GONE else View.VISIBLE
            text = action
        }
    }

    private fun refreshAll() {
        val aa = Updater.isActivatedForAndroidAuto(this)
        setRow(
            rowAa, aa, "Android Auto",
            if (aa) "O app aparece na central" else "Precisa ser ativado uma vez",
            "Ativar",
        )

        val touch = TouchService.isEnabledInSettings(this)
        setRow(
            rowTouch, touch, "Toque pela central",
            if (touch) "Toques na central controlam o celular" else "Ligue em Acessibilidade",
            "Ativar",
        )

        val videos = ContextCompat.checkSelfPermission(
            this, VideoRepository.readPermission()
        ) == PackageManager.PERMISSION_GRANTED
        setRow(
            rowVideos, videos, "Vídeos do celular",
            if (videos) "${VideoRepository.listVideos(this, 1000).size} vídeo(s) disponíveis" else "Sem acesso aos vídeos",
            "Permitir",
        )

        val active = MirrorService.isActive
        findViewById<TextView>(R.id.mirror_status).text = if (active) {
            "Espelhando a tela inteira do celular. Abra o Appdroid Auto na central."
        } else {
            "Parado. Toque no botão e depois em \"Começar agora\"."
        }
        findViewById<MaterialButton>(R.id.mirror).text =
            if (active) "Parar espelhamento" else "Espelhar agora"
    }

    // ---- Espelhamento ----

    private fun startMirroring() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 2)
        }
        val manager = getSystemService(MediaProjectionManager::class.java)
        val intent = if (Build.VERSION.SDK_INT >= 34) {
            // Sempre a tela inteira: o Android não mostra a opção de "um único app".
            manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            manager.createScreenCaptureIntent()
        }
        captureRequest.launch(intent)
    }

    private fun openAccessibility() {
        startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
        Toast.makeText(
            this, "Toque em \"Appdroid Auto: toque pela central\" e ative.", Toast.LENGTH_LONG
        ).show()
    }

    // ---- Ativação no Android Auto ----

    private fun promptActivation() {
        if (activationPrompted) return
        activationPrompted = true
        MaterialAlertDialogBuilder(this)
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
                MaterialAlertDialogBuilder(this)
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
        MaterialAlertDialogBuilder(this)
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

    companion object {
        const val EXTRA_START_MIRROR = "start_mirror"
    }
}
