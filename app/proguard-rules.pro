# SONARA keeps no reflection-based code of its own.
# Media3, Room and Compose ship their own consumer rules.
-keep class com.novasec.sonara.playback.PlaybackService { *; }
-keep class com.novasec.sonara.playback.SonaraTileService { *; }
-keep class com.novasec.sonara.widget.** { *; }

# jaudiotagger looks up ID3 frame classes by name, and refers to desktop-only
# image classes it never uses on Android.
-keep class org.jaudiotagger.** { *; }
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.swing.**
-dontwarn java.beans.**
-dontwarn org.jaudiotagger.**

# Auto lyrics: the native speech-to-text bridge is looked up by name from C++.
-keep class com.novasec.sonara.auto.WhisperNative { *; }
