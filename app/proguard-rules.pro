# Artium R8 rules for the release build (docs/RELEASE.md).
# Libraries ship their own consumer rules (Hilt, Room, DataStore, Compose, kotlinx.serialization);
# these cover what they cannot know about this app.

# Keep line numbers so local crash logs (CrashLog) stay readable; hide the original file names.
-keepattributes SourceFile,LineNumberTable,*Annotation*,InnerClasses,Signature,EnclosingMethod
-renamesourcefileattribute SourceFile

# kotlinx.serialization: documents, settings, backups and content JSON are decoded through the
# generated serializers, looked up from @Serializable classes and their companions.
-keepclassmembers @kotlinx.serialization.Serializable class com.pashkite.artium.** {
    static ** Companion;
    static **$* *;
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.pashkite.artium.**$$serializer { *; }
-keepclassmembers class com.pashkite.artium.** {
    *** Companion;
}
-keepclasseswithmembers class com.pashkite.artium.** {
    kotlinx.serialization.KSerializer serializer(...);
}
# Enum names are stored in settings and documents (valueOf/name).
-keepclassmembers enum com.pashkite.artium.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# OkHttp (only the unused Wikimedia client references it; the app has no network permission).
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
