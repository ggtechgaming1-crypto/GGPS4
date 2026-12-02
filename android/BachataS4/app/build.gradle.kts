plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.ggtech.ggps4"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ggtech.ggps4"
        minSdk = 31
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0-GGPS4"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    sourceSets {
        getByName("main") {
            java.srcDirs("src/main/java", "../../../externals/bachata-xserver/java")
        }
    }

    buildFeatures {
        compose = true
    }

    androidResources {
        noCompress += listOf("zbin", "sha256", "so")
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

dependencies {
    implementation(project(":core:runtime"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.collection:collection:1.4.5")
    compileOnly(fileTree(mapOf("dir" to "compile-libs", "include" to listOf("*.jar"))))
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation(platform("androidx.compose:compose-bom:2024.11.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
}
