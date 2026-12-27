import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.photocamultra"
    compileSdk = 35

    defaultConfig {
        // The app's identity on phones, from its first name (RAW Lab). Never change it: Android would see a different app, and
        // everybody would lose settings and updates. Your own version of the app needs its own id here and in build.sh.
        applicationId = "com.rawlab.camera"
        minSdk = 29
        targetSdk = 34
        versionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("VERSION_NAME") ?: "0.1-dev"
    }

    // The signing key is never in the project. SIGNING = path to a file with KEYSTORE=, KEY_ALIAS= and KEY_PASS= lines; without it
    // the release is signed with Android's debug key.
    System.getenv("SIGNING")?.let { path ->
        val v = file(path).readLines().filter { '=' in it && !it.startsWith("#") }.associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
        signingConfigs { create("release") { storeFile = file(v.getValue("KEYSTORE")); storePassword = v["KEY_PASS"]; keyAlias = v["KEY_ALIAS"]; keyPassword = v["KEY_PASS"] } }
    }

    buildTypes {
        release {
            // R8 makes the pixel loops faster and the app smaller; tools/r8.pro says what must stay.
            isMinifyEnabled = true
            proguardFiles(rootProject.file("tools/r8.pro"))
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}
