package com.aegisplus.starry.buildlogic

import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType

val Project.libs: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

fun VersionCatalog.lib(alias: String) = findLibrary(alias).get()

fun VersionCatalog.int(alias: String): Int = findVersion(alias).get().requiredVersion.toInt()

/** Java/Kotlin bytecode target shared by every module. */
val STARRY_JAVA_VERSION: JavaVersion = JavaVersion.VERSION_17
const val STARRY_NAMESPACE = "com.aegisplus.starry"

/** ":core:designsystem" -> "com.aegisplus.starry.core.designsystem" */
fun Project.starryNamespace(): String =
    STARRY_NAMESPACE + path.replace(':', '.').replace('-', '_')
