package com.saba.portal

import android.app.Application
import android.content.Context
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
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_LAST_CRASH, throwable.stackTraceToString().take(4000))
                    .commit()
            }
            previousHandler?.uncaughtException(thread, throwable)
        }

        database = PortalDatabase.getDatabase(this)
        secureStore = SecureStore(this)
        repository = PortalRepository(database.portalDao(), secureStore, SabaPortalClient())
        runCatching { PortalSyncWorker.schedulePeriodic(this) }
    }

    companion object {
        const val CRASH_PREFS = "heranportal_crash"
        const val KEY_LAST_CRASH = "last_crash"
    }
}
