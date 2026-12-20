plugins {
    alias(libs.plugins.starry.android.feature)
}

// F1 (owner: agent D): chat screen.
dependencies {
    implementation(project(":core:generation"))
}
