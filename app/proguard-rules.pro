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

# Preserve app components
-keep class com.media.compressor.MainActivity { *; }
-keep class com.media.compressor.ShareActivity { *; }
-keep class com.media.compressor.CompressionService { *; }

