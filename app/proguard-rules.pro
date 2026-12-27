-dontobfuscate
# Called from the engine's native code
-keep class is.xyz.mpv.** { *; }
# Videos on a PC: its events are found by looking at the classes
-keep class com.hierynomus.** { *; }
-keep class net.engio.** { *; }
-keepattributes *Annotation*,Signature
# Not on Android, and not used there
-dontwarn org.ietf.jgss.**
-dontwarn javax.el.**
-dontwarn javax.naming.**
-dontwarn javax.security.auth.**
-dontwarn org.slf4j.impl.**
-dontwarn sun.**
