# Keep ML Kit GenAI public model types intact under R8 if enabled in later phases.
-keep class com.google.mlkit.genai.summarization.** { *; }
-keep class com.google.mlkit.genai.common.** { *; }
