package mihon.extension.compat.jvm

import android.app.ShimApplication
import android.content.Context
import android.net.Uri
import android.os.Build
import android.text.Html
import android.util.Base64
import androidx.preference.CheckBoxPreference
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.PreferenceScreen
import androidx.preference.SwitchPreferenceCompat
import eu.kanade.tachiyomi.data.backup.JvmSourcePreferenceStore
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.charset.StandardCharsets

class AndroidShimsTest {

    @Test
    fun `Uri parse and buildUpon handle paths and query parameters`() {
        val base = Uri.parse("https://example.com:8443/manga/list?sort=asc")
        base.scheme shouldBe "https"
        base.host shouldBe "example.com"
        base.port shouldBe 8443
        base.path shouldBe "/manga/list"
        base.pathSegments shouldContainExactly listOf("manga", "list")
        base.getQueryParameter("sort") shouldBe "asc"

        val built = base.buildUpon()
            .appendPath("popular")
            .appendQueryParameter("page", "2")
            .appendQueryParameter("q", "one piece")
            .build()

        built.path shouldBe "/manga/list/popular"
        built.pathSegments shouldContainExactly listOf("manga", "list", "popular")
        built.getQueryParameter("sort") shouldBe "asc"
        built.getQueryParameter("page") shouldBe "2"
        built.getQueryParameter("q") shouldBe "one piece"
        built.toString() shouldBe "https://example.com:8443/manga/list/popular?sort=asc&page=2&q=one%20piece"
    }

    @Test
    fun `Base64 supports DEFAULT, NO_WRAP, URL_SAFE, and NO_PADDING flags`() {
        val payload = "Mihon Desktop Extension Compat?+/>".toByteArray(StandardCharsets.UTF_8)

        val defaultEncoded = Base64.encodeToString(payload, Base64.DEFAULT)
        defaultEncoded.endsWith("\n") shouldBe true
        Base64.decode(defaultEncoded, Base64.DEFAULT) shouldBe payload

        val noWrapEncoded = Base64.encodeToString(payload, Base64.NO_WRAP)
        noWrapEncoded.contains('\n') shouldBe false
        Base64.decode(noWrapEncoded, Base64.NO_WRAP) shouldBe payload

        val urlSafeEncoded = Base64.encodeToString(payload, Base64.URL_SAFE or Base64.NO_PADDING)
        urlSafeEncoded.contains('+') shouldBe false
        urlSafeEncoded.contains('/') shouldBe false
        urlSafeEncoded.contains('=') shouldBe false
        Base64.decode(urlSafeEncoded, Base64.URL_SAFE) shouldBe payload
    }

    @Test
    fun `Html fromHtml strips markup and decodes entities`() {
        val result = Html.fromHtml("<p>Hello <b>Mihon</b> &amp; <i>Desktop</i>!</p>")
        result.toString() shouldBe "Hello Mihon & Desktop!"
        Build.VERSION.SDK_INT shouldBe 34
    }

    @Test
    fun `ShimApplication SharedPreferences persists through JvmSourcePreferenceStore across reload`(
        @TempDir tempDir: File,
    ) {
        val prefsDir = File(tempDir, "source-prefs").toOkioPath()
        val cacheDir = File(tempDir, "cache")

        val firstStore = JvmSourcePreferenceStore(prefsDir)
        val firstApp = ShimApplication(firstStore, cacheDir)
        val prefs = firstApp.getSharedPreferences("source_42", Context.MODE_PRIVATE)

        prefs.edit()
            .putString("mirror", "https://mirror.example.com")
            .putInt("page_limit", 50)
            .putBoolean("hd_images", true)
            .putStringSet("langs", setOf("en", "pt-BR"))
            .apply()

        // Reload with a fresh JvmSourcePreferenceStore and ShimApplication
        val reloadedStore = JvmSourcePreferenceStore(prefsDir)
        val reloadedApp = ShimApplication(reloadedStore, cacheDir)
        val reloadedPrefs = reloadedApp.getSharedPreferences("source_42", Context.MODE_PRIVATE)

        reloadedPrefs.getString("mirror", null) shouldBe "https://mirror.example.com"
        reloadedPrefs.getInt("page_limit", 0) shouldBe 50
        reloadedPrefs.getBoolean("hd_images", false) shouldBe true
        reloadedPrefs.getStringSet("langs", emptySet()) shouldBe setOf("en", "pt-BR")
    }

    @Test
    fun `PreferenceScreen records declared preferences for Desktop UI inspection`(
        @TempDir tempDir: File,
    ) {
        val app = ShimApplication(JvmSourcePreferenceStore(File(tempDir, "prefs").toOkioPath()), tempDir)
        val screen = PreferenceScreen(app)

        screen.addPreference(
            EditTextPreference(app).apply {
                key = "custom_url"
                title = "Custom URL"
                setDefaultValue("https://example.com")
            },
        )
        screen.addPreference(
            ListPreference(app).apply {
                key = "quality"
                title = "Image Quality"
                entries = arrayOf("High", "Low")
                entryValues = arrayOf("high", "low")
                value = "high"
            },
        )
        screen.addPreference(SwitchPreferenceCompat(app).apply { key = "nsfw" })
        screen.addPreference(CheckBoxPreference(app).apply { key = "data_saver" })
        screen.addPreference(MultiSelectListPreference(app).apply { key = "genres" })

        screen.preferenceCount shouldBe 5
        screen.findPreference<ListPreference>("quality")?.entry shouldBe "High"
        screen.findPreference<EditTextPreference>("custom_url")?.defaultValue shouldBe "https://example.com"
    }
}
