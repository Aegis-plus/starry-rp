plugins {
    alias(libs.plugins.starry.android.library)
    alias(libs.plugins.starry.hilt)
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:common"))
    implementation(project(":core:database"))
    implementation(project(":core:datastore"))
    api(project(":core:llm"))
    implementation(project(":core:card"))
    implementation(project(":core:stformat"))
    testImplementation(libs.kotlinx.coroutines.test)
}
