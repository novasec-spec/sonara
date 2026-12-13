# SONARA keeps no reflection-based code of its own.
# Media3, Room and Compose ship their own consumer rules.
-keep class com.novasec.sonara.playback.PlaybackService { *; }
-keep class com.novasec.sonara.playback.SonaraTileService { *; }
-keep class com.novasec.sonara.widget.** { *; }
