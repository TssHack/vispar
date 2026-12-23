import groovy.json.JsonSlurper
import java.awt.Image
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/** One version for every platform: the one in the Expo configuration. */
val expo = (JsonSlurper().parse(rootDir.resolve("../app.json")) as Map<*, *>)["expo"] as Map<*, *>
val expoAndroid = expo["android"] as Map<*, *>

android {
    namespace = "com.fazli.vispar"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = expoAndroid["package"] as String
        minSdk = 24
        targetSdk = 36
        versionCode = expoAndroid["versionCode"] as Int
        versionName = expo["version"] as String
        // The decoder brings its code for each of them. x86_64 is for the emulators of the tests.
        ndk.abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        // The same two values as the Expo build, from the secrets of the workflow. Without them the public server is asked.
        buildConfigField("String", "API_BASE", "\"${System.getenv("EXPO_PUBLIC_API_BASE").orEmpty()}\"")
        buildConfigField("String", "API_KEY", "\"${System.getenv("EXPO_PUBLIC_API_KEY").orEmpty()}\"")
    }

    // The key of the released APKs, so that this app installs over them. Without it: the key of the machine.
    System.getenv("VISPAR_KEYSTORE")?.let { path ->
        signingConfigs.named("debug") {
            storeFile = file(path)
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // The released APKs carry this key too.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        // Compressed, as in the released APKs: the decoder is most of the size.
        jniLibs.useLegacyPackaging = true
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
    }
}

/** The icons, the TV banner and the fonts are the files of the Expo app, not copies in the repository. */
abstract class SharedAssets : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val assets: DirectoryProperty

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun copy() {
        val from = assets.get().asFile
        val to = output.get().asFile
        to.deleteRecursively()
        val files = mapOf(
            "android-icon-background.png" to "drawable-nodpi/icon_background.png",
            "android-icon-foreground.png" to "drawable-nodpi/icon_foreground.png",
            "android-icon-monochrome.png" to "drawable-nodpi/icon_monochrome.png",
            "android-icon.png" to "drawable-nodpi/icon_whole.png",
            "splash-icon.png" to "drawable-nodpi/start_icon.png",
            "tv-banner.png" to "drawable-xhdpi/tv_banner.png",
        ) + listOf("Regular", "Medium", "SemiBold", "Bold", "ExtraBold").associate { "fonts/Arad-$it.ttf" to "font/arad_${it.lowercase()}.ttf" }
        files.forEach { (source, target) -> from.resolve(source).copyTo(to.resolve(target), overwrite = true) }
        // The one beside a notification is 24 dp wide.
        val small = BufferedImage(96, 96, BufferedImage.TYPE_INT_ARGB)
        val whole = ImageIO.read(from.resolve("android-icon-monochrome.png"))
        small.createGraphics().drawImage(whole.getScaledInstance(96, 96, Image.SCALE_SMOOTH), 0, 0, null)
        ImageIO.write(small, "png", to.resolve("drawable-xxxhdpi/icon_notification.png").apply { parentFile.mkdirs() })
    }
}

val sharedAssets = tasks.register<SharedAssets>("sharedAssets") {
    assets = rootDir.resolve("../assets")
}

androidComponents.onVariants { it.sources.res?.addGeneratedSourceDirectory(sharedAssets, SharedAssets::output) }

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    // Only for pulling a list down.
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.core.splash)
    implementation(libs.lifecycle.compose)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.coil.okhttp)
    // Plays the films. The Expo app uses the same version.
    implementation(libs.libvlc)
}
