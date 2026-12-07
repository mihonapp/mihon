package eu.kanade.tachiyomi.source.model

actual abstract class PlatformUri {
    actual abstract override fun toString(): String

    companion object {
        fun parse(value: String): PlatformUri = SimplePlatformUri(value)
    }
}

private class SimplePlatformUri(val value: String) : PlatformUri() {
    override fun equals(other: Any?): Boolean = this === other || (other is SimplePlatformUri && value == other.value)

    override fun hashCode(): Int = value.hashCode()

    override fun toString(): String = value
}
