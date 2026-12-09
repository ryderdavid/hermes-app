# kotlinx.serialization keeps generated serializers through its own rules;
# keep the companion lookups for @Serializable classes in this app.
-keepclassmembers @kotlinx.serialization.Serializable class com.ryderdavid.hermes.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepattributes *Annotation*, InnerClasses
-dontwarn org.slf4j.**
