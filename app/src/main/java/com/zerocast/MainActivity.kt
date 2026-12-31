package com.zerocast

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.zerocast.capture.CastService

class MainActivity : AppCompatActivity() {
    private lateinit var status: TextView
    private lateinit var hostInput: EditText

    private val projectionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK && result.data != null) {
                val service = Intent(this, CastService::class.java).apply {
                    action = CastService.ACTION_START
                    putExtra(CastService.EXTRA_RESULT_CODE, result.resultCode)
                    putExtra(CastService.EXTRA_RESULT_DATA, result.data)
                    putExtra(CastService.EXTRA_HOST, hostInput.text.toString().trim())
                    putExtra(CastService.EXTRA_PORT, 5000)
                }
                startForegroundService(service)
                status.text = "Transmitiendo a ${hostInput.text.toString().trim()}:5000"
            } else status.text = "Permiso de captura cancelado."
        }

    private val audioPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) status.text = "Sin permiso de micrófono: se enviará solo video."
            requestCapture()
        }

    private fun requestCapture() {
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(manager.createScreenCaptureIntent())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply {
            text = "Escribe la IP de tu equipo con Linux (receptor)."
            textSize = 16f
            setPadding(0, 24, 0, 24)
        }
        val preferences = getSharedPreferences("zerocast", MODE_PRIVATE)
        hostInput = EditText(this).apply {
            hint = "Ejemplo: 192.168.43.100"
            isSingleLine = true
            setText(preferences.getString("host", ""))
        }
        val start = Button(this).apply {
            text = "Iniciar transmisión"
            setOnClickListener {
                val host = hostInput.text.toString().trim()
                if (host.isEmpty()) {
                    status.text = "Falta la IP del receptor."
                    return@setOnClickListener
                }
                preferences.edit().putString("host", host).apply()
                // Android requires this permission to capture playback audio.
                audioPermission.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
        val stop = Button(this).apply {
            text = "Detener"
            setOnClickListener {
                stopService(Intent(this@MainActivity, CastService::class.java))
                status.text = "Transmisión detenida."
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 48, 32, 32)
            addView(TextView(this@MainActivity).apply { text = "ZeroCast"; textSize = 30f })
            addView(status)
            addView(hostInput)
            addView(start)
            addView(stop)
        })
    }
}
