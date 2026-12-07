package tachiyomi.source.local

import tachiyomi.core.common.storage.PlatformFile
import java.io.InputStream

internal expect fun createNoMediaFile(directory: PlatformFile)

internal expect fun isImage(name: String?, openStream: () -> InputStream): Boolean
