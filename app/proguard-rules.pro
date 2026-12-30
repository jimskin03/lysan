# Keep native methods
-keepclassmembers class * {
    native <methods>;
}

# Keep classes that are used as a parameter type of methods that are also marked as keep
# to preserve changing those methods' signature.
-keep class helium314.keyboard.latin.dictionary.Dictionary
-keep class helium314.keyboard.latin.NgramContext
-keep class helium314.keyboard.latin.makedict.ProbabilityInfo

# Keep TinyASR JNI bridge and serialization classes
-keep class helium314.keyboard.voice.engine.TinyAsrNative { *; }
-keep class helium314.keyboard.voice.engine.TinyAsrWord { *; }
-keep class helium314.keyboard.voice.engine.TinyAsrEvent { *; }

# after upgrading to gradle 8, stack traces contain "unknown source"
-keepattributes SourceFile,LineNumberTable
-dontobfuscate
