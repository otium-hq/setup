import org.yaml.snakeyaml.Yaml

buildscript {
    dependencies { classpath(libs.snakeyaml) }
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.spotless)
    alias(libs.plugins.kover)
}

// Reason: cfg.yml is the single source of config; each top-level env becomes a product flavor, `product` holds constants
val cfgAll: Map<String, Map<String, Any>> = Yaml().load(rootProject.file("cfg.yml").readText())
val cfg = cfgAll.filterKeys { it != "product" }
val product = cfgAll.getValue("product")
val secretNames: List<String> =
    rootProject
        .file("template-secrets.env")
        .readLines()
        .filter { it.contains("=") }
        .map { it.substringBefore("=").trim() }
        // Reason: release-signing secrets are for the build, never baked into the APK's BuildConfig
        .filterNot { it.startsWith("OTIUM_RELEASE_") }

fun constantName(key: String): String = key.replace(Regex("([a-z])([A-Z])"), "$1_$2").uppercase()

android {
    namespace = "run.otium.setup"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "run.otium.setup"
        minSdk = 30
        targetSdk = 37
        // Reason: F-Droid only offers an update when versionCode grows; CI pipelines number upward
        versionCode = System.getenv("CI_PIPELINE_IID")?.toInt() ?: 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // secrets come from the build environment, never from cfg.yml
        secretNames.forEach { name ->
            buildConfigField("String", name, "\"${System.getenv(name).orEmpty()}\"")
        }
        product.forEach { (key, value) ->
            when (value) {
                is List<*> -> buildConfigField("String[]", constantName(key), value.joinToString(", ", "new String[] {", "}") { "\"$it\"" })
                else -> buildConfigField("String", constantName(key), "\"$value\"")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    flavorDimensions += "env"
    productFlavors {
        cfg.forEach { (env, values) ->
            create(env) {
                dimension = "env"
                values.forEach { (key, value) ->
                    when (value) {
                        is Boolean -> buildConfigField("boolean", constantName(key), value.toString())
                        else -> buildConfigField("String", constantName(key), "\"$value\"")
                    }
                }
            }
        }
    }

    signingConfigs {
        // Reason: only the publish job has the key (decoded from OTIUM_RELEASE_KEYSTORE_B64); release builds elsewhere stay unsigned
        System.getenv("OTIUM_RELEASE_KEYSTORE")?.let { path ->
            create("release") {
                storeFile = file(path)
                storePassword = System.getenv("OTIUM_RELEASE_KEYSTORE_PASSWORD")
                keyAlias = "otium-release"
                keyPassword = storePassword
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
        }
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)

    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.robolectric)
    testImplementation(libs.assertj)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)

    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.assertj)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
}

spotless {
    kotlin {
        target("src/**/*.kt")
        // Reason: composables are PascalCase by Compose convention
        ktlint(libs.versions.ktlint.get())
            .editorConfigOverride(mapOf("ktlint_function_naming_ignore_when_annotated_with" to "Composable"))
    }
    kotlinGradle {
        target("*.gradle.kts")
        ktlint(libs.versions.ktlint.get())
    }
}

kover {
    reports {
        filters {
            excludes {
                // Reason: generated code, and the platform wiring (screens, installer, admin receiver) is covered by src/androidTest
                classes(
                    "*.BuildConfig",
                    "*.MainActivity*",
                    "*.ComposableSingletons\$MainActivityKt*",
                    "*.LoginRows*",
                    "*.LockedLogins*",
                    "*.SetupRows*",
                    "*.PagesKt*",
                    "*.ProgressPageKt*",
                    "*.Alive",
                    "*.StatusPage*",
                    "*.Refusal",
                    "*.ThemeKt*",
                    "*.Joining*",
                    "*.Installer*",
                    "*.Phone*",
                    "*.MercuryApp*",
                    "*.AdminReceiver",
                    "*.OwnerConfig*",
                    "*.Accessibility",
                    "*.SignIn",
                    "*.SecondTry",
                    "*.SignInService*",
                    "*.ScreenKt",
                    "*.DavAccount*",
                    "*.SignInScript",
                    "*.SignInStepsKt",
                    "*.Step*",
                    "*.Cover",
                    "*.Cover\$*",
                )
            }
        }
        verify {
            rule { minBound(80) }
        }
    }
}
