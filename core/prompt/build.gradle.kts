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
