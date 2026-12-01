# Preserve reflection & generic signature attributes for Retrofit, Gson & Coroutines
-keepattributes *Annotation*, InnerClasses, EnclosingMethod, Signature, Exceptions

# Retrofit & Backend API (rely on library consumer rules + keep app interface & DTOs)
-dontwarn retrofit2.**
-dontwarn okhttp3.**
-keep interface com.kiffly.music.data.remote.BackendApi { *; }
-keepclassmembers interface com.kiffly.music.data.remote.BackendApi {
    @retrofit2.http.* <methods>;
}

# Keep DTOs, Data Models, and Room Entities serialized via Gson / Room
-keep class com.kiffly.music.data.remote.dto.** { *; }
-keep class com.kiffly.music.data.model.** { *; }
-keep class com.kiffly.music.data.local.entities.** { *; }

# Keep Room Database subclass
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# Allow R8 to tree-shake unused YouTube/Media3/Coroutines code while keeping JS bridge methods
-keepclassmembers class com.pierfrancescosoffritti.androidyoutubeplayer.** {
    @android.webkit.JavascriptInterface <methods>;
}
-dontwarn kotlinx.coroutines.**
-dontwarn coil.**

# Jump3r pure-Java MP3 Encoder (ignore desktop javax.sound stub warnings; allow R8 to shrink unused modules)
-dontwarn javax.sound.sampled.**
-dontwarn de.sciss.jump3r.**
