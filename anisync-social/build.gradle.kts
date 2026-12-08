@file:Suppress("UnstableApiUsage")

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import javax.inject.Inject

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.dagger.hilt)
    alias(libs.plugins.apollo)
    alias(libs.plugins.ksp)
}

abstract class StageAniSyncSources : DefaultTask() {
    @get:InputDirectory
    abstract val sourceDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @get:Inject
    abstract val fileSystemOperations: FileSystemOperations

    @TaskAction
    fun stageSources() {
        fileSystemOperations.sync {
            from(sourceDirectory)
            into(outputDirectory)
            // The upstream @HiltAndroidApp class belongs to its standalone app, not this library.
            exclude("**/AniSyncApplication.kt")
        }
    }
}

val aniSyncRoot = layout.projectDirectory.dir("../vendor/AniSync/app/src/main")

android {
    namespace = "com.anisync.android"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
        // AniSync references R.string.app_name, which its standalone app normally
        // receives from its app build configuration. Define it in this library namespace.
        resValue("string", "app_name", "Ryko")
        buildConfigField("String", "APPLICATION_ID", "\"com.ryko.app\"")
        buildConfigField("String", "VERSION_NAME", "\"1.0.0\"")
        buildConfigField("int", "VERSION_CODE", "1")
        buildConfigField("String", "BUILD_TYPE", "\"library\"")
        buildConfigField("String", "FLAVOR", "\"stable\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
        // AGP 9 disables generated resource values by default.
        // Required for the resValue("string", "app_name", "Ryko") above.
        resValues = true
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
        // Each variant gets its own generated source directory and staging task.
        val variantName = variant.name.replaceFirstChar { it.uppercase() }
        val syncTask = tasks.register<StageAniSyncSources>("syncAniSync${variantName}Sources") {
            sourceDirectory.set(aniSyncRoot.dir("java"))
        }
        // AniSync consists of Kotlin sources; use AGP 9's Kotlin variant source API.
        variant.sources.kotlin?.addGeneratedSourceDirectory(
            syncTask,
            StageAniSyncSources::outputDirectory,
        )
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
        plugin("com.apollographql.cache:normalized-cache-apollo-compiler-plugin:${libs.versions.apolloCache.get()}")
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
    implementation(libs.apollo.cache)
    implementation(libs.apollo.cache.sqlite)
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
