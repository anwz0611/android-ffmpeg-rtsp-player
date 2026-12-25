plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.jxj.rtsp.quickstart"
    compileSdk = 35
    packaging { jniLibs.useLegacyPackaging = true }
    defaultConfig {
        applicationId = "com.jxj.rtsp.quickstart"
        minSdk = 24
        targetSdk = 35
        versionCode = 20001
        versionName = "2.0.1"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions { jvmTarget = "11" }
}

dependencies {
    implementation(files(rootProject.file("app/libs/ffmpegrtsp-lib.aar")))
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation("androidx.lifecycle:lifecycle-common:2.8.7")
}
