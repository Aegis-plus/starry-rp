plugins {
    alias(libs.plugins.starry.android.library)
    alias(libs.plugins.starry.hilt)
}

dependencies {
    api(project(":core:model"))
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.tink.android)
    implementation(libs.androidx.core.ktx)
}
