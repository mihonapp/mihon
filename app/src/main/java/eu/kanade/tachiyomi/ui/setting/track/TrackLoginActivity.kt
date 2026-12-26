package eu.kanade.tachiyomi.ui.setting.track

import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import eu.kanade.tachiyomi.data.track.comick.ComickMissingScopesException
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat

class TrackLoginActivity : BaseOAuthLoginActivity() {

    override fun handleResult(uri: Uri) {
        val data = when {
            !uri.encodedQuery.isNullOrBlank() -> uri.encodedQuery
            !uri.encodedFragment.isNullOrBlank() -> uri.encodedFragment
            else -> null
        }
            ?.split("&")
            ?.filter { it.isNotBlank() }
            ?.associate {
                val parts = it.split("=", limit = 2).map<String, String>(Uri::decode)
                parts[0] to parts.getOrNull(1)
            }
            .orEmpty()

        lifecycleScope.launch {
            when (uri.host) {
                "anilist-auth" -> handleAniList(data["access_token"], data["state"])
                "comick-auth" -> handleComick(data["code"], data["state"])
                "bangumi-auth" -> handleBangumi(data["code"], data["state"])
                "mangabaka-auth" -> handleMangaBaka(data["code"], data["state"])
                "myanimelist-auth" -> handleMyAnimeList(data["code"])
                "shikimori-auth" -> handleShikimori(data["code"], data["state"])
                "hikka-auth" -> handleHikka(data["reference"])
            }
            returnToSettings()
        }
    }

    private suspend fun handleAniList(accessToken: String?, state: String?) {
        if (state == null) {
            logcat(LogPriority.WARN) { "Did not receive state parameter from AniList OAuth" }
            return
        }
        if (accessToken != null) {
            if (!trackerManager.aniList.verifyOAuthState(state)) {
                logcat(LogPriority.WARN) { "Received wrong OAuth state back from AniList" }
                return
            }
            trackerManager.aniList.login(accessToken)
        } else {
            trackerManager.aniList.logout()
        }
    }

    private suspend fun handleBangumi(code: String?, state: String?) {
        if (state == null) {
            logcat(LogPriority.WARN) { "Did not receive state parameter from Bangumi OAuth" }
            return
        }
        if (code != null) {
            if (!trackerManager.bangumi.verifyOAuthState(state)) {
                logcat(LogPriority.WARN) { "Received wrong OAuth state back from Bangumi" }
                return
            }
            trackerManager.bangumi.login(code)
        } else {
            trackerManager.bangumi.logout()
        }
    }

    private suspend fun handleComick(code: String?, state: String?) {
        if (state == null) {
            logcat(LogPriority.WARN) { "Did not receive state parameter from Comick OAuth" }
            return
        }
        if (code != null) {
            if (!trackerManager.comick.verifyOAuthState(state)) {
                logcat(LogPriority.WARN) { "Received wrong OAuth state back from Comick" }
                return
            }
            try {
                trackerManager.comick.login(code)
            } catch (e: ComickMissingScopesException) {
                withContext(Dispatchers.Main) {
                    this@TrackLoginActivity.toast(e.message, Toast.LENGTH_LONG)
                }
                return
            }
        } else {
            trackerManager.comick.logout()
        }
    }

    private suspend fun handleMangaBaka(code: String?, state: String?) {
        if (state == null) {
            logcat(LogPriority.WARN) { "Did not receive state parameter from MangaBaka OAuth" }
            return
        }
        if (code != null) {
            if (!trackerManager.mangaBaka.verifyOAuthState(state)) {
                logcat(LogPriority.WARN) { "Received wrong OAuth state back from MangaBaka" }
                return
            }
            trackerManager.mangaBaka.login(code)
        } else {
            trackerManager.mangaBaka.logout()
        }
    }

    private suspend fun handleMyAnimeList(code: String?) {
        if (code != null) {
            trackerManager.myAnimeList.login(code)
        } else {
            trackerManager.myAnimeList.logout()
        }
    }

    private suspend fun handleShikimori(code: String?, state: String?) {
        if (state == null) {
            logcat(LogPriority.WARN) { "Did not receive state parameter from Shikimori OAuth" }
            return
        }
        if (code != null) {
            if (!trackerManager.shikimori.verifyOAuthState(state)) {
                logcat(LogPriority.WARN) { "Received wrong OAuth state back from Shikimori" }
                return
            }
            trackerManager.shikimori.login(code)
        } else {
            trackerManager.shikimori.logout()
        }
    }

    private suspend fun handleHikka(reference: String?) {
        if (!trackerManager.hikka.consumePendingLogin()) {
            logcat(LogPriority.WARN) { "Received Hikka OAuth callback without a login in progress" }
            return
        }
        if (reference != null) {
            trackerManager.hikka.login(reference)
        } else {
            trackerManager.hikka.logout()
        }
    }
}
