plugins {
    id("com.android.application")
}

val keystore = providers.environmentVariable("ANDROID_KEYSTORE")

android {
    namespace = "dev.synapsecloud.synapse.linux"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.synapsecloud.synapse.linux"
        minSdk = 26
        targetSdk = 36
        versionName = rootProject.extra["release"] as String
        versionCode = rootProject.extra["number"] as Int
    }

    signingConfigs {
        create("release") {
            if (keystore.isPresent) {
                storeFile = file(keystore.get())
                storePassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD").get()
                keyAlias = "synapse"
                keyPassword = storePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (keystore.isPresent) "release" else "debug")
        }
    }

    buildFeatures {
        aidl = true
    }

    sourceSets {
        named("main") {
            aidl.directories.add("../aidl")
            kotlin.directories.add("../notices/kotlin")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        jniLibs.useLegacyPackaging = true
        jniLibs.keepDebugSymbols += "**/libproot*.so"
    }

    lint {
        abortOnError = true
    }
}
