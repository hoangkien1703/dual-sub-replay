# ML Kit discovers its manifest-named registrars through reflection. R8 full
# mode otherwise removes their no-argument constructors (verified in release QA;
# text recognition's TextRegistrar and VisionCommonRegistrar lost theirs on
# 2026-12-08 and the app crashed on "Text on the video"). Keep every one, so a
# new ML Kit library can't break the same way.
-keep,allowoptimization class * implements com.google.firebase.components.ComponentRegistrar { public <init>(); }

# Kuromoji is small (about 100 KB of code). Keep it whole: its dictionary is downloaded later, so a
# shrinking mistake would only show up on a phone, after the download.
-keep class com.atilika.kuromoji.** { *; }

# Google's Credential Manager loads its Play services provider by name. The rule is the one its setup guide
# asks for (https://developer.android.com/identity/sign-in/credential-manager#proguard) and only matches in a
# build that includes the library, which no build made from this repository does.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }

# Keep Mozilla Bergamot JNI symbol names so R8 never renames native methods bound in libdualsub_bergamot.so.
-keep class com.kienhoang.dualsubreplay.translation.BergamotNative {
    native <methods>;
}
