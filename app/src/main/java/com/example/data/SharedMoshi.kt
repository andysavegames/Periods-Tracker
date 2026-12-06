package com.example.data

import com.example.model.AppData
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

/**
 * Single thread-safe lazily-initialized Moshi engine shared across all stores and domain parsers.
 * Eliminates repeated kotlin-reflect initialization on the main thread during ViewModel creation.
 */
object SharedMoshi {

    val instance: Moshi by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    val appDataAdapter: JsonAdapter<AppData> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        instance.adapter(AppData::class.java)
    }

    val notesDraftAdapter: JsonAdapter<NotesDraftStoreState> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        instance.adapter(NotesDraftStoreState::class.java)
    }

    val autoBackupConfigAdapter: JsonAdapter<AutoBackupConfig> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        instance.adapter(AutoBackupConfig::class.java)
    }
}
