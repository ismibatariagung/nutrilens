plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
//    id("org.jetbrains.kotlin.android")
}

// URL backend dibaca dari local.properties (tidak ikut di-commit), mis.:
//   nutrilens.baseUrl=http://10.0.2.2/nutrilens/
// Kalau tidak diisi, pakai URL server produksi saat kompetisi (sudah tidak aktif).
val nutrilensBaseUrl: String = run {
    val props = java.util.Properties()
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { props.load(it) }
    props.getProperty("nutrilens.baseUrl", "https://nutrilens.pulunglabs.my.id/")
}

android {
    namespace = "com.nutrilens.app"
    compileSdk = 36

    defaultConfig {
        // applicationId != namespace SENGAJA berbeda: applicationId ini yang
        // dipakai Play Store sebagai ID unik aplikasi (wajib id.pnup.nutrilens
        // sesuai ketentuan akun developer), sementara "namespace" di atas
        // (com.nutrilens.app) tetap dipakai untuk nama package R class & kode
        // Kotlin - TIDAK PERLU pindahkan/rename struktur folder source code.
        // Ini juga otomatis memperbaiki konflik authority ContentProvider
        // (androidx-startup, mlkitinitprovider) karena keduanya dibentuk dari
        // applicationId, bukan dari namespace.
        applicationId = "id.pnup.nutrilens"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "BASE_URL", "\"$nutrilensBaseUrl\"")

        // Cuma build native library untuk ABI yang BENERAN dipakai HP asli.
        // x86/x86_64 (yang justru paling berat, lihat libmlkit_google_ocr_pipeline.so
        // ~11.5MB per arsitektur) cuma dipakai emulator Android Studio, HAMPIR
        // TIDAK ADA HP FISIK yang pakai itu - aman dibuang untuk build harian/testing di HP.
        // armeabi-v7a tetap disertakan untuk jaga-jaga HP lama 32-bit, arm64-v8a
        // untuk HP modern (mayoritas HP 2017 ke atas).
        ndk {
            abiFilters += listOf("armeabi-v7a", "arm64-v8a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Auto-generate & sertakan debug symbol table native (.so) ke
            // App Bundle, supaya Play Console bisa analisa crash/ANR native
            // TANPA perlu upload file simbol terpisah secara manual
            // (menjawab peringatan "belum mengupload simbol debug").
            ndk {
                debugSymbolLevel = "SYMBOL_TABLE"
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    buildFeatures {
        // WAJIB - supaya BuildConfig.DEBUG bisa dipakai (lihat ApiClient.kt,
        // buat matikan logging body request/response di build release).
        buildConfig = true
    }
    packaging {
        jniLibs {
            // libLiteRtOpenClAccelerator.so (bug litert 2.1.0/2.1.1, belum
            // di-16KB-align - lihat github.com/google-ai-edge/LiteRT/issues/6299)
            // AMAN dibuang: project TIDAK PERNAH pakai GPU/OpenCL delegate,
            // cuma Interpreter CPU biasa (lihat NonPackagedSegModel.kt,
            // TableDetectModel.kt).
            excludes += "**/libLiteRtOpenClAccelerator.so"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

// Kotlin 2.3+ MENGHAPUS DSL lama "kotlinOptions { jvmTarget = ... }" di dalam
// blok android{} - sekarang wajib pakai blok kotlin{} terpisah dengan
// compilerOptions (lihat https://kotl.in/u1r8ln). Efeknya sama: bytecode
// Kotlin dikompilasi target Java 11, konsisten dengan compileOptions di atas.
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

dependencies {

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("com.google.android.material:material:1.14.0")
    implementation("androidx.activity:activity:1.13.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.1")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    // CameraX 1.3.x/1.2.x tidak 16KB-aligned (libimage_processing_util_jni.so),
    // baru diperbaiki sejak versi 1.4.0 - dinaikkan ke versi stabil terbaru.
    implementation("androidx.camera:camera-camera2:1.6.1")
    implementation("androidx.camera:camera-lifecycle:1.6.1")
    implementation("androidx.camera:camera-view:1.6.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    // Untuk inferensi model on-device (deteksi+segmentasi makanan non-kemasan,
    // & deteksi tabel gizi makanan kemasan - TableDetectModel.kt)
    // CATATAN 16KB PAGE SIZE (Sep 2026): org.tensorflow:tensorflow-lite tidak
    // pernah dapat versi baru yang fix native lib alignment 16KB-nya (dicek
    // sampai versi 2.17.0 pun masih 4KB). Google sudah rename TFLite -> LiteRT
    // dan LiteRT adalah drop-in replacement untuk Interpreter API (import
    // "org.tensorflow.lite.*" di kode Kotlin TIDAK PERLU diubah, cuma nama
    // dependency Gradle-nya). Lihat: https://ai.google.dev/edge/litert/migration
    // CATATAN 2: litert-support (helper class TensorImage/NormalizeOp dll)
    // SENGAJA TIDAK disertakan - kode kita cuma pakai class Interpreter dasar
    // yang sudah termasuk di litert inti. litert-support malah bikin konflik
    // "Duplicate class" karena dia menarik litert-api yang isinya class sama
    // dengan yang sudah ada di litert.
    implementation("com.google.ai.edge.litert:litert:2.1.0")
    // ML Kit Text Recognition (OCR on-device untuk baca tabel Informasi
    // Nilai Gizi, gantikan PaddleOCR - lihat catatan lengkap di
    // OcrEngine.kt).
    // GANTI dari varian "bundled" (com.google.mlkit:text-recognition) ke
    // "unbundled" (com.google.android.gms:play-services-mlkit-text-recognition)
    // (Sep 2026): varian bundled tidak pernah dapat update sejak 2024 dan
    // libmlkit_google_ocr_pipeline.so di dalamnya TIDAK PERNAH 16KB-aligned.
    // Varian unbundled ini model-nya didownload via Google Play Services
    // (bukan ikut ter-bundle di APK kita), jadi native lib-nya di luar
    // tanggung jawab compliance app kita. Kode Kotlin di OcrEngine.kt TIDAK
    // PERLU diubah - class TextRecognition/TextRecognizerOptions yang
    // dipakai persis sama untuk kedua varian. Trade-off: OCR baru siap
    // dipakai setelah model selesai didownload background sekali di awal
    // (lihat meta-data "com.google.mlkit.vision.DEPENDENCIES" di
    // AndroidManifest.xml untuk trigger download-nya lebih awal saat install).
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")
    // TAMBAHAN - fitur Notifikasi Pengingat Jadwal Makan (notifications/
    // package): MealReminderWorker dijalankan lewat WorkManager, dipicu
    // AlarmManager tepat di jam jadwal makan (lihat MealReminderScheduler.kt
    // & MealAlarmReceiver.kt untuk kenapa AlarmManager, bukan WorkManager
    // periodic, yang menentukan JAM-nya).
    implementation("androidx.work:work-runtime-ktx:2.10.0")
}