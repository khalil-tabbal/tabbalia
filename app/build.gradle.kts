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

/** Dessine « Version x.y.z » pour l'écran de démarrage, où Android n'accepte que des images. */
abstract class DrawVersion : DefaultTask() {
    @get:Input abstract val versionName: Property<String>
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val glyphs: RegularFileProperty
    @get:OutputDirectory abstract val output: DirectoryProperty

    @TaskAction
    fun draw() {
        val shapes = glyphs.get().asFile.readLines().filterNot { it.startsWith("#") }
            .map { it.split("|") }.associate { (name, width, path) -> name to (width.toInt() to path) }
        val letters = "Version ${versionName.get()}".map {
            shapes[if (it == ' ') "space" else "$it"]
                ?: throw GradleException("Caractère « $it » absent de version-glyphs.txt")
        }
        val length = letters.sumOf { it.first }
        // Même cadre de 200 x 80 dp que le nom ; une version très longue rétrécit au lieu de déborder.
        val scale = minOf(0.018f, 196f / length)
        var x = (200 - length * scale) / 2
        val paths = letters.joinToString("\n") { (width, path) ->
            val group = """    <group android:translateX="$x" android:translateY="74" android:scaleX="$scale" android:scaleY="-$scale"><path android:fillColor="#FFFFFF" android:pathData="$path" /></group>"""
            x += width * scale
            if (path.isEmpty()) "" else group
        }
        output.file("drawable/splash_version.xml").get().asFile.apply { parentFile.mkdirs() }.writeText(
            """<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="200dp" android:height="80dp" android:viewportWidth="200" android:viewportHeight="80">
$paths
</vector>
""",
        )
    }
}

androidComponents.onVariants { variant ->
    val draw = tasks.register<DrawVersion>("draw${variant.name.replaceFirstChar { it.uppercase() }}Version") {
        versionName = variant.outputs.single().versionName
        glyphs = layout.projectDirectory.file("version-glyphs.txt")
    }
    variant.sources.res?.addGeneratedSourceDirectory(draw, DrawVersion::output)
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
