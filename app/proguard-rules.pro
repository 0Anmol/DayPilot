# DayPilot R8 rules.
# Room, WorkManager, Glance and Compose ship their own consumer rules.
# Keep enum names: they are stored as text in Room and in JSON backups.
-keepclassmembers enum com.daypilot.** { *; }
# Broadcast receivers / services / activities are referenced from the manifest and kept by AAPT.
-dontwarn org.jetbrains.annotations.**
