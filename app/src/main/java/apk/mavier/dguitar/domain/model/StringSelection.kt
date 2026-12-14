package apk.mavier.dguitar.domain.model

/**
 * Normalizes a string selection for the fretboard. A selection with every
 * string, no valid strings or no strings at all means "no filter".
 */
object StringSelection {

    fun normalize(selection: Set<Int>?, stringCount: Int): Set<Int>? {
        if (selection == null || stringCount <= 0) return null
        val valid = selection.filter { it in 0 until stringCount }.toSet()
        if (valid.isEmpty() || valid.size >= stringCount) return null
        return valid
    }
}
