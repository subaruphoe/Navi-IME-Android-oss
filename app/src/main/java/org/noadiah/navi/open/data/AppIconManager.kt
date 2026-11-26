package org.noadiah.navi.open.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import org.noadiah.navi.open.R
import org.noadiah.navi.open.core.KeyValueStore
import org.noadiah.navi.open.core.NaviAppIcon
import org.noadiah.navi.open.core.NaviSettingsKey
import org.noadiah.navi.open.core.NaviSettingsStore

/**
 * 管理 Android 系統桌面啟動圖標（透過 `<activity-alias>` 動態切換「創世記」與「青海波」，不終止前景 Activity）。
 */
object AppIconManager {

    private const val ALIAS_GENESIS = "org.noadiah.navi.open.LauncherGenesis"
    private const val ALIAS_SEIGAIHA = "org.noadiah.navi.open.LauncherSeigaiha"

    @DrawableRes
    fun previewDrawableRes(icon: NaviAppIcon): Int = when (icon) {
        NaviAppIcon.GENESIS -> R.drawable.ic_app_icon_hero
        NaviAppIcon.SEIGAIHA -> R.drawable.ic_app_icon_seigaiha_hero
    }

    /** 讀取當前系統 `PackageManager` 實際啟用的桌面圖標，並與偏好設定保持同步。 */
    fun syncFromSystem(
        context: Context,
        store: KeyValueStore = NaviSettingsStore.defaults
    ): NaviAppIcon {
        val pm = context.packageManager
        val seigaihaComponent = ComponentName(context.packageName, ALIAS_SEIGAIHA)
        val state = runCatching { pm.getComponentEnabledSetting(seigaihaComponent) }
            .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        val active = if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
            NaviAppIcon.SEIGAIHA
        } else {
            NaviAppIcon.GENESIS
        }
        if (store.getString(NaviSettingsKey.appIcon) != active.rawValue) {
            store.setString(NaviSettingsKey.appIcon, active.rawValue)
        }
        return active
    }

    /** 套用指定桌面圖標款式並持久化至 `NaviSettingsKey.appIcon`。 */
    fun apply(
        context: Context,
        icon: NaviAppIcon,
        store: KeyValueStore = NaviSettingsStore.defaults
    ) {
        store.setString(NaviSettingsKey.appIcon, icon.rawValue)
        val pm = context.packageManager
        val genesisComponent = ComponentName(context.packageName, ALIAS_GENESIS)
        val seigaihaComponent = ComponentName(context.packageName, ALIAS_SEIGAIHA)

        val (enableTarget, disableTarget) = when (icon) {
            NaviAppIcon.GENESIS -> genesisComponent to seigaihaComponent
            NaviAppIcon.SEIGAIHA -> seigaihaComponent to genesisComponent
        }

        runCatching {
            if (pm.getComponentEnabledSetting(enableTarget) != PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                pm.setComponentEnabledSetting(
                    enableTarget,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
            if (pm.getComponentEnabledSetting(disableTarget) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                pm.setComponentEnabledSetting(
                    disableTarget,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
        }
    }
}
