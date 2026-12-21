plugins {
    alias(libs.plugins.starry.android.feature)
}

dependencies {
    // Shows "writing…" on chats with a running generation.
    implementation(project(":core:generation"))
}
