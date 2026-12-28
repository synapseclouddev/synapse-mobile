plugins {
    id("com.android.library")
}

val reports = providers.environmentVariable("SENTRY_DSN").orElse("")

android {
    namespace = "dev.synapsecloud.synapse"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        buildConfigField("String", "REPORTS_DSN", "\"\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            buildConfigField("String", "REPORTS_DSN", "\"${reports.get()}\"")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
    }
}

dependencies {
    implementation("io.sentry:sentry-android-core:8.69.1")
    runtimeOnly("androidx.annotation:annotation:1.7.0")
    runtimeOnly("androidx.lifecycle:lifecycle-common-java8:2.3.1")
    runtimeOnly("androidx.lifecycle:lifecycle-process:2.3.1")
    testImplementation("junit:junit:4.13.2")
}
