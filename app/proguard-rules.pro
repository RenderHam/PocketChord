# PocketChord R8 rules (stability-plan F16).
# The app uses no reflection, JNI or runtime class loading, so nothing
# needs keeping beyond readable stack traces.

-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
