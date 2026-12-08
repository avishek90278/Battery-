# Keep Shizuku AIDL & UserService entry points
-keep class com.thermopulse.monitor.shizuku.** { *; }
-keep class com.example.shizuku.** { *; }
-keep class rikka.shizuku.** { *; }

# Keep Moshi generated adapters and Retrofit interfaces
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-keep class com.example.ai.** { *; }
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn okhttp3.**
-dontwarn retrofit2.**
