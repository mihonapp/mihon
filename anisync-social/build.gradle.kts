@file:Suppress("UnstableApiUsage")

import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.dagger.hilt)
    alias(libs.plugins.apollo)
    alias(libs.plugins.ksp)
}

val aniSyncRoot = layout.projectDirectory.dir("../vendor/AniSync/app/src/main")
val generatedAniSyncSources = layout.buildDirectory.dir("generated/anisync/kotlin")
val syncAniSyncSources = tasks.register<Sync>("syncAniSyncSources") {
    from(aniSyncRoot.dir("java"))
    into(generatedAniSyncSources)
    // AniSync's original Application is an app-only @HiltAndroidApp entry point.
    // This library uses RykoApplication and a local non-Hilt compatibility class instead.
    exclude("**/AniSyncApplication.kt")
}

android {
    namespace = "com.anisync.android"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
        buildConfigField("String", "APPLICATION_ID", "\"com.ryko.app\"")
        buildConfigField("String", "VERSION_NAME", "\"1.0.0\"")
        buildConfigField("int", "VERSION_CODE", "1")
        buildConfigField("String", "BUILD_TYPE", "\"library\"")
        buildConfigField("String", "FLAVOR", "\"stable\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        getByName("main") {
            res.directories.add(aniSyncRoot.dir("res").asFile.absolutePath)
            assets.directories.add(aniSyncRoot.dir("assets").asFile.absolutePath)
            manifest.srcFile("src/main/AndroidManifest.xml")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

androidComponents {
    onVariants { variant ->
        variant.sources.java?.addGeneratedSourceDirectory(syncAniSyncSources) {
            generatedAniSyncSources
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

ksp {
    arg("room.schemaLocation", rootProject.file("vendor/AniSync/app/schemas").absolutePath)
}

apollo {
    service("anisync") {
        packageName.set("com.anisync.android")
        srcDir(aniSyncRoot.dir("graphql"))
        schemaFile.set(aniSyncRoot.file("graphql/schema.graphqls"))
        generateKotlinModels.set(true)
        plugin("com.apollographql.cache:normalized-cache-apollo-compiler-plugin:1.0.9")
        pluginArgument("com.apollographql.cache.packageName", "com.anisync.android")
        mapScalar("Json", "kotlin.Any", "com.apollographql.apollo.api.AnyAdapter")
        mapScalar("CountryCode", "kotlin.String", "com.apollographql.apollo.api.StringAdapter")
        mapScalar("FuzzyDateInt", "kotlin.Int", "com.apollographql.apollo.api.IntAdapter")
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.core:core-remoteviews:1.1.0")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.0")
    implementation("androidx.lifecycle:lifecycle-process:2.11.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material3.adaptive:adaptive:1.3.0")
    implementation("androidx.compose.material3.adaptive:adaptive-layout:1.3.0")
    implementation("androidx.compose.material3.adaptive:adaptive-navigation:1.3.0")
    implementation("androidx.window:window-core:1.5.0")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
    implementation("com.google.dagger:hilt-android:2.60.1")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.runtime:runtime")
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    ksp("com.google.dagger:hilt-android-compiler:2.60.1")
    implementation("androidx.hilt:hilt-navigation-compose:1.4.0")
    implementation("androidx.hilt:hilt-lifecycle-viewmodel-compose:1.4.0")
    implementation("com.apollographql.apollo:apollo-runtime:5.2.0")
    implementation("com.apollographql.cache:normalized-cache:1.0.9")
    implementation("com.apollographql.cache:normalized-cache-sqlite:1.0.9")
    implementation("io.coil-kt.coil3:coil-compose:3.6.3")
    implementation("io.coil-kt.coil3:coil-gif:3.6.3")
    implementation("io.coil-kt.coil3:coil-svg:3.6.3")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")
    implementation("com.materialkolor:material-kolor-material3:6.0.0")
    implementation("org.jsoup:jsoup:1.23.2")
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-ui-compose:1.11.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.11.1")
    implementation("androidx.security:security-crypto:1.1.0")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("androidx.work:work-analytics:2.12.0")
    implementation("androidx.hilt:hilt-work:1.4.0")
    ksp("androidx.hilt:hilt-compiler:1.4.0")
    implementation("org.jetbrains.kotlinx:kotlinx-collections-immutable:0.5.2")
    implementation("sh.calvin.reorderable:reorderable:3.1.0")
    implementation("com.squareup.okhttp3:okhttp:5.5.0")
    implementation("androidx.biometric:biometric:1.4.0-alpha07")
    implementation("androidx.biometric:biometric-compose:1.4.0-alpha07")
}
