package exh.source

import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

class ExhPreferences(
    private val preferenceStore: PreferenceStore,
) {

    val isHentaiEnabled: Preference<Boolean> = preferenceStore.getBoolean("eh_is_hentai_enabled", true)

    val logLevel: Preference<Int> = preferenceStore.getInt("eh_log_level", 0)
}
