# OpenCV（JNI経由で参照されるクラスを保持）
-keep class org.opencv.** { *; }
# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class com.harugon.ocapture.** {
    *** Companion;
}
-keepclasseswithmembers class com.harugon.ocapture.** {
    kotlinx.serialization.KSerializer serializer(...);
}
# Sentry のスタックトレースを読めるようにする（マッピングの送信は行わないため難読化しない。縮小は有効）
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
