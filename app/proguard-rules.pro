# kotlinx.serialization keeps generated serializers through its own rules;
# keep the companion lookups for @Serializable classes in this app.
-keepclassmembers @kotlinx.serialization.Serializable class com.ryderdavid.hermes.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepattributes *Annotation*, InnerClasses
-dontwarn org.slf4j.**

# WorkManager (added for self-build, hc-9d4) opens its Room database by reflection on
# WorkDatabase_Impl's no-argument constructor. R8 removed it in compose.19, so the release
# build crashed at startup in androidx.startup.InitializationProvider. Keep it.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
