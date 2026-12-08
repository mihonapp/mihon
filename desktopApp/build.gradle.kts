import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
    alias(libs.plugins.kotlin.compose.compiler)
    alias(libs.plugins.jetbrains.compose)
    alias(mihonx.plugins.spotless)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        optIn.add("kotlinx.serialization.ExperimentalSerializationApi")
    }
}

compose.desktop {
    application {
        mainClass = "mihon.desktop.MainKt"
        // dex2jar-translated Android DEX bytecode omits Java 7+ StackMapTable frames
        // (and R8-obfuscated DEX classes cannot resolve common superclasses during ASM frame computation).
        jvmArgs("-Xverify:none")

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "Kybio"
            packageVersion = "1.0.0"
            description = "Manga reader"
            vendor = "Kybio"
            licenseFile.set(rootProject.file("LICENSE"))
            windows {
                // Fixed so new installers upgrade existing installs instead of adding a second copy.
                upgradeUuid = "9498725e-e643-45a2-bd7b-6bdc26cc75d7"
                menuGroup = "Kybio"
                iconFile.set(project.file("packaging/kybio.ico"))
            }
            macOS {
                iconFile.set(project.file("packaging/kybio.icns"))
            }
            linux {
                iconFile.set(project.file("packaging/kybio.png"))
            }
        }
    }
}

tasks.withType<Test> {
    useJUnitPlatform()
}

dependencies {
    implementation(projects.core.common)
    implementation(projects.core.metro)
    implementation(projects.core.archive)
    implementation(projects.core.backup)
    implementation(projects.coreMetadata)
    implementation(projects.domain)
    implementation(projects.data)
    implementation(projects.sourceApi)
    implementation(projects.sourceLocal)
    implementation(projects.extensionCompatJvm)
    implementation(projects.i18n)

    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.serialization.protobuf)
    implementation(libs.xmlutil.serialization)
    implementation(libs.okio)
    implementation(libs.bundles.okhttp)

    testImplementation(libs.bundles.test)
    testImplementation(libs.kotlinx.coroutines.test)
    testRuntimeOnly(libs.junit.platform.launcher)
}
