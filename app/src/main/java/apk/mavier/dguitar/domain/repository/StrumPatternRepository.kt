package apk.mavier.dguitar.domain.repository

import apk.mavier.dguitar.domain.model.StrumPattern

/** Stores the strumming patterns created by the user. */
interface StrumPatternRepository {
    fun load(): List<StrumPattern>
    fun save(patterns: List<StrumPattern>)
}
