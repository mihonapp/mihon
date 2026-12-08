package com.ryko.app

import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.ryko.app.data.anilist.AniListAccountApi
import com.ryko.app.data.anilist.AniListTokenStore
import androidx.fragment.app.FragmentActivity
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
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleAniListRedirect(intent)
        val appearancePreferences = getSharedPreferences("ryko_appearance", MODE_PRIVATE)
        setContent {
            var appearance by remember {
                mutableStateOf(AppearanceSettings.load(appearancePreferences))
            }
            RykoTheme(settings = appearance) {
                RykoApp(
                    onAniListConnect = { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AniListAccountApi.LOGIN_URL))) },
                    appearanceSettings = appearance,
                    onAppearanceSettingsChange = { updated ->
                        appearance = updated
                        updated.save(appearancePreferences)
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAniListRedirect(intent)
    }

    private fun handleAniListRedirect(intent: Intent?) {
        val callback = intent?.data ?: return
        if (callback.scheme != "com.ryko.app" || callback.host != "auth") return
        val fragment = callback.fragment.orEmpty()
        val params = Uri.parse("https://ryko.local/?$fragment")
        val token = params.getQueryParameter("access_token")
        val error = params.getQueryParameter("error_description") ?: params.getQueryParameter("error")
        if (!token.isNullOrBlank()) {
            runCatching { AniListTokenStore.save(this, token) }
                .onSuccess { Toast.makeText(this, "AniList connected. Open Profile to load your account.", Toast.LENGTH_LONG).show() }
                .onFailure { Toast.makeText(this, "Could not securely save AniList login.", Toast.LENGTH_LONG).show() }
        } else if (!error.isNullOrBlank()) {
            Toast.makeText(this, "AniList sign-in was not completed: $error", Toast.LENGTH_LONG).show()
        }
    }
}
