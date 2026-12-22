# Garble: keep nothing extra; Compose and Kotlin are handled by their own consumer rules.
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**

# Keep release shrinking and obfuscation. Omit the optional R8 optimisation pass.
-dontoptimize
