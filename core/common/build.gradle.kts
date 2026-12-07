plugins {
    alias(mihonx.plugins.kotlin.multiplatform)
    alias(mihonx.plugins.spotless)

    alias(libs.plugins.metro)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "eu.kanade.tachiyomi.core.common"

        withHostTest { }
    }

    compilerOptions {
        freeCompilerArgs.addAll(
            "-Xexpect-actual-classes",
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
            "-opt-in=kotlinx.serialization.ExperimentalSerializationApi",
        )
    }

    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.metro)
            implementation(projects.i18n)

            api(libs.okio)
            api(libs.kotlinx.coroutines.core)
            api(libs.kotlinx.serialization.json)
            api(libs.kotlinx.serialization.jsonOkio)

            implementation(libs.metro.runtime)
        }

        jvmCommonMain.dependencies {
            api(libs.rxJava)

            api(libs.okhttp.core)
            api(libs.okhttp.logging)
            api(libs.okhttp.brotli)
            api(libs.okhttp.dnsOverHttps)

            api(libs.apollo)

            implementation(libs.jsoup)

            // Sort
            implementation(libs.natural.comparator)
        }

        androidMain.dependencies {
            api(libs.logcat)

            implementation(libs.image.decoder)

            api(libs.unifile)
            implementation(libs.archive)

            api(libs.androidx.preference)
            implementation(libs.androidx.webkit)

            // JavaScript engine
            implementation(libs.quickJs)
        }

        jvmCommonTest.dependencies {
            implementation(libs.bundles.test)
            implementation(libs.kotlinx.coroutines.test)
            runtimeOnly(libs.junit.platform.launcher)
        }
    }
}
