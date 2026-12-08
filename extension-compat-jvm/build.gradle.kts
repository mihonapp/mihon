import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
    alias(mihonx.plugins.spotless)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

tasks.withType<Test> {
    useJUnitPlatform()
    jvmArgs("-Xverify:none")
}

dependencies {
    implementation(projects.sourceApi)
    implementation(projects.sourceLocal)
    implementation(projects.core.common)
    implementation(projects.core.backup)
    implementation(projects.domain)

    implementation(libs.injekt)
    implementation(libs.bundles.okhttp)
    implementation(libs.jsoup)
    implementation(libs.rxJava)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.serialization.protobuf)
    implementation(libs.xmlutil.serialization)
    implementation(libs.okio)
    implementation(libs.dex2jar.translator)

    testImplementation(libs.bundles.test)
    testImplementation(libs.kotlinx.coroutines.test)
    testRuntimeOnly(libs.junit.platform.launcher)
}
