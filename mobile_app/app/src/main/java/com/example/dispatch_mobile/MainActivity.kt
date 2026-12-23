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

        services = AppServices.create(applicationContext)

        setContent {
            DispatchApp(services = services)
        }
    }

    override fun onDestroy() {
        services.dispose()
        super.onDestroy()
    }
}
