package eu.kanade.tachiyomi.source.model

import android.net.Uri
import eu.kanade.tachiyomi.network.ProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
open class Page(
    val url: String = "",
    var imageUrl: String? = null,
    /**
     * Key of the music playing while this page is shown, turned into a request with
     * [musicRequest][eu.kanade.tachiyomi.source.online.HttpSource.musicRequest] right before it's played or
     * downloaded. It must stay valid as long as the page list is cached, so it can't be a url that expires.
     *
     * Consecutive pages with the same key are one track; a different key starts a new one. `null` for no
     * music, which stops the track playing when the page is shown.
     *
     * @see SChapter.hasMusic
     * @since tachiyomix 1.7
     */
    var musicKey: String? = null,
) : ProgressListener {

    @SerialName("index")
    private var legacyIndex: Int? = null

    @Deprecated("Not used by the app")
    open val index: Int
        get() = legacyIndex ?: error(LEGACY_ONLY)

    @Deprecated("Not used by sources")
    @Transient
    var uri: Uri? = null

    /** For the app, which numbers pages itself. */
    constructor(index: Int, url: String, imageUrl: String?, musicKey: String?) : this(url, imageUrl, musicKey) {
        legacyIndex = index
    }

    @Suppress("DEPRECATION")
    @Deprecated("The app doesn't utilize the index and uri fields", ReplaceWith("Page(url, imageUrl)"))
    constructor(
        index: Int,
        url: String = "",
        imageUrl: String? = null,
        uri: Uri? = null,
    ) : this(url, imageUrl) {
        legacyIndex = index
        this.uri = uri
    }

    @Transient
    private val _statusFlow = MutableStateFlow<State>(State.Queue)

    @Transient
    val statusFlow = _statusFlow.asStateFlow()
    var status: State
        get() = _statusFlow.value
        set(value) {
            _statusFlow.value = value
        }

    @Transient
    private val _progressFlow = MutableStateFlow(0)

    @Transient
    val progressFlow = _progressFlow.asStateFlow()
    var progress: Int
        get() = _progressFlow.value
        set(value) {
            _progressFlow.value = value
        }

    override fun update(bytesRead: Long, contentLength: Long, done: Boolean) {
        progress = if (contentLength > 0) {
            (100 * bytesRead / contentLength).toInt()
        } else {
            -1
        }
    }

    sealed interface State {
        data object Queue : State
        data object LoadPage : State
        data object DownloadImage : State
        data object Ready : State
        data class Error(val error: Throwable) : State
    }
}

private const val LEGACY_ONLY = "Only available for a Page made with an index, as before tachiyomix 1.7"
