package tachiyomi.source.local

import dev.icerock.moko.resources.StringResource

interface LocalSourceStringProvider {
    fun getString(resource: StringResource): String
}
