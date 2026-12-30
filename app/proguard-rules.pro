# Keep Jellyfin Media3 FFmpeg decoder classes loaded via reflection by DefaultRenderersFactory
-keep class androidx.media3.decoder.ffmpeg.** { *; }

# Keep kotlinx.serialization @Serializable classes and generated serializers (official rules)
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.liuguang.player.**$$serializer { *; }
-keepclassmembers class com.liuguang.player.** {
    *** Companion;
}
-keepclasseswithmembers class com.liuguang.player.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.liuguang.player.data.** { *; }
