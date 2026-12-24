# Credential Manager loads its Google provider by reflection.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }

# The offline map renderer loads themes and symbols by name.
-keep class org.mapsforge.** { *; }
-keep class com.caverock.androidsvg.** { *; }
-dontwarn org.mapsforge.**
