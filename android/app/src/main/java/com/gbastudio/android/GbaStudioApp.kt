package com.gbastudio.android

import android.app.Application
import android.content.Context
import android.os.Build
import com.gbastudio.android.data.AppDatabase
import com.gbastudio.android.data.AppUpdateChecker
import com.gbastudio.android.data.GameDao
import com.gbastudio.android.data.GameRepository
import com.gbastudio.android.data.RomImporter
import com.gbastudio.android.data.SaveSyncClient
import com.gbastudio.android.data.SettingsRepository
import com.gbastudio.android.data.StoragePaths
import com.gbastudio.android.session.SessionController

/**
 * Manual dependency container. One emulation session exists per process, so the
 * controller lives here rather than in a ViewModel that rotation would recreate.
 */
class GbaStudioApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.storage.clearIncoming()
    }
}

class AppContainer(context: Context) {
    val contentResolver = context.contentResolver
    val storage = StoragePaths(context)
    val database: AppDatabase = AppDatabase.get(context)
    val gameDao: GameDao = database.gameDao()
    val importer = RomImporter(context, storage, gameDao)
    val gameRepository = GameRepository(gameDao, storage)
    val settingsRepository = SettingsRepository(context)
    val session = SessionController(storage)
    val saveSync = SaveSyncClient(context)
    val updateChecker = AppUpdateChecker(
        currentVersion = BuildConfig.VERSION_NAME,
        supportedAbis = Build.SUPPORTED_ABIS.toList(),
    )
}
