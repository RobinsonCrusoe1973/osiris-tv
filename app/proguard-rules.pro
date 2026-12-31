

# === OSIRIS_R8_RULES_START ===
-keep public class com.arczi.osiris.MainActivity
-keep public class com.arczi.osiris.LoginActivity
-keep public class com.arczi.osiris.SettingsActivity
-keep public class com.arczi.osiris.PlayerActivity
-keep class com.arczi.osiris.UpdateManager { <init>(...); }
-keep class com.arczi.osiris.LicenseManager { <init>(...); }
-keep class androidx.core.content.FileProvider

# Media3 / ExoPlayer (bezpieczny zestaw pod refleksję i komponenty)
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

-keepattributes SourceFile,LineNumberTable
# === OSIRIS_R8_RULES_END ===
# === OSIRIS_GSON_ROOM_START ===
-keepattributes Signature,InnerClasses,EnclosingMethod
-keepclassmembers,allowobfuscation class * {
  @com.google.gson.annotations.SerializedName <fields>;
}
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**
# === OSIRIS_GSON_ROOM_END ===
