plugins {
    id("com.android.application")
}

val keystore = providers.environmentVariable("ANDROID_KEYSTORE")

android {
    namespace = "dev.synapsecloud.synapse"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.synapsecloud.synapse"
        minSdk = 26
        targetSdk = 36
        versionName = rootProject.extra["release"] as String
        versionCode = rootProject.extra["number"] as Int
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    flavorDimensions += "edition"

    productFlavors {
        create("store") {
            dimension = "edition"
        }

        create("full") {
            dimension = "edition"
        }
    }

    buildFeatures {
        aidl = true
    }

    sourceSets {
        named("main") {
            kotlin.directories.add("../notices/kotlin")
        }

        named("full") {
            aidl.directories.add("../aidl")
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
