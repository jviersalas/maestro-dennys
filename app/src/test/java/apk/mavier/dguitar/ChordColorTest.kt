package apk.mavier.dguitar

import apk.mavier.dguitar.presentation.theme.ChordColorProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ChordColorTest {

    @Test
    fun aIsBlue() {
        assertEquals(0xFF1E88E5.toInt(), ChordColorProvider.baseColor(9))
    }

    @Test
    fun dIsOrange() {
        assertEquals(0xFFFB8C00.toInt(), ChordColorProvider.baseColor(2))
    }

    @Test
    fun naturalNotesFollowTheReferenceColors() {
        assertEquals(0xFFE53935.toInt(), ChordColorProvider.baseColor(0)) // C rojo
        assertEquals(0xFFFB8C00.toInt(), ChordColorProvider.baseColor(2)) // D naranja
        assertEquals(0xFFFDD835.toInt(), ChordColorProvider.baseColor(4)) // E amarillo
        assertEquals(0xFF43A047.toInt(), ChordColorProvider.baseColor(5)) // F verde
        assertEquals(0xFF00897B.toInt(), ChordColorProvider.baseColor(7)) // G verde azulado
        assertEquals(0xFF1E88E5.toInt(), ChordColorProvider.baseColor(9)) // A azul
        assertEquals(0xFF8E24AA.toInt(), ChordColorProvider.baseColor(11)) // B morado
    }

    @Test
    fun rootKeepsBaseColor() {
        val base = ChordColorProvider.baseColor(9)
        assertEquals(base, ChordColorProvider.shadeForRole(base, 0))
    }

    @Test
    fun thirdAndFifthGetLighterShades() {
        val base = ChordColorProvider.baseColor(2)
        assertNotEquals(base, ChordColorProvider.shadeForRole(base, 4))
        assertNotEquals(base, ChordColorProvider.shadeForRole(base, 7))
    }
}
