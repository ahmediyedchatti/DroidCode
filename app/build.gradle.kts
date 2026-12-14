plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.shadowlord.codeide"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.shadowlord.codeide"
        minSdk = 24
        // SDK 28 lets the app execute binaries from its private dir (Termux approach).
        // Not publishable on Google Play; fine for F-Droid / GitHub.
        targetSdk = 28
        versionCode = 1
        versionName = "0.1.0"
    }

    buildFeatures { viewBinding = true }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug") // replace with your own
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // The highlighting engine uses newer Java library calls than old Android versions have.
        isCoreLibraryDesugaringEnabled = true
    }
    kotlinOptions { jvmTarget = "17" }

    // targetSdk 28 triggers this lint error on recent AGP
    lint { disable += "ExpiredTargetSdkVersion" }

    packaging { jniLibs { useLegacyPackaging = true } }
}

dependencies {
    implementation(platform(libs.sora.bom))
    implementation(libs.sora.editor)
    implementation(libs.sora.language.textmate)
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    implementation(libs.androidx.recyclerview)
    implementation("androidx.drawerlayout:drawerlayout:1.2.0")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.material)
    implementation(libs.koin.android)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(project(":terminal-view"))
    implementation(project(":terminal-emulator"))

    implementation(project(":core:workspace"))
    implementation(project(":core:filesystem"))
    implementation(project(":core:process"))
    implementation(project(":editor"))
    implementation(project(":explorer"))
    implementation(project(":terminal"))
    implementation(libs.androidx.annotation)
    implementation("org.tukaani:xz:1.9")
    implementation(project(":search"))
    implementation(project(":git"))
    implementation(project(":lsp"))
    implementation(project(":palette"))
}
