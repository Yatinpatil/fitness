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

# Anthropic SDK: ships its own R8 rules (META-INF/proguard). Its OpenTelemetry dependency references the
# compile-time-only @AutoValue annotation, which is never loaded at runtime.
-dontwarn com.google.auto.value.AutoValue

# Without these, error responses lose their message under R8 (the API's "error.message" reads as empty, so the
# app could only say "400: Unknown"): the SDK reads error fields through anonymous TypeReference subclasses
# that R8 otherwise merges or strips. (Keeping all of com.anthropic.core is too broad: it drags in the
# class-to-schema generator, which needs reflection APIs Android lacks.)
-keep class * extends com.fasterxml.jackson.core.type.TypeReference { *; }
-keep class com.anthropic.errors.** { *; }
