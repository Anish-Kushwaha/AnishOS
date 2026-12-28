# AnishOS Mother Phone R8 / ProGuard rules
-keep class com.anishexperiments.anishos.PhoneMainActivity { *; }
-keep class com.anishexperiments.anishos.PhoneDataLayerService { *; }
-keep class com.anishexperiments.anishos.phone.BuildConfig { *; }
-keep class com.anishexperiments.anishos.protocol.** { *; }
-keep class com.anishexperiments.anishos.kernel.** { *; }
-keep class com.anishexperiments.anishos.secops.** { *; }
-dontwarn com.google.android.gms.**
-keepattributes *Annotation*,Signature,EnclosingMethod,InnerClasses
