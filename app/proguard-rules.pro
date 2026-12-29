# Synergy ProGuard / R8 release rules
# AndroidX, Compose, and Kotlin metadata rules are supplied by AAR consumer-proguard files.

-dontwarn kotlin.jvm.internal.**

# Keep Glance ActionCallback implementations (instantiated via reflection on widget broadcasts)
-keep class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}

# Keep Android service and widget entry points
-keep class io.github.aotlover9baseeth.synergy.SynergyApplication
-keep class io.github.aotlover9baseeth.synergy.MainActivity
-keep class io.github.aotlover9baseeth.synergy.service.SynergyConnectionService
-keep class io.github.aotlover9baseeth.synergy.tile.SynergyQuickSettingsTileService
-keep class io.github.aotlover9baseeth.synergy.widget.SynergyWidgetReceiver
-keep class io.github.aotlover9baseeth.synergy.bluetooth.SynergyCompanionService

# Keep kotlinx.serialization serializers used for custom EQ presets JSON & DataStore
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class io.github.aotlover9baseeth.synergy.audio.EqPreset {
    <fields>;
    <methods>;
}
