# AnishOS Wear OS R8 / ProGuard rules
-keep class com.anishexperiments.anishos.MainActivity { *; }
-keep class com.anishexperiments.anishos.WearDataLayerService { *; }
-keep class com.anishexperiments.anishos.protocol.** { *; }
-keep class com.anishexperiments.anishos.kernel.** { *; }
-keep class com.anishexperiments.anishos.secops.** { *; }
-dontwarn com.google.android.gms.**
-keepattributes *Annotation*,Signature,EnclosingMethod,InnerClasses
