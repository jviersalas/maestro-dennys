package apk.mavier.dguitar.presentation.common

import apk.mavier.dguitar.domain.repository.SettingsRepository

/**
 * Persists the guided progression favorites. Returns true when the item was
 * added and false when it was removed.
 */
fun SettingsRepository.toggleGuidedFavorite(id: String): Boolean {
    val current = loadGuidedFavoriteIds().toMutableSet()
    val added = if (id in current) {
        current.remove(id)
        false
    } else {
        current.add(id)
        true
    }
    saveGuidedFavoriteIds(current)
    return added
}
