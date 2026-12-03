# NativeLan is annotated @Keep because its JNI class and method names are part
# of the native ABI. Kotlin serialization and Compose ship their own R8 rules.
-keepattributes SourceFile,LineNumberTable
