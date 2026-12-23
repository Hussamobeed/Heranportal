package com.saba.portal

import android.app.Application
import com.saba.portal.data.local.PortalDatabase
import com.saba.portal.data.repository.PortalRepository
import com.saba.portal.network.SabaPortalClient
import com.saba.portal.security.SecureStore
import com.saba.portal.sync.PortalSyncWorker

class SabaPortalApp : Application() {
    lateinit var database: PortalDatabase
        private set
    lateinit var secureStore: SecureStore
        private set
    lateinit var repository: PortalRepository
        private set

    override fun onCreate() {
        super.onCreate()
        database = PortalDatabase.getDatabase(this)
        secureStore = SecureStore(this)
        repository = PortalRepository(database.portalDao(), secureStore, SabaPortalClient())
        PortalSyncWorker.schedulePeriodic(this)
    }
}
