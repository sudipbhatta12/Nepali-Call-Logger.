# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in the Android SDK.

# Keep Retrofit models
-keepattributes Signature
-keepattributes *Annotation*

# Keep Gemini SDK classes
-keep class com.google.ai.client.generativeai.** { *; }

# Keep Room entities
-keep class com.calllogger.nepali.data.** { *; }
