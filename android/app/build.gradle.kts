plugins {
    id("com.android.application")
}

val release = Regex("""(?m)^version = "((\d+)\.(\d+)\.(\d+)(?:-rc\.(\d+))?)"""")
    .find(rootDir.resolve("../Cargo.toml").readText())!!
    .groupValues

val candidate = release[5].toIntOrNull() ?: 99

val keystore = providers.environmentVariable("ANDROID_KEYSTORE")

android {
    namespace = "dev.synapsecloud.synapse"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.synapsecloud.synapse"
        minSdk = 26
        targetSdk = 36
        versionName = release[1]
        versionCode = (release[2].toInt() * 1_000_000 + release[3].toInt() * 1_000 + release[4].toInt()) * 100 + candidate
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    flavorDimensions += "edition"

    productFlavors {
        create("store") {
            dimension = "edition"
        }

        create("full") {
            dimension = "edition"
            applicationIdSuffix = ".full"
            targetSdk = providers.gradleProperty("fullTarget").getOrElse("36").toInt()
        }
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

dependencies {
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}
