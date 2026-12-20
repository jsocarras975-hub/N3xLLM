# Keep JNI bridge and kotlinx.serialization classes
-keep class com.n3xllm.app.inference.local.LlamaBridge { *; }
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt
