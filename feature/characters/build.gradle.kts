plugins {
    alias(libs.plugins.starry.android.feature)
}

dependencies {
    implementation(project(":core:card"))
    implementation(libs.androidx.activity.compose)
}
