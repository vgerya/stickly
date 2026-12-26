# Читаемые стектрейсы из релиза (mapping.txt лежит рядом со сборкой).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Имена перечислений хранятся в БД.
-keepclassmembers enum com.stickly.core.model.** { *; }
