package com.aegisplus.starry.buildlogic

import org.gradle.api.Project
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

/** Kotlin options shared by Android and JVM modules. */
internal fun Project.configureKotlinCompilerOptions() {
    tasks.withType<KotlinCompile>().configureEach {
        compilerOptions {
            jvmTarget.set(JvmTarget.fromTarget(STARRY_JAVA_VERSION.toString()))
            freeCompilerArgs.addAll(
                "-opt-in=kotlin.RequiresOptIn",
            )
        }
    }
}

internal fun Project.configureJvmLibrary() {
    extensions.configure<JavaPluginExtension> {
        sourceCompatibility = STARRY_JAVA_VERSION
        targetCompatibility = STARRY_JAVA_VERSION
    }
    configureKotlinCompilerOptions()
}
