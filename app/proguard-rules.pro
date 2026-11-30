# kotlinx.serialization: keep generated serializers for backup/settings JSON.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.fittrack.**$$serializer { *; }
-keepclassmembers class com.fittrack.** { *** Companion; }
-keepclasseswithmembers class com.fittrack.** { kotlinx.serialization.KSerializer serializer(...); }

# Enums are persisted by name (Room + JSON backups); keep their names stable.
-keepclassmembers enum com.fittrack.** { *; }
