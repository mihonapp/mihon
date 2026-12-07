package tachiyomi.source.local

import android.content.Context
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import tachiyomi.core.common.i18n.stringResource

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class AndroidLocalSourceStringProvider(
    private val context: Context,
) : LocalSourceStringProvider {

    override fun getString(resource: StringResource): String = context.stringResource(resource)
}
