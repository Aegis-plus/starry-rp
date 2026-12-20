plugins {
    alias(libs.plugins.starry.jvm.library)
}

dependencies {
    api(project(":core:model"))
    api(libs.junit)
    api(libs.kotlin.test)
    api(libs.kotlinx.coroutines.test)
}
