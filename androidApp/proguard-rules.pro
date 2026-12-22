-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

-keepclasseswithmembernames class * { native <methods>; }

-dontwarn org.slf4j.**

-keep class go.** { *; }
-keep class com.sudiplun.tipot.mobile.** { *; }
