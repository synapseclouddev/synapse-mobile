plugins {
    id("com.android.application")
}

val release = Regex("""(?m)^version = "((\d+)\.(\d+)\.(\d+)[^"]*)"""")
    .find(rootDir.resolve("../../Cargo.toml").readText())!!
    .groupValues

val keystore = providers.environmentVariable("ANDROID_KEYSTORE")

android {
    namespace = "io.actionplatform.synapse"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.actionplatform.synapse"
        minSdk = 26
        targetSdk = 35
        versionName = release[1]
        versionCode = release[2].toInt() * 1_000_000 + release[3].toInt() * 1_000 + release[4].toInt()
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
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}
