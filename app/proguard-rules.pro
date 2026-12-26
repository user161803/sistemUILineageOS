# El framework y SystemUI buscan lo nuestro por su nombre.
-keep class dev.sysuitweaks.** { *; }
-dontwarn de.robv.android.xposed.**
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable,Record
