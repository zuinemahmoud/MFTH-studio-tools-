# Preserve line numbers and hide original filenames for Play Console crash deobfuscation.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes Signature,*Annotation*,EnclosingMethod,InnerClasses

# Keep enums used in serialization / Room / Compose lookups.
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Room entities, DAOs and database constructors.
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keepclassmembers class com.example.data.*Entity { *; }

# Firebase AI Logic & App Check reCAPTCHA runtime classes.
-keep class com.google.firebase.ai.** { *; }
-keep class com.google.firebase.appcheck.** { *; }
-keep class com.google.android.recaptcha.** { *; }
-dontwarn com.google.android.recaptcha.**

# LiteRT-LM on-device runtime & JNI callbacks.
-keep class com.google.ai.edge.litertlm.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
-dontwarn com.google.ai.edge.litertlm.**

# Keep project BuildConfig and audio/studio data models accessed cleanly.
-keep class com.example.BuildConfig { *; }
-keepclassmembers class com.example.sequencer.** { *; }
-keepclassmembers class com.example.audio.** { *; }
