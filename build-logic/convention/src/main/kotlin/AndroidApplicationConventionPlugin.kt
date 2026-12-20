import com.aegisplus.starry.buildlogic.STARRY_JAVA_VERSION
import com.aegisplus.starry.buildlogic.configureKotlinCompilerOptions
import com.aegisplus.starry.buildlogic.int
import com.aegisplus.starry.buildlogic.libs
import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

/** Android app module. Kotlin is built into AGP 9, so no Kotlin plugin is applied. */
class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.application")

        extensions.configure<ApplicationExtension> {
            compileSdk {
                version = release(libs.int("compileSdk")) {
                    minorApiLevel = libs.int("compileSdkMinor")
                }
            }
            defaultConfig {
                minSdk = libs.int("minSdk")
                targetSdk = libs.int("targetSdk")
                testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                vectorDrawables.useSupportLibrary = true
            }
            compileOptions {
                sourceCompatibility = STARRY_JAVA_VERSION
                targetCompatibility = STARRY_JAVA_VERSION
            }
            packaging {
                resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
            }
            lint {
                abortOnError = true
                checkDependencies = true
                warningsAsErrors = false
            }
        }
        configureKotlinCompilerOptions()
    }
}
