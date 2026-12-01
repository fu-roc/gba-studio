# JNI entry points are looked up by name from Kotlin.
-keep class com.gbastudio.android.session.NativeBridge { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
