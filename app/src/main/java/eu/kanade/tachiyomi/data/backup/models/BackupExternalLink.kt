package eu.kanade.tachiyomi.data.backup.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

@Serializable
class BackupExternalLink(
    @ProtoNumber(1) var label: String,
    @ProtoNumber(2) var url: String,
    @ProtoNumber(3) var language: String? = null,
)
