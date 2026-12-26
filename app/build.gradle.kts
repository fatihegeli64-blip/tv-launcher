plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "tv.dalga.launcher"
    compileSdk = 35

    defaultConfig {
        // Uygulamanın eski adından kalma; değişirse kurulu cihazlara güncelleme olarak değil ikinci bir uygulama olarak kurulur.
        applicationId = "tv.dalga.launcher"
        minSdk = 26
        targetSdk = 34
        versionCode = 7
        versionName = "1.5.1"
    }

    buildFeatures { buildConfig = true }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Kişisel kurulum için debug anahtarı yeterli; mağazaya çıkacaksa kendi anahtarınızla değiştirin.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    packaging { resources.excludes += setOf("META-INF/**", "kotlin/**", "DebugProbesKt.bin") }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

// Uygulamanın kendisinde bilinçli olarak hiçbir kütüphane yok: 1 GB RAM'de her sınıf ve her dex sayfası sayılıyor.
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
}
