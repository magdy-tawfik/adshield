package com.magdytawfik.adshield

import android.app.Application
import com.magdytawfik.adshield.lists.ListRepository
import com.magdytawfik.adshield.vpn.Notifications
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class AdShieldApp : Application() {

    @Inject
    lateinit var listRepository: ListRepository

    override fun onCreate() {
        super.onCreate()
        Notifications.ensureChannel(this)
        ListRepository.scheduleUpdates(this, 24)
    }
}
