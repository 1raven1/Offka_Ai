# Offka_Ai ProGuard/R8 rules (release build).
# Stage 1: minify is disabled; these rules keep the future JNI entry points safe.

-keep class com.dewiar.offkaai.engine.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# OkHttp / coroutines keep their reflective metadata
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.jetbrains.annotations.**
