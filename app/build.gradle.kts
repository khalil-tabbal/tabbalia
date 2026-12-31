plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Clé de signature fournie par la CI au moment d'une version. Jamais dans le dépôt.
val keystore = System.getenv("TABBALIA_KEYSTORE_FILE")

android {
    namespace = "io.github.khaliltabbal.tabbalia"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "io.github.khaliltabbal.tabbalia"
        minSdk = 26
        targetSdk = 37
        versionCode = (System.getenv("TABBALIA_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("TABBALIA_VERSION_NAME") ?: "0.1.0-dev"
    }

    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore)
                storePassword = System.getenv("TABBALIA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("TABBALIA_KEY_ALIAS")
                keyPassword = System.getenv("TABBALIA_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release { signingConfig = signingConfigs.findByName("release") }
    }

    buildFeatures { compose = true }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    lint {
        warningsAsErrors = true
        // Les mises à jour de dépendances ont leur propre suivi : elles ne doivent pas casser la CI.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
