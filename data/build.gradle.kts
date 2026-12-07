plugins {
    alias(mihonx.plugins.kotlin.multiplatform)
    alias(mihonx.plugins.spotless)

    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.sqldelight)
    alias(libs.plugins.metro)
}

kotlin {
    android {
        namespace = "tachiyomi.data"

        withHostTest { }
    }

    compilerOptions {
        optIn.add("kotlinx.serialization.ExperimentalSerializationApi")
    }

    sourceSets {
        commonMain.dependencies {
            implementation(projects.sourceApi)
            implementation(projects.domain)
            implementation(projects.core.common)
            implementation(projects.core.metro)

            implementation(libs.metro.runtime)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.serialization.jsonOkio)
            implementation(libs.kotlinx.serialization.protobuf)

            implementation(libs.kotlinx.datetime)

            implementation(libs.androidx.paging.common)
            implementation(libs.androidx.sqlite.bundled)
            implementation(libs.sqldelight.androidxDriver)
            implementation(libs.sqldelight.async)
            implementation(libs.sqldelight.coroutines)
        }

        androidMain.dependencies {
            implementation(libs.androidx.core)
            implementation(libs.sqldelight.androidxPaging)
        }

        jvmCommonTest.dependencies {
            implementation(libs.bundles.test)
            implementation(libs.kotlinx.coroutines.test)
            runtimeOnly(libs.junit.platform.launcher)
        }
    }
}

sqldelight {
    databases {
        create("Database") {
            packageName.set("tachiyomi.data")
            dialect(libs.sqldelight.sqliteDialect338)
            schemaOutputDirectory.set(project.file("./src/commonMain/sqldelight"))
            generateAsync.set(true)
        }
    }
}

// SQLDelight's generated queries return values that are fine to ignore
tasks.withType<org.jetbrains.kotlin.gradle.tasks.BaseKotlinCompile>().configureEach {
    returnValueCheckerMode = org.jetbrains.kotlin.gradle.dsl.ReturnValueCheckerMode.Check
}
