plugins {
    alias(mihonx.plugins.kotlin.multiplatform)
    alias(mihonx.plugins.spotless)

    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "tachiyomi.core.metadata"
    }

    sourceSets {
        commonMain.dependencies {
            implementation(projects.sourceApi)

            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.serialization.jsonOkio)
            implementation(libs.kotlinx.serialization.protobuf)
            implementation(libs.xmlutil.core)
            implementation(libs.xmlutil.serialization)
        }

        jvmTest.dependencies {
            implementation(libs.bundles.test)
            runtimeOnly(libs.junit.platform.launcher)
        }
    }
}
