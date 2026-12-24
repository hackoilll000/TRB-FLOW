# TRB Flow release obfuscation & R8 keep rules

# Repackage non-public internal classes and strip original source file names
-repackageclasses 'o'
-allowaccessmodification
-renamesourcefileattribute SourceFile

# Keep llama.cpp Kotlin/JNI native bridge & streaming callbacks
-keep class org.nehuatl.llamacpp.** { *; }
-keepclassmembers class org.nehuatl.llamacpp.** { *; }

# Keep Alpha Cephei Vosk & JNA native speech recognition bindings
-keep class org.vosk.** { *; }
-keepclassmembers class org.vosk.** { *; }
-dontwarn org.vosk.**
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { *; }
-dontwarn com.sun.jna.**

# Keep core serialized models, Room entities, and security integrity guard constants
-keep class io.github.hackoilll000.trbflow.core.model.** { *; }
-keep class io.github.hackoilll000.trbflow.core.database.** { *; }
-keep class io.github.hackoilll000.trbflow.core.security.AppIntegrityGuard { *; }

# Moshi generated adapters & reflection
-keepclassmembers class * {
    @com.squareup.moshi.Json *;
}
-keepclassmembers @com.squareup.moshi.JsonClass class * { *; }

# Keep Room DAOs and database
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Dao interface * { *; }

# OkHttp & Kotlin Coroutines runtime safety
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}

# Preserve minimal metadata for stack traces & generics
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod
