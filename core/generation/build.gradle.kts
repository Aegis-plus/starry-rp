plugins {
    alias(libs.plugins.starry.android.library)
    alias(libs.plugins.starry.hilt)
}

// F1 (owner: agent D): GenerateReply use case + foreground GenerationService.
dependencies {
    api(project(":core:data"))
    api(project(":core:prompt"))
    implementation(project(":core:common"))
    implementation(libs.androidx.core.ktx)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
