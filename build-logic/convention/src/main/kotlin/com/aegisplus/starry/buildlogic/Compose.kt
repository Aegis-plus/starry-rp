package com.aegisplus.starry.buildlogic

import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies

/** Compose BOM, tooling and test dependencies for any Compose module. */
internal fun Project.configureCompose() {
    dependencies {
        val bom = libs.lib("androidx-compose-bom")
        add("implementation", platform(bom))
        add("androidTestImplementation", platform(bom))
        add("implementation", libs.lib("androidx-compose-ui-tooling-preview"))
        add("debugImplementation", libs.lib("androidx-compose-ui-tooling"))
        add("debugImplementation", libs.lib("androidx-compose-ui-test-manifest"))
        add("androidTestImplementation", libs.lib("androidx-compose-ui-test-junit4"))
    }
}
