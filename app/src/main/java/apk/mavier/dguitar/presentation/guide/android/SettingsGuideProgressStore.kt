package apk.mavier.dguitar.presentation.guide.android

import apk.mavier.dguitar.domain.repository.SettingsRepository
import apk.mavier.dguitar.presentation.guide.GuideId
import apk.mavier.dguitar.presentation.guide.GuideProgressStore

/** Persists which guides have been seen using the app's settings storage. */
class SettingsGuideProgressStore(
    private val settings: SettingsRepository,
) : GuideProgressStore {

    override fun isSeen(id: GuideId): Boolean = settings.isGuideSeen(id.value)

    override fun markSeen(id: GuideId) = settings.markGuideSeen(id.value)

    override fun clear(id: GuideId) = settings.clearGuideSeen(id.value)

    override fun clearAll() = settings.clearAllGuides()
}
