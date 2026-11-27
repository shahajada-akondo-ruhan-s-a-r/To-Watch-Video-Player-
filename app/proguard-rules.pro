# Preserve line numbers for clean crash stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# App Entry Points, Services, Receivers, Providers & Views
-keep public class com.example.ToWatchApplication { *; }
-keep public class com.example.MainActivity { *; }
-keep public class com.example.player.ToWatchMediaPlaybackService { *; }
-keep public class com.example.widget.ToWatchMiniPlayerWidgetProvider { *; }
-keep public class com.example.utils.LocaleHelper { *; }

# Room Database Entities, DAOs, and generated *_Impl classes
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class com.example.data.database.entities.** { *; }
-keep @androidx.room.Dao interface com.example.data.database.dao.** { *; }
-keep class com.example.data.database.** { *; }
-dontwarn androidx.room.paging.**

# DataStore Preferences
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
    <fields>;
}

# Kotlin & Coroutines
-keep class kotlin.Metadata { *; }
-keepclassmembers class kotlinx.coroutines.android.AndroidDispatcherFactory { *; }
-keepclassmembers class kotlinx.coroutines.android.AndroidExceptionPreHandler { *; }
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.flow.**

# Media3 / ExoPlayer & MediaSession
-keep class androidx.media3.** { *; }
-keepclassmembers class * implements androidx.media3.common.Player$Listener { *; }
-keepclassmembers class * implements androidx.media3.exoplayer.source.MediaSource$Factory { *; }
-dontwarn androidx.media3.**

# Coil 2.x Custom Fetchers & Keyers
-keep class com.example.ui.components.VideoThumbnailKey { *; }
-keep class com.example.ui.components.VideoThumbnailKeyer { *; }
-keep class com.example.ui.components.VideoNativeThumbnailFetcher { *; }
-keep class com.example.ui.components.VideoNativeThumbnailFetcher$Factory { *; }
-keep class coil.** { *; }
-dontwarn coil.**

# CameraX & ZXing
-keep class androidx.camera.** { *; }
-keepclassmembers class * implements androidx.camera.core.impl.Quirk { *; }
-keep class com.google.zxing.** { *; }
-dontwarn androidx.camera.**

# OkHttp (used for local HTTP stream sharing in ToWatchShareManager)
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn com.google.errorprone.**
