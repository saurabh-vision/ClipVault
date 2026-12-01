# ClipVault ProGuard & R8 Optimization Rules

# Preserve Kotlin reflection/metadata
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Dagger / Hilt
-dontwarn javax.annotation.**
-keep class dagger.hilt.** { *; }
-keep class * extends dagger.hilt.internal.GeneratedComponent { *; }
-keepclassmembers class * {
    @javax.inject.Inject *;
    @javax.inject.Named *;
}
-keep @dagger.hilt.android.lifecycle.HiltViewModel class * extends androidx.lifecycle.ViewModel { *; }

# Room Database
-keepclassmembers class * extends androidx.room.RoomDatabase {
    public <init>();
}
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# Kotlin Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.**

# Jetpack Compose
-keepclassmembers class * {
    @androidx.compose.runtime.Composable *;
}

# kotlinx.serialization
-keepclassmembers class * {
    *** Companion;
}
-keepclasseswithmembers class * {
    *** serializer(...);
}
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}

# SQLCipher Database Encryption (Community Edition)
-keep class net.zetetic.database.sqlcipher.** { *; }
-keep interface net.zetetic.database.sqlcipher.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# Tesseract4Android (Offline OCR)
-keep class cz.adaptech.tesseract4android.** { *; }

# ZXing (Offline QR)
-keep class com.google.zxing.** { *; }

# WorkManager & Hilt Workers
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * extends androidx.hilt.work.WorkerFactory { *; }

# Glance App Widgets
-keep class androidx.glance.** { *; }
