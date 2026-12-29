package eu.kanade.tachiyomi.data.backup.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

@Serializable
class BackupExtraInfo(
    @ProtoNumber(1) var label: String,
    @ProtoNumber(2) var value: String,
)
