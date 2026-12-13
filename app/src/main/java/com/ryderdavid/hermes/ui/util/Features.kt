package com.ryderdavid.hermes.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryderdavid.hermes.core.network.GatewayFeature

/**
 * Whether the current server has [feature]'s backend. False while unknown, so an entry point
 * for a feature the server cannot serve is never shown (spec app-on-stock-hermes).
 */
@Composable
fun hasFeature(feature: GatewayFeature): Boolean {
    val known by LocalWorkspace.current.features.collectAsStateWithLifecycle()
    return known[feature] == true
}
