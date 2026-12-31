# Estas bibliotecas acham as próprias classes pelo nome, e o R8 não enxerga isso.
-keep class com.android.apksig.** { *; }
-keep class com.google.android.wearable.watchface.validator.** { *; }
-keep class org.apache.xerces.** { *; }
-keep class org.apache.xml.** { *; }
-keep class com.flyfishxu.kadb.** { *; }
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit** { *; }
-keep class com.google.firebase.components.** { *; }
-dontwarn **
# o validador traz cópias de classes que o Android já tem; embutidas noutro lugar, o aparelho recusa o acesso
-keep class javax.xml.** { *; }
-keep class org.w3c.** { *; }
-keep class org.xml.** { *; }
-keep class com.google.a.** { *; }
# código aberto: nada a esconder. Sem otimizar, os erros do registro saem com arquivo e linha certos
-dontobfuscate
-dontoptimize
-keepattributes SourceFile,LineNumberTable
