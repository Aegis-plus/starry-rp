plugins {
    alias(libs.plugins.starry.jvm.library)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(project(":core:model"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.jtokkit)
    testImplementation(project(":core:testing"))
}

// AndroidRegexCompatTest scans every module's main sources: re-run it when any of them changes.
tasks.withType<Test>().configureEach {
    inputs.files(
        fileTree(rootDir) {
            include("**/src/main/**/*.kt")
            exclude("**/build/**", ".claude/**")
        },
    ).withPropertyName("allMainSources").withPathSensitivity(PathSensitivity.RELATIVE)
}
