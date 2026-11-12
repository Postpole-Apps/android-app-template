# Room, Hilt, Compose and DataStore ship consumer ProGuard rules via their AARs.
# Keep line numbers for readable crash stack traces.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Keep Room entities (reflection-free, but keep names stable for schema/debugging).
-keep class com.postpole.template.data.Item { *; }
