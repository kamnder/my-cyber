plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.kamnder.mycyber"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.kamnder.mycyber"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++17"
                arguments += listOf("-DANDROID_STL=c++_shared")
            }
        }
        buildConfigField("String", "MY_CYBER_URL", "\"" + (providers.gradleProperty("MY_CYBER_URL").orNull ?: "") + "\"")
        buildConfigField("String", "FIREBASE_ANDROID_APP_ID", "\"" + (providers.gradleProperty("FIREBASE_ANDROID_APP_ID").orNull ?: "") + "\"")
        buildConfigField("String", "MY_CYBER_SHOP_ID", "\"" + (providers.gradleProperty("MY_CYBER_SHOP_ID").orNull ?: "") + "\"")
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    ndkVersion = "26.1.10909125"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
}

dependencies {
    implementation(platform("com.google.firebase:firebase-bom:33.16.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
