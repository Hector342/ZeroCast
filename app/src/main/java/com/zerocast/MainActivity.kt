package com.zerocast

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.slider.Slider
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.TextInputEditText
import com.zerocast.capture.CastService

class MainActivity : AppCompatActivity() {
    private lateinit var status: TextView
    private lateinit var hostInput: TextInputEditText

    private val preferences by lazy { getSharedPreferences(Settings.FILE, MODE_PRIVATE) }
    private val host get() = hostInput.text?.toString()?.trim().orEmpty()

    private val projectionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK && result.data != null) {
                val service = Intent(this, CastService::class.java).apply {
                    action = CastService.ACTION_START
                    putExtra(CastService.EXTRA_RESULT_CODE, result.resultCode)
                    putExtra(CastService.EXTRA_RESULT_DATA, result.data)
                    putExtra(CastService.EXTRA_HOST, host)
                    putExtra(CastService.EXTRA_PORT, 5000)
                }
                startForegroundService(service)
                status.text = "● Transmitiendo a $host"
            } else status.text = "Permiso de captura cancelado."
        }

    private val audioPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) status.text = "Sin permiso de micrófono: se enviará solo video."
            val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projectionLauncher.launch(manager.createScreenCaptureIntent())
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        status = findViewById(R.id.status)
        hostInput = findViewById(R.id.host)
        hostInput.setText(preferences.getString(Settings.HOST, ""))
        if (CastService.running) status.text = "● Transmitiendo"

        val summary = findViewById<TextView>(R.id.qualitySummary)
        val group = findViewById<MaterialButtonToggleGroup>(R.id.quality)
        val ids = mapOf(Quality.LOW to R.id.low, Quality.NORMAL to R.id.normal, Quality.HIGH to R.id.high,
            Quality.FLUID to R.id.fluid, Quality.ULTRA to R.id.ultra)
        val saved = Quality.from(preferences.getString(Settings.QUALITY, null))
        group.check(ids.getValue(saved))
        summary.text = saved.summary
        group.addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            val quality = ids.entries.first { it.value == id }.key
            summary.text = quality.summary
            preferences.edit().putString(Settings.QUALITY, quality.name).apply()
        }

        val volumeLabel = findViewById<TextView>(R.id.volumeLabel)
        val slider = findViewById<Slider>(R.id.volume)
        slider.value = preferences.getInt(Settings.VOLUME, 100).toFloat()
        volumeLabel.text = "${slider.value.toInt()} %"
        slider.addOnChangeListener { _, value, _ ->
            volumeLabel.text = "${value.toInt()} %"
            preferences.edit().putInt(Settings.VOLUME, value.toInt()).apply()
        }

        val phoneButtons = findViewById<SwitchMaterial>(R.id.phoneButtons)
        phoneButtons.isChecked = preferences.getBoolean(Settings.PHONE_BUTTONS, false)
        phoneButtons.setOnCheckedChangeListener { _, checked ->
            preferences.edit().putBoolean(Settings.PHONE_BUTTONS, checked).apply()
        }

        findViewById<MaterialButton>(R.id.start).setOnClickListener {
            if (host.isEmpty()) {
                status.text = "Falta la IP del receptor."
                return@setOnClickListener
            }
            preferences.edit().putString(Settings.HOST, host).apply()
            // Android requires this permission to capture playback audio.
            audioPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
        findViewById<MaterialButton>(R.id.stop).setOnClickListener {
            stopService(Intent(this, CastService::class.java))
            status.text = "Transmisión detenida."
        }
    }
}
