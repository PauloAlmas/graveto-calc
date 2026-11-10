package pt.graveto.calc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Guarda de textos (08-11): a app traduz TODOS os textos com getString(id, *args), que usa
 * String.format — um «%» solto (ex.: «Toca em % para ver as taxas») fazia a app FECHAR com erro
 * ao abrir a Ajuda. Este teste lê os strings.xml e falha se houver «%» que não seja
 * %s / %d / %1$s / %2$d / %%, e se os dois idiomas não tiverem os mesmos textos.
 * JVM puro; se não encontrar a pasta res (diretório de trabalho diferente) ignora-se.
 */
class StringsFormatTest {

    private fun resDir(): File? =
        listOf("src/main/res", "app/src/main/res").map { File(it) }.firstOrNull { it.isDirectory }

    private fun load(dir: String): Map<String, String> {
        val text = File(resDir()!!, "$dir/strings.xml").readText(Charsets.UTF_8)
        val out = LinkedHashMap<String, String>()
        Regex("<string name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
            .findAll(text).forEach { out[it.groupValues[1]] = it.groupValues[2] }
        return out
    }

    @Test
    fun nenhumPercentSoltoNosTextos() {
        assumeTrue(resDir() != null)
        val valido = Regex("%\\d+\\\$[sd]|%%|%[sd]")
        for (dir in listOf("values", "values-pt")) {
            for ((nome, valor) in load(dir)) {
                val resto = valor.replace(valido, "")
                assertTrue("«$nome» ($dir) tem «%» solto: $valor", !resto.contains('%'))
            }
        }
    }

    @Test
    fun mesmosTextosNosDoisIdiomas() {
        assumeTrue(resDir() != null)
        assertEquals(load("values").keys, load("values-pt").keys)
    }
}
