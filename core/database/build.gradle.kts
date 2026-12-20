plugins {
    alias(libs.plugins.starry.android.library)
    alias(libs.plugins.starry.android.room)
    alias(libs.plugins.starry.hilt)
}

dependencies {
    api(project(":core:model"))
    implementation(libs.kotlinx.serialization.json)
}
