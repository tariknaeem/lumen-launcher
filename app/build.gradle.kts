plugins { id("com.android.application") }

android {
    namespace = "com.tarik.lumen"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.tarik.lumen"
        minSdk = 33
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Personal sideload build: the debug key keeps updates installable over each other.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}

dependencies { testImplementation("junit:junit:4.13.2") }
