plugins {
    alias(mihonx.plugins.kotlin.multiplatform)
    alias(mihonx.plugins.spotless)

    alias(libs.plugins.metro)
}

kotlin {
    android {
        namespace = "tachiyomi.source.local"

        withHostTest { }
    }

    compilerOptions {
        optIn.add("kotlinx.serialization.ExperimentalSerializationApi")
    }

    sourceSets {
        commonMain.dependencies {
            implementation(projects.sourceApi)
            implementation(projects.i18n)

            implementation(projects.core.archive)
            implementation(projects.core.common)
            implementation(projects.coreMetadata)
            implementation(projects.domain)

            implementation(libs.metro.runtime)
            implementation(libs.bundles.serialization)
            implementation(libs.kotlinx.datetime)
        }

        jvmCommonMain.dependencies {
            implementation(libs.jsoup)
        }

        androidMain.dependencies {
            implementation(libs.unifile)
        }

        jvmCommonTest.dependencies {
            implementation(libs.bundles.test)
            implementation(libs.kotlinx.coroutines.test)
            runtimeOnly(libs.junit.platform.launcher)
        }
    }
}
