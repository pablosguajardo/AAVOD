plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "ar.com.psg.video"
    compileSdk = 37
    defaultConfig {
        applicationId = "ar.com.psg.video"
        minSdk = 29
        targetSdk = 37
        versionCode = 5
        versionName = "0.1.4"
        base.archivesName = "AAVOD-" + versionName
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    androidResources { generateLocaleConfig = true }
}

base.archivesName = "AA-Video-on-Demand-" + android.defaultConfig.versionName

tasks.withType<Test>().configureEach {
    testLogging { events("passed", "failed", "skipped") }
}

dependencies {
    implementation("androidx.car.app:app:1.7.0")
    implementation("androidx.media:media:1.7.0")
    implementation("androidx.webkit:webkit:1.12.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
