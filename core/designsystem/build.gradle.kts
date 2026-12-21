plugins {
    alias(libs.plugins.starry.android.library.compose)
}

dependencies {
    api(libs.androidx.compose.material3)
    api(libs.androidx.compose.foundation)
    api(libs.androidx.compose.ui)
    api(libs.androidx.compose.material.iconsExtended)
    implementation(libs.material.color.utilities)
    implementation(libs.coil.compose)
}
