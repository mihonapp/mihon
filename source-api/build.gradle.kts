plugins {
    alias(mihonx.plugins.kotlin.multiplatform)
    alias(mihonx.plugins.spotless)

    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "eu.kanade.tachiyomi.source"

        optimization {
            consumerKeepRules.apply {
                publish = true
                file("consumer-proguard.pro")
            }
        }
    }

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.common)

            implementation(libs.kotlinx.serialization.json)

            compileOnly(project.dependencies.platform(libs.androidx.compose.bom))
            compileOnly(libs.androidx.compose.runtimeAnnotation)
        }

        jvmCommonMain.dependencies {
            implementation(libs.injekt)
            implementation(libs.rxJava)
            implementation(libs.jsoup)
        }

        androidMain.dependencies {
            implementation(libs.androidx.preference)
        }
    }
}
