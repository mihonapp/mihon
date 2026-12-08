package mihon.extension.compat.jvm

import android.app.Application
import android.content.Context
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import nl.adaptivity.xmlutil.serialization.XML
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingleton

/**
 * Registers core Desktop JVM services in Injekt so `HttpSource` (`by injectLazy()`)
 * and extensions (`Injekt.get<Application>()`, `Injekt.get<Context>()`, `Injekt.get<Json>()`,
 * `Injekt.get<ProtoBuf>()`, `Injekt.get<XML>()`)
 * resolve cleanly without Android runtime dependencies.
 */
object JvmInjektBootstrap {

    private val defaultJson: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private val defaultXml: XML = XML.v1 {
        defaultPolicy {
            ignoreUnknownChildren()
        }
    }

    @Synchronized
    fun initialize(
        networkHelper: NetworkHelper,
        application: Application,
        protoBuf: ProtoBuf = ProtoBuf,
        xml: XML = defaultXml,
        json: Json = defaultJson,
    ) {
        Injekt.addSingleton(networkHelper)
        Injekt.addSingleton(json)
        Injekt.addSingleton(protoBuf)
        Injekt.addSingleton(xml)
        Injekt.addSingleton<Application>(application)
        Injekt.addSingleton<Context>(application)
    }
}
