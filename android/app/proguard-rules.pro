# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# ============================================================
# WAJIB - tanpa ini, minifyEnabled=true akan MERUSAK parsing JSON
# (Gson pakai reflection ke nama field asli; kalau di-rename/obfuscate
# oleh R8, field dari response server jadi tidak ke-mapping -> null
# semua atau crash saat parsing).
# ============================================================

# Semua data class model (request/response API) - JANGAN di-obfuscate
# nama field & class-nya sama sekali, harus identik dengan JSON key.
-keep class com.nutrilens.app.data.model.** { *; }

# Gson - aturan resmi yang direkomendasikan Gson sendiri
-keepattributes Signature
-keepattributes *Annotation*
-keep class com.google.gson.** { *; }
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer

# Retrofit - aturan resmi yang direkomendasikan Retrofit sendiri
-keepattributes Exceptions
-keep interface com.nutrilens.app.network.** { *; }
-dontwarn okhttp3.**
-dontwarn retrofit2.**

# TensorFlow Lite & ML Kit - keep class-class native/reflection-nya
# (biasanya sudah ada consumer-rules bawaan dari AAR-nya masing-masing,
# ini jaga-jaga tambahan)
-keep class org.tensorflow.lite.** { *; }
-keep class com.google.mlkit.** { *; }

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile