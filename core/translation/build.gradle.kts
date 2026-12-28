plugins {
    alias(mihonx.plugins.android.library)
    alias(mihonx.plugins.spotless)

    alias(libs.plugins.metro)
}

android {
    namespace = "mihon.core.translation"

    defaultConfig {
        consumerProguardFiles("consumer-rules.pro")

        ndk {
            // The language model doesn't fit in the memory 32-bit apps can use
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
        externalNativeBuild {
            cmake {
                // Too slow to use otherwise, even when debugging
                arguments += "-DCMAKE_BUILD_TYPE=Release"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }
}

dependencies {
    implementation(projects.core.common)
    implementation(projects.core.metro)

    implementation(libs.image.decoder)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.metro.runtime)
    implementation(libs.okhttp.zstd)

    // 1.28 crashes on processors it doesn't know, and later versions send usage data to Microsoft
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.27.0")

    // Runs the Firefox translation models
    implementation("io.github.yinvoke:foxlet:0.5.0@aar")

    testImplementation(libs.bundles.test)
    testRuntimeOnly(libs.junit.platform.launcher)
}
