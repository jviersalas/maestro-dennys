package apk.mavier.dguitar

import apk.mavier.dguitar.presentation.common.CreditsCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CreditsCatalogTest {

    @Test
    fun honorsDennysRuizAndHisWife() {
        val content = CreditsCatalog.content()

        assertEquals("Dennys Ruiz", content.honoreeName)
        assertTrue(content.honoreeDates.contains("2026"))
        val family = content.family.single()
        assertEquals("Yetsi Laya", family.name)
        assertEquals("Esposa de Dennys Ruiz", family.role)
        assertEquals("@yetsi.laya.35", family.socialLabel)
        assertTrue(content.creators.none { it.name == "Yetsi Laya" })
    }

    @Test
    fun listsCreatorsWithTheirRoles() {
        val creators = CreditsCatalog.content().creators

        assertEquals(
            listOf("Javier Rodríguez", "Víctor Balestrini"),
            creators.map { it.name }
        )
        assertEquals("Desarrollador", creators[0].role)
        assertEquals("@jviersalas", creators[0].socialLabel)
        assertEquals("Consejero de módulos y músico", creators[1].role)
        assertEquals("Facebook · @victor.balestrini", creators[1].socialLabel)
    }

    @Test
    fun includesBbKingQuote() {
        val quote = CreditsCatalog.content().quotes.single()

        assertEquals(
            "Cuando llegue mi momento, espero haber dejado un poco de alegría en el mundo a través de mi guitarra.",
            quote.text
        )
        assertEquals("B.B. King", quote.author)
    }
}
