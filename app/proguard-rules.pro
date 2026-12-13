# TrailLog keeps

# kotlinx.serialization generated serializers
-keep,includedescriptorclasses class com.traillog.**$$serializer { *; }
-keepclassmembers class com.traillog.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Networking DTOs
-keep class com.traillog.core.data.network.** { *; }

# SQLDelight generated database
-keep class com.traillog.core.data.db.** { *; }
