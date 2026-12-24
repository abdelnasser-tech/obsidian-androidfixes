# LSPosed entry point must keep its exact name (assets/xposed_init).
-keep class com.obsidian.androidfixes.HookEntry { *; }
-keep class com.obsidian.androidfixes.** { *; }
-dontwarn de.robv.android.xposed.**
