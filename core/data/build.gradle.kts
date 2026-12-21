plugins {
    alias(libs.plugins.starry.android.library)
    alias(libs.plugins.starry.hilt)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:common"))
    implementation(project(":core:database"))
    implementation(project(":core:datastore"))
    api(project(":core:llm"))
    implementation(project(":core:card"))
    implementation(project(":core:stformat"))
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.datastore.preferences)
}
