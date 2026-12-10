package com.ryderdavid.hermes.data.assist

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.assistStore: DataStore<Preferences> by preferencesDataStore("hermes_assist")

/** The assist choices that belong to this phone rather than to the gateway. */
data class AssistChoices(
    /** Every prompt is judged first; easy ones go to the quick model. */
    val autoRoute: Boolean = false,
    val autoBranch: AutoBranchMode = AutoBranchMode.Suggest,
    /** Show which model answered under every routed reply. */
    val showRouteChip: Boolean = true,
)

class AssistPrefs(private val context: Context) {
    private object Keys {
        val autoRoute = booleanPreferencesKey("auto_route")
        val autoBranch = stringPreferencesKey("auto_branch")
        val showRouteChip = booleanPreferencesKey("show_route_chip")
    }

    val choices: Flow<AssistChoices> = context.assistStore.data.map { p ->
        AssistChoices(
            autoRoute = p[Keys.autoRoute] ?: false,
            autoBranch = AutoBranchMode.parse(p[Keys.autoBranch]),
            showRouteChip = p[Keys.showRouteChip] ?: true,
        )
    }.distinctUntilChanged()

    suspend fun setAutoRoute(value: Boolean) { context.assistStore.edit { it[Keys.autoRoute] = value } }
    suspend fun setAutoBranch(value: AutoBranchMode) { context.assistStore.edit { it[Keys.autoBranch] = value.storage } }
    suspend fun setShowRouteChip(value: Boolean) { context.assistStore.edit { it[Keys.showRouteChip] = value } }
}
