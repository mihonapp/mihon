plugins {
    alias(mihonx.plugins.kotlin.multiplatform)
    alias(mihonx.plugins.spotless)

    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "mihon.core.archive"

        withHostTest { }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.common)
        }

        jvmCommonMain.dependencies {
            implementation(libs.jsoup)
        }

        androidMain.dependencies {
            implementation(libs.archive)
            implementation(libs.unifile)
        }

        jvmCommonTest.dependencies {
            implementation(libs.bundles.test)
            runtimeOnly(libs.junit.platform.launcher)
        }
    }
}
