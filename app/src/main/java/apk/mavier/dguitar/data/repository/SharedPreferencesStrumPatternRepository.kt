package apk.mavier.dguitar.data.repository

import android.content.Context
import android.content.SharedPreferences
import apk.mavier.dguitar.data.format.StrumPatternCodec
import apk.mavier.dguitar.data.preferences.PreferenceKeys
import apk.mavier.dguitar.domain.model.StrumPattern
import apk.mavier.dguitar.domain.repository.StrumPatternRepository

class SharedPreferencesStrumPatternRepository(context: Context) : StrumPatternRepository {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PreferenceKeys.FILE, Context.MODE_PRIVATE)

    override fun load(): List<StrumPattern> =
        StrumPatternCodec.decode(
            prefs.getString(PreferenceKeys.STRUM_PATTERNS, null)
        )

    override fun save(patterns: List<StrumPattern>) {
        prefs.edit()
            .putString(
                PreferenceKeys.STRUM_PATTERNS,
                StrumPatternCodec.encode(patterns)
            )
            .apply()
    }
}
