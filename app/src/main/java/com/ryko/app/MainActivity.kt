package com.ryko.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.ryko.app.ui.RykoApp
import com.ryko.app.ui.theme.AppearanceSettings
import com.ryko.app.ui.theme.RykoTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appearancePreferences = getSharedPreferences("ryko_appearance", MODE_PRIVATE)
        setContent {
            var appearance by remember {
                mutableStateOf(AppearanceSettings.load(appearancePreferences))
            }
            RykoTheme(settings = appearance) {
                RykoApp(
                    appearanceSettings = appearance,
                    onAppearanceSettingsChange = { updated ->
                        appearance = updated
                        updated.save(appearancePreferences)
                    },
                )
            }
        }
    }
}
