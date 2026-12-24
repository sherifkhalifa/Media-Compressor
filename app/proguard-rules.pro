# Keep FFmpegKit, FFprobeKit, statistics/log callbacks, and JNI native bindings
-keep class com.arthenica.ffmpegkit.** { *; }
-keepclassmembers class com.arthenica.ffmpegkit.** {
    native <methods>;
    *;
}
-dontwarn com.arthenica.ffmpegkit.**

# Keep smart-exception used internally by FFmpegKit
-keep class com.arthenica.smartexception.** { *; }
-dontwarn com.arthenica.smartexception.**

# Keep Media3 Transformer classes used for zero-copy hardware video conversion
-keep class androidx.media3.transformer.** { *; }
-keep class androidx.media3.effect.** { *; }
-keep class androidx.media3.common.** { *; }
-dontwarn androidx.media3.**
-dontwarn com.google.common.**

# Preserve app components
-keep class com.media.compressor.MainActivity { *; }
-keep class com.media.compressor.ShareActivity { *; }
-keep class com.media.compressor.CompressionService { *; }
-keep class com.media.compressor.Media3VideoEngine { *; }

