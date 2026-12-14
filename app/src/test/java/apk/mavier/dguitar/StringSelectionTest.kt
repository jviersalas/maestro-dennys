package apk.mavier.dguitar

import apk.mavier.dguitar.domain.model.StringSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StringSelectionTest {

    @Test
    fun nullMeansNoFilter() {
        assertNull(StringSelection.normalize(null, 6))
    }

    @Test
    fun emptyMeansNoFilter() {
        assertNull(StringSelection.normalize(emptySet(), 6))
    }

    @Test
    fun partialSelectionIsKept() {
        assertEquals(setOf(0, 2, 5), StringSelection.normalize(setOf(0, 2, 5), 6))
    }

    @Test
    fun selectingEveryStringMeansNoFilter() {
        assertNull(StringSelection.normalize(setOf(0, 1, 2, 3, 4, 5), 6))
    }

    @Test
    fun invalidIndicesAreRemoved() {
        assertEquals(setOf(0, 1), StringSelection.normalize(setOf(0, 1, 5), 4))
    }

    @Test
    fun selectionThatBecomesEmptyMeansNoFilter() {
        assertNull(StringSelection.normalize(setOf(4, 5), 4))
    }

    @Test
    fun oneStringIsAValidFilter() {
        assertEquals(setOf(3), StringSelection.normalize(setOf(3), 6))
    }
}
