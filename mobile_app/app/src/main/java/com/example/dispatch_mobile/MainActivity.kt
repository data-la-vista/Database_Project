package com.example.dispatch_mobile

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.dispatch_mobile.config.AppConfig
import com.example.dispatch_mobile.services.AppServices
import org.osmdroid.config.Configuration
import java.io.File
import android.app.AlertDialog
import android.widget.EditText
class MainActivity : ComponentActivity() {
    private lateinit var services: AppServices

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.parseColor("#FF090A0B")),
        )

        // Configure osmdroid tile cache inside app cacheDir (no storage permissions needed).
        Configuration.getInstance().apply {
            userAgentValue = AppConfig.MAP_USER_AGENT
            osmdroidBasePath = File(cacheDir, "osmdroid")
            osmdroidTileCache = File(cacheDir, "osmdroid/tiles")
        }

        askServer()
    }

    private fun askServer() {
        val prefs = getSharedPreferences("server", MODE_PRIVATE)
        val input = EditText(this).apply {
            setSingleLine()
            setText(prefs.getString("url", AppConfig.apiBaseUrl))   // last used address
        }

        AlertDialog.Builder(this)
            .setTitle("Server IP:port")
            .setView(input)
            .setCancelable(false)
            .setPositiveButton("Connect") { _, _ ->
                var url = input.text.toString().trim().trimEnd('/')
                if (!url.startsWith("http")) url = "http://$url"
                prefs.edit().putString("url", url).apply()
                AppConfig.apiBaseUrl = url

                services = AppServices.create(applicationContext)
                setContent { DispatchApp(services = services) }
            }
            .show()
    }

    override fun onDestroy() {
        if (::services.isInitialized) services.dispose()
        super.onDestroy()
    }
}