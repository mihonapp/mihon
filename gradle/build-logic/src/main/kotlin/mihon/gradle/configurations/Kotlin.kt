package mihon.gradle.configurations

import com.gradleup.tapmoc.configureJavaCompatibility
import mihon.gradle.extensions.mihonx
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.HasConfigurableKotlinCompilerOptions
import org.jetbrains.kotlin.gradle.dsl.KotlinBaseExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinCommonCompilerOptions
import org.jetbrains.kotlin.gradle.dsl.ReturnValueCheckerMode
import org.jetbrains.kotlin.gradle.tasks.BaseKotlinCompile

fun Project.configureKotlin() {
    configureJavaCompatibility(mihonx.versions.java.get().toInt())
    // Set on the tasks because the kotlin extension's returnValueCheckerMode doesn't reach AGP's built-in Kotlin
    tasks.withType<BaseKotlinCompile>().configureEach {
        returnValueCheckerMode.set(ReturnValueCheckerMode.Full)
    }
}

@Suppress("Unused")
private fun Project.kotlin(block: KotlinBaseExtension.() -> Unit) {
    extensions.configure(block)
}

@Suppress("Unused")
private fun KotlinBaseExtension.compilerOptions(block: KotlinCommonCompilerOptions.() -> Unit) {
    if (this is HasConfigurableKotlinCompilerOptions<*>) compilerOptions(block)
}
