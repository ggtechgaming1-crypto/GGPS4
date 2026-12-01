plugins {
    id("com.android.library")
}

android {
    namespace = "com.ggtech.ggps4.runtime"
    compileSdk = 35

    defaultConfig {
        minSdk = 31
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}
