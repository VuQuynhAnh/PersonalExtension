// App chủ Personal Extension (PEX): màn Tiện ích, Cài đặt, cập nhật app; gộp mọi tiện ích vào một APK
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Khoá ký cố định: CI giải từ Secret ANDROID_KEYSTORE_BASE64 ra thư mục tạm, mật khẩu ở Secret ANDROID_KEYSTORE_PASSWORD.
// Repo công khai nên khoá không nằm trong repo.
// SHA-1 của khoá phải cố định vì OAuth client Android của Google (tiện ích Gmail) đăng ký theo nó.
// Không có khoá thì ký bằng khoá debug: chỉ để chạy thử, đăng nhập Google sẽ không qua.
val releaseKeystore = System.getenv("ANDROID_KEYSTORE_FILE")?.let { file(it) }?.takeIf { it.exists() }

android {
    namespace = "com.personalextension.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.personalextension.app"
        minSdk = 26
        // Khớp Android 15 của máy đích để chịu đúng luật dịch vụ nền của Android 15
        targetSdk = 35
        // CI truyền số lần build: mỗi bản mới có versionCode lớn hơn, khớp số ở đuôi tag pex-v<n> (APP-UC01/BR-2)
        versionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()
        versionName = "0.2.${System.getenv("VERSION_CODE") ?: "0"}"
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = releaseKeystore
                storeType = "pkcs12"
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (releaseKeystore != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(project(":core:api"))
    implementation(project(":core:ui"))
    implementation(project(":plugins:gmail"))
    implementation(project(":plugins:lunarcalendar"))
    implementation(project(":plugins:circlesearch"))
    implementation(project(":plugins:navrelay"))
    implementation(project(":plugins:swapplan"))

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    testImplementation("junit:junit:4.13.2")
}
