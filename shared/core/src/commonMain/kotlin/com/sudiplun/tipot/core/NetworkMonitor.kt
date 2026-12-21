package com.sudiplun.tipot.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface NetworkMonitor {
    val isOnline: Flow<Boolean>
}

object AlwaysOnlineNetworkMonitor : NetworkMonitor {
    override val isOnline: Flow<Boolean> = flowOf(true)
}
