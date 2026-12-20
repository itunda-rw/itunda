# LiteRT-LM is reached only through reflection; preserve its public API and JNI entry points.
-keep class com.google.ai.edge.litertlm.** { *; }
-keep class com.google.ai.edge.litertlm.jni.** { *; }
-keepclasseswithmembers class * {
    native <methods>;
}
