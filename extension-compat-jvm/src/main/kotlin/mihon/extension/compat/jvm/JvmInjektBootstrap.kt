package mihon.extension.compat.jvm

import android.app.Application
import android.content.Context
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.serialization.json.Json
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingleton

/**
 * Registers core Desktop JVM services in Injekt so `HttpSource` (`by injectLazy()`)
 * and extensions (`Injekt.get<Application>()`, `Injekt.get<Context>()`, `Injekt.get<Json>()`)
 * resolve cleanly without Android runtime dependencies.
 */
object JvmInjektBootstrap {

    private val defaultJson: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    @Synchronized
    fun initialize(
        networkHelper: NetworkHelper,
        application: Application,
        json: Json = defaultJson,
    ) {
        Injekt.addSingleton(networkHelper)
        Injekt.addSingleton(json)
        Injekt.addSingleton<Application>(application)
        Injekt.addSingleton<Context>(application)
    }
}
