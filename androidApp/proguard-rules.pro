-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

-keep class com.goterl.lazysodium.** { *; }
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { public *; }
-keepclasseswithmembernames class * { native <methods>; }

-keep class org.maplibre.** { *; }

-dontwarn org.bytedeco.**
-dontwarn org.slf4j.**
-dontwarn com.sun.jna.**
-dontwarn org.maplibre.**
