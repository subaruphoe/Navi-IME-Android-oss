package org.noadiah.navi.open.data

import android.app.backup.BackupAgentHelper
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.app.backup.BackupManager
import android.app.backup.FileBackupHelper
import android.app.backup.SharedPreferencesBackupHelper
import android.content.Context
import android.os.ParcelFileDescriptor
import org.noadiah.navi.open.core.NaviSettingsKey
import org.noadiah.navi.open.core.NaviSettingsStore
import org.noadiah.navi.open.core.UserMemoryStore

/**
 * Android 原生 Google 雲端備份代理。
 * 透過 Google Backup Transport 將用戶偏好設定（`SharedPreferences`）與打字記憶（`NaviMemory/typing_memory.json` 及雲端快照）同步至 Google 帳戶雲端。
 */
class NaviBackupAgent : BackupAgentHelper() {

    override fun onCreate() {
        super.onCreate()
        NaviSettingsStore.appSupportDirectory = filesDir
        addHelper(
            PREFS_BACKUP_KEY,
            SharedPreferencesBackupHelper(this, SharedPreferencesKeyValueStore.PREFS_NAME)
        )
        addHelper(
            FILES_BACKUP_KEY,
            FileBackupHelper(
                this,
                "NaviMemory/${UserMemoryStore.DEFAULT_STORAGE_FILENAME}",
                "CloudBackup/${UserMemoryStore.DEFAULT_BACKUP_FILENAME}"
            )
        )
    }

    override fun onBackup(
        oldState: ParcelFileDescriptor?,
        data: BackupDataOutput?,
        newState: ParcelFileDescriptor?
    ) {
        NaviRepository.ensureInitialized(this)
        try {
            val memory = UserMemoryStore(NaviSettingsStore.defaults)
            memory.flush()
            if (NaviSettingsStore.defaults.getBoolean(NaviSettingsKey.CLOUD_AUTO_BACKUP, true)) {
                val stats = memory.stats()
                if (stats.wordCount > 0 || stats.bigramCount > 0) {
                    memory.backupToCloud()
                }
            }
        } catch (_: Throwable) {
        }
        super.onBackup(oldState, data, newState)
    }

    override fun onRestore(
        data: BackupDataInput?,
        appVersionCode: Int,
        newState: ParcelFileDescriptor?
    ) {
        NaviRepository.ensureInitialized(this)
        super.onRestore(data, appVersionCode, newState)
        NaviRepository.scheduleBackgroundMaintenance(this)
    }

    companion object {
        private const val PREFS_BACKUP_KEY = "navi_prefs_backup"
        private const val FILES_BACKUP_KEY = "navi_memory_files_backup"

        fun notifyGoogleCloudBackupChanged(context: Context) {
            try {
                BackupManager.dataChanged(context.packageName)
            } catch (_: Throwable) {
            }
        }
    }
}
