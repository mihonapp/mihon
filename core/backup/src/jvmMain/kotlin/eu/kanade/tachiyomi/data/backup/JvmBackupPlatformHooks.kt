package eu.kanade.tachiyomi.data.backup

import dev.icerock.moko.resources.StringResource
import dev.icerock.moko.resources.desc.Resource
import dev.icerock.moko.resources.desc.StringDesc
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class JvmBackupStringProvider : BackupStringProvider {

    override fun getString(resource: StringResource): String = StringDesc.Resource(resource).localized()
}

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class JvmBackupAppInfo : BackupAppInfo {

    override val applicationId: String = "io.github.angabss.kybio"
}
