# Period Timer R8 / ProGuard Rules

# Preserve source file & line numbers for clear crash stack traces
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod,*Annotation*

# ---------------------------------------------------------------------------
# R8 Full Mode Compatibility Fixes for Startup Providers & Libraries
# ---------------------------------------------------------------------------

# ML Kit / Firebase Components (firebase-components-16.1.0 consumer rules omit <init>(),
# causing R8 Full Mode to strip CommonComponentRegistrar / VisionCommonRegistrar / TextRegistrar
# constructors invoked reflectively by MlKitInitProvider at every app process launch!)
-keep class * implements com.google.firebase.components.ComponentRegistrar {
    public <init>();
    *;
}
-keep class com.google.firebase.provider.FirebaseInitProvider { *; }
-keep class com.google.firebase.ai.** { *; }
-keep class com.google.firebase.appcheck.** { *; }
-keep class com.google.android.recaptcha.** { *; }
-keep class com.google.mlkit.common.internal.MlKitInitProvider { *; }
-keep class com.google.mlkit.common.internal.MlKitComponentDiscoveryService { *; }
-keep class * implements com.google.android.datatransport.runtime.backends.BackendFactory {
    public <init>();
    *;
}

# WorkManager / RoomDatabase (room-runtime consumer rules omit <init>() on RoomDatabase subclasses,
# causing R8 Full Mode to strip WorkDatabase_Impl.<init>() invoked by WorkManagerInitializer on startup!)
-keep class * extends androidx.room.RoomDatabase {
    public <init>();
}
-keep class androidx.work.impl.WorkDatabase_Impl { *; }
-keep class androidx.work.impl.WorkDatabase_AutoMigration_* {
    <init>(...);
}
-keep class * extends androidx.room.migration.AutoMigrationSpec {
    <init>(...);
}

# VersionedParcelable (used by NotificationCompat / IconCompat; consumer rule omits <init>())
-keep class * implements androidx.versionedparcelable.VersionedParcelable {
    public <init>();
}
-keep class androidx.versionedparcelable.ParcelImpl {
    <init>(...);
}

# DataStore Preferences Protobuf reflection safety
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
    <fields>;
    public static ** getDefaultInstance();
}

# ---------------------------------------------------------------------------
# Kotlin Reflection & Moshi KotlinJsonAdapterFactory Rules
# ---------------------------------------------------------------------------
-keep class kotlin.Metadata { *; }
-keep class kotlin.jvm.internal.DefaultConstructorMarker { *; }
-keep class kotlin.reflect.jvm.internal.ReflectionFactoryImpl {
    public <init>();
}
-keep class kotlin.reflect.jvm.internal.impl.serialization.deserialization.builtins.BuiltInsLoaderImpl {
    public <init>();
}

# Keep all Moshi-serialized Period Timer data models, enums & backup/update DTOs
-keep class com.example.model.** { *; }
-keep class com.example.data.AddNoteDraft { *; }
-keep class com.example.data.EditNoteDraft { *; }
-keep class com.example.data.PeriodSheetDraft { *; }
-keep class com.example.data.NotesDraftStoreState { *; }
-keep class com.example.data.AutoBackupConfig { *; }
-keep class com.example.data.AutoBackupRecord { *; }
-keep class com.example.data.AutoBackupFrequency { *; }
-keep class com.example.domain.BackupManifest { *; }
-keep class com.example.domain.BackupModule { *; }
-keep class com.example.domain.LabFreeRule { *; }
-keep class com.example.domain.BellsBackupPayload { *; }
-keep class com.example.domain.TimetableBackupPayload { *; }
-keep class com.example.domain.NotesBackupPayload { *; }
-keep class com.example.domain.HolidaysSettingsBackupPayload { *; }
-keep class com.example.domain.UpdateChannel { *; }
-keep class com.example.domain.GitHubReleaseInfo { *; }
-keep class com.example.domain.VersionManifestDto { *; }
-keep class com.example.domain.GitHubReleaseAssetDto { *; }
-keep class com.example.domain.GitHubLatestReleaseDto { *; }

# Keep manifest-declared activities, ViewModels, receivers, widgets, and WorkManager workers
-keep class com.example.MainActivity { *; }
-keep class com.example.DeskModeActivity { *; }
-keep class com.example.ui.PeriodTimerViewModel {
    public <init>(android.app.Application);
}
-keep class com.example.alerts.** { *; }
-keep class com.example.widget.** { *; }
-keep class com.example.data.AutoBackupWorker { *; }
