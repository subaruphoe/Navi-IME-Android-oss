package org.noadiah.navi.open.core

/**
 * 鍵盤皮膚識別碼（開源版內建 `SYSTEM` 系統原生與品牌代表色 `TANAKH` 塔納赫兩款純向量皮膚）。
 */
enum class KeyboardSkinID(val rawValue: String) {
    SYSTEM("system"),
    TANAKH("tanakh");

    val id: String get() = rawValue

    val title: String
        get() = when (this) {
            SYSTEM -> "系統原生"
            TANAKH -> "塔納赫"
        }

    fun title(script: ScriptOutput): String = NaviI18n.text(title, script)

    val subtitle: String
        get() = when (this) {
            SYSTEM -> "跟牢 Material You 系統配色，乾淨清爽。"
            TANAKH -> "素雅古卷羊皮紙，配書卷襯線搭朱砂印章。"
        }

    fun subtitle(script: ScriptOutput): String = NaviI18n.text(subtitle, script)

    companion object {
        fun fromRawValue(raw: String?): KeyboardSkinID? =
            entries.firstOrNull { it.rawValue == raw }
    }
}

/**
 * 鍵盤皮膚偏好設定（開源版無付費限制，直接儲存並讀取所選皮膚）。
 */
object KeyboardSkinPreferences {
    const val OFFICIAL_WEBSITE_URL = "https://navi.noadiah.com"
    const val PRIVACY_POLICY_URL = "https://navi.noadiah.com/privacy"
    const val TERMS_OF_USE_URL = "https://navi.noadiah.com/terms"

    fun selectSkin(
        skin: KeyboardSkinID,
        store: KeyValueStore = NaviSettingsStore.defaults
    ) {
        store.setString(NaviSettingsKey.keyboardSkin, skin.rawValue)
    }

    fun activeSkin(
        store: KeyValueStore = NaviSettingsStore.defaults
    ): KeyboardSkinID {
        val raw = store.getString(NaviSettingsKey.keyboardSkin)
        return KeyboardSkinID.fromRawValue(raw) ?: KeyboardSkinID.SYSTEM
    }
}
