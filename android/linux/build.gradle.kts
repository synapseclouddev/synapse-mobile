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
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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

    sourceSets {
        named("androidTest") {
            kotlin.directories.add("../tests/kotlin")
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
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
    implementation(project(":agent"))
    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}
