# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class dev.cadence.clicker.model.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class dev.cadence.clicker.service.ClickerAccessibilityService
