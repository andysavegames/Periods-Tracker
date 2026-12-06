# Period Timer R8 / ProGuard Rules

# Preserve source file & line numbers for clear crash stack traces
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,*Annotation*

# Preserve Kotlin metadata required by Moshi KotlinJsonAdapterFactory reflection
-keep class kotlin.Metadata { *; }

# Keep all Moshi-serialized Period Timer data models & backup/update DTOs
-keep class com.example.model.** { *; }
-keep class com.example.data.AddNoteDraft { *; }
-keep class com.example.data.EditNoteDraft { *; }
-keep class com.example.data.PeriodSheetDraft { *; }
-keep class com.example.data.NotesDraftStoreState { *; }
-keep class com.example.data.AutoBackupConfig { *; }
-keep class com.example.data.AutoBackupRecord { *; }
-keep class com.example.data.AutoBackupFrequency { *; }
-keep class com.example.domain.BackupManifest { *; }
-keep class com.example.domain.BellsBackupPayload { *; }
-keep class com.example.domain.TimetableBackupPayload { *; }
-keep class com.example.domain.NotesBackupPayload { *; }
-keep class com.example.domain.HolidaysSettingsBackupPayload { *; }
-keep class com.example.domain.GitHubReleaseInfo { *; }
-keep class com.example.domain.VersionManifestDto { *; }
-keep class com.example.domain.GitHubReleaseAssetDto { *; }
-keep class com.example.domain.GitHubLatestReleaseDto { *; }

# Keep manifest-declared receivers, widgets, and WorkManager workers
-keep class com.example.alerts.** { *; }
-keep class com.example.widget.** { *; }
-keep class com.example.data.AutoBackupWorker { *; }
-keep class com.example.DeskModeActivity { *; }
