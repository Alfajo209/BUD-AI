package com.bud.ai.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore

/** Single on-device preference store for BUD. */
val Context.budDataStore: DataStore<Preferences> by preferencesDataStore(name = "bud_preferences")
