plugins {
    alias(mihonx.plugins.kotlin.multiplatform)
    alias(mihonx.plugins.spotless)

    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.metro)
}

kotlin {
    android {
        namespace = "tachiyomi.domain"

        withHostTest { }
    }

    compilerOptions {
        freeCompilerArgs.add("-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi")
    }

    sourceSets {
        commonMain.dependencies {
            implementation(projects.sourceApi)
            implementation(projects.core.common)
            implementation(projects.core.metro)

            implementation(libs.metro.runtime)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.bundles.serialization)

            implementation(libs.kotlinx.datetime)

            api(libs.androidx.paging.common)

            compileOnly(project.dependencies.platform(libs.androidx.compose.bom))
            compileOnly(libs.androidx.compose.runtimeAnnotation)
        }

        jvmCommonTest.dependencies {
            implementation(libs.bundles.test)
            implementation(libs.kotlinx.coroutines.test)
            runtimeOnly(libs.junit.platform.launcher)
        }
    }
}
