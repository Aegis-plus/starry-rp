import com.aegisplus.starry.buildlogic.STARRY_JAVA_VERSION
import com.aegisplus.starry.buildlogic.configureKotlinCompilerOptions
import com.aegisplus.starry.buildlogic.int
import com.aegisplus.starry.buildlogic.lib
import com.aegisplus.starry.buildlogic.libs
import com.aegisplus.starry.buildlogic.starryNamespace
import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

/** Android library module with a namespace derived from its Gradle path. */
class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.library")

        extensions.configure<LibraryExtension> {
            namespace = starryNamespace()
            compileSdk {
                version = release(libs.int("compileSdk")) {
                    minorApiLevel = libs.int("compileSdkMinor")
                }
            }
            defaultConfig {
                minSdk = libs.int("minSdk")
                testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                consumerProguardFiles("consumer-rules.pro")
            }
            compileOptions {
                sourceCompatibility = STARRY_JAVA_VERSION
                targetCompatibility = STARRY_JAVA_VERSION
            }
            testOptions.unitTests.isReturnDefaultValues = true
        }
        configureKotlinCompilerOptions()

        dependencies {
            add("testImplementation", libs.lib("junit"))
            add("testImplementation", libs.lib("kotlin-test"))
        }
    }
}
