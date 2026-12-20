# Error reports send class, method and line only (no mapping upload), so keep our own names readable.
-keepattributes SourceFile,LineNumberTable
-keepnames class org.homeruntime.tv.** { *; }
-keepnames class org.casa.** { *; }
