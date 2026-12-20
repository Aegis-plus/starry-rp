plugins {
    alias(libs.plugins.starry.jvm.library)
    alias(libs.plugins.kotlin.serialization)
}

// F1 (owner: agent B): LLM clients for every ApiProvider. Pure JVM, plain OkHttp
// (SSE/NDJSON read line by line; cancelling the collector cancels the call).
dependencies {
    api(project(":core:model"))
    api(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
