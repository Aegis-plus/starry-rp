plugins {
    alias(libs.plugins.starry.android.feature)
}

// F1 (owner: agent D): chat screen.
dependencies {
    implementation(project(":core:generation"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.commonmark)
    implementation(libs.commonmark.ext.gfm.strikethrough)
}
