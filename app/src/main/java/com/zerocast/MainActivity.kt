package com.zerocast

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.zerocast.capture.CastService

class MainActivity : AppCompatActivity() {
    private lateinit var status: TextView

    private val projectionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK && result.data != null) {
                val service = Intent(this, CastService::class.java).apply {
                    action = CastService.ACTION_START
                    putExtra(CastService.EXTRA_RESULT_CODE, result.resultCode)
                    putExtra(CastService.EXTRA_RESULT_DATA, result.data)
                    putExtra(CastService.EXTRA_HOST, "192.168.0.100")
                    putExtra(CastService.EXTRA_PORT, 5000)
                }
                startForegroundService(service)
                status.text = "Permiso concedido. Emisor pendiente de implementación."
            } else status.text = "Permiso de captura cancelado."
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply {
            text = "Receptor: la IP de Debian se configurará en la siguiente iteración."
            textSize = 16f
            setPadding(0, 24, 0, 24)
        }
        val start = Button(this).apply {
            text = "Autorizar captura"
            setOnClickListener {
                val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                projectionLauncher.launch(manager.createScreenCaptureIntent())
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 48, 32, 32)
            addView(TextView(this@MainActivity).apply { text = "ZeroCast"; textSize = 30f })
            addView(status)
            addView(start)
        })
    }
}
