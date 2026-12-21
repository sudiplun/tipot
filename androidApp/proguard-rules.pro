-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

-keep class com.goterl.lazysodium.** { *; }
-keep class com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { public *; }
-keepclasseswithmembernames class * { native <methods>; }

-keep class org.maplibre.** { *; }

-keep class app.cash.sqldelight.** { *; }
-keep class com.sudiplun.tipot.database.** { *; }
-keepclassmembers class com.sudiplun.tipot.database.** { *; }

-dontwarn org.bytedeco.**
-dontwarn org.slf4j.**
-dontwarn com.sun.jna.**
-dontwarn org.maplibre.**

-keep class go.** { *; }
-keep class com.sudiplun.tipot.mobile.** { *; }
