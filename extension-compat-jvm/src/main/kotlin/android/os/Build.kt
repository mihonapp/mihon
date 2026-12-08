package android.os

object Build {
    const val MANUFACTURER: String = "Desktop"
    const val MODEL: String = "JVM"
    const val BRAND: String = "Desktop"
    const val DEVICE: String = "JVM"
    const val PRODUCT: String = "KybioDesktop"

    object VERSION {
        const val SDK_INT: Int = 34
        const val RELEASE: String = "14"
    }

    @Suppress("ClassName", "ktlint:standard:class-naming")
    object VERSION_CODES {
        const val O: Int = 26
        const val P: Int = 28
        const val Q: Int = 29
        const val R: Int = 30
        const val S: Int = 31
        const val TIRAMISU: Int = 33
        const val UPSIDE_DOWN_CAKE: Int = 34
    }
}
