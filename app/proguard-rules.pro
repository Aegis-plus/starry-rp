# Starry release rules. Libraries ship their own consumer rules (Hilt, Room, Tink, kotlinx.serialization).
# Keep kotlinx.serialization navigation routes.
-keepclassmembers @kotlinx.serialization.Serializable class com.aegisplus.starry.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
