package pt.graveto.calc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Valida a SINTAXE das especificações dos ícones desenhados em código (CatGlyphs):
 * só operações conhecidas, aridade certa, coordenadas dentro da grelha 24x24.
 * JVM puro (sem Robolectric): apanha erros de digitação nos glifos sem abrir a app.
 */
class CatGlyphsTest {

    @Test
    fun todasAsEspecificacoesTemSintaxeValida() {
        val aridade = mapOf('C' to 3, 'O' to 3, 'L' to 4, 'R' to 5, 'F' to 5)
        val poligonos = setOf('Y', 'Z', 'G')
        for (spec in CatGlyphs.allSpecsForTest()) {
            assertTrue("especificação vazia", spec.isNotBlank())
            for (op in spec.split(";")) {
                val tok = op.trim().split(" ").filter { it.isNotEmpty() }
                val kind = tok[0][0]
                val nums = tok.drop(1).map { it.toFloat() }
                if (kind in poligonos) {
                    assertTrue("polilinha sem pares: $op", nums.size >= 4 && nums.size % 2 == 0)
                } else {
                    assertEquals("aridade errada em: $op", aridade[kind], nums.size)
                }
                assertTrue("fora da grelha: $op", nums.all { it >= -1f && it <= 25f })
            }
        }
    }

    @Test
    fun existemSessentaEDoisIcones() {
        assertEquals(62, CatGlyphs.allSpecsForTest().size)
    }

    @Test
    fun todosOsIconesDoSeletorTemUmTemaEUmSoTema() {
        val vistos = HashMap<Int, Int>()
        for (th in iconThemes()) for (ic in th.icons) vistos[ic] = (vistos[ic] ?: 0) + 1
        for (ic in CAT_ICONS) assertEquals("ícone $ic sem tema (ou em 2 temas)", 1, vistos[ic] ?: 0)
        assertEquals(CAT_ICONS.size, vistos.size)
    }

    @Test
    fun iconesNovosNaoColidemComIdsDeRecursos() {
        // ids de recursos Android são >= 0x7f000000; as chaves novas ficam muito abaixo
        for (k in listOf(CatGlyphs.CAR, CatGlyphs.SCOOTER, CatGlyphs.BOAT, CatGlyphs.FUEL,
            CatGlyphs.GIFT, CatGlyphs.PHONE, CatGlyphs.BED, CatGlyphs.BEER, CatGlyphs.TRASH, CatGlyphs.WIFI, CatGlyphs.PIZZA))
            assertTrue(k < 0x7f000000)
    }
}
