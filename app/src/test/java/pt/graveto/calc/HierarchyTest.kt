package pt.graveto.calc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Hierarquia de categorias (subcategorias de UM nível) — funções puras, JVM sem Robolectric.
 * Não está na lista do CI: correr à mão (./gradlew testDebugUnitTest --tests pt.graveto.calc.HierarchyTest).
 */
class HierarchyTest {

    private fun c(nome: String, pai: String? = null) = CatDef(nome, 1, 2, pai)

    @Test
    fun normalizaAgrupaSubcategoriasSobOPai() {
        val out = normalizeCats(listOf(c("A"), c("B"), c("a1", "A"), c("b1", "B"), c("a2", "A")))
        assertEquals(listOf("A", "a1", "a2", "B", "b1"), out.map { it.nome })
    }

    @Test
    fun subComPaiInexistenteOuProprioPassaAPrincipal() {
        val out = normalizeCats(listOf(c("X", "nao-existe"), c("Y", "Y")))
        assertNull(out.first { it.nome == "X" }.parent)
        assertNull(out.first { it.nome == "Y" }.parent)
    }

    @Test
    fun soHaUmNivel_netoPassaAPrincipal() {
        val out = normalizeCats(listOf(c("A"), c("B", "A"), c("C", "B")))
        assertEquals(listOf("A", "B", "C"), out.map { it.nome })
        assertEquals("A", out[1].parent)
        assertNull(out[2].parent)
    }

    @Test
    fun principaisEFilhas() {
        val l = normalizeCats(listOf(c("A"), c("a1", "A"), c("B")))
        assertEquals(listOf("A", "B"), topLevelCats(l).map { it.nome })
        assertEquals(listOf("a1"), childrenOf(l, "A").map { it.nome })
    }

    @Test
    fun moverPrincipalLevaAsSuasSubcategorias() {
        val out = moveTopLevel(listOf(c("A"), c("a1", "A"), c("B"), c("C")), 0, 2)
        assertEquals(listOf("B", "C", "A", "a1"), out.map { it.nome })
    }

    @Test
    fun moverComIndicesForaDosLimitesNaoAltera() {
        val l = listOf(c("A"), c("B"))
        assertEquals(listOf("A", "B"), moveTopLevel(l, 0, 5).map { it.nome })
    }
}
