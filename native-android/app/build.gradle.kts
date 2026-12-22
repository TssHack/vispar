import groovy.json.JsonSlurper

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
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
    }
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
}
