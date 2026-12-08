# Day0: minify desactivado por defecto. Si activas R8, conserva los puentes JNI y callbacks:
-keep class com.day0.survival.ai.** { *; }
-keepclasseswithmembernames class * { native <methods>; }
