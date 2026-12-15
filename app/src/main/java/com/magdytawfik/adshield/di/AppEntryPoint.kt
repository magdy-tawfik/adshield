package com.magdytawfik.adshield.di

import com.magdytawfik.adshield.data.StatsRepository
import com.magdytawfik.adshield.filter.FilterEngine
import com.magdytawfik.adshield.lists.ListRepository
import com.magdytawfik.adshield.vpn.VpnController
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Access to the app's singletons from outside the Hilt graph.
 *
 * Instrumentation tests and the list-update worker both need the real objects (not a test
 * double), and Hilt only exposes entry points that are declared in the app's own component,
 * so this lives here rather than inside the test source set.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AppEntryPoint {
    fun statsRepository(): StatsRepository
    fun listRepository(): ListRepository
    fun filterEngine(): FilterEngine
    fun vpnController(): VpnController

    /** Test setup only: seeds the config the mode selector needs. No behaviour of its own. */
    fun settingsRepository(): com.magdytawfik.adshield.data.SettingsRepository
}
