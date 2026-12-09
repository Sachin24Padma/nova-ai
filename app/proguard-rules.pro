# Release shrinking is currently disabled (see app/build.gradle.kts).
# Rules kept here so enabling R8 later starts from a sensible base.
-keepattributes *Annotation*, InnerClasses, Signature
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
-keep class com.tom_roush.pdfbox.** { *; }
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keep,includedescriptorclasses class com.nova.ai.**$$serializer { *; }
-keepclassmembers class com.nova.ai.** { *** Companion; kotlinx.serialization.KSerializer serializer(...); }
