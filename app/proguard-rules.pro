# ML Kit discovers its manifest-named registrars through reflection. R8 full
# mode otherwise removes their no-argument constructors (verified in release QA;
# text recognition's TextRegistrar and VisionCommonRegistrar lost theirs on
# 2026-12-08 and the app crashed on "Text on the video"). Keep every one, so a
# new ML Kit library can't break the same way.
-keep,allowoptimization class * implements com.google.firebase.components.ComponentRegistrar { public <init>(); }

# Kuromoji is small (about 100 KB of code). Keep it whole: its dictionary is downloaded later, so a
# shrinking mistake would only show up on a phone, after the download.
-keep class com.atilika.kuromoji.** { *; }
