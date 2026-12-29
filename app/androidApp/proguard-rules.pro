# Names stay readable in crash logs. The gain comes from removing and optimizing code, not from renaming it.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# External plugins are compiled separately and link to these classes at run time (see PluginClassRules).
# R8 cannot see those uses, so everything a plugin is allowed to call must stay as it is.
-keep class kotlin.** { *; }
-keep class kotlinx.serialization.** { *; }
-keep class dev.akkraizen.berill.sdk.** { *; }
