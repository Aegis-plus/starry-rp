plugins {
    alias(libs.plugins.starry.android.feature)
}

// F1 (owner: agent B): connection profiles, model list, connection test.
dependencies {
    implementation(project(":core:prompt"))
}
