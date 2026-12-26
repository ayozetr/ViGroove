package app.vigroove.musicimport

import app.vigroove.musicimport.TextSimilarity.slug
import java.text.Normalizer
import kotlin.test.Test
import kotlin.test.assertEquals

class TextSimilarityTest {
    @Test
    fun `slug drops accents, symbols and case`() {
        assertEquals("despecha official video", slug("  DESPECHÁ (Official Video) "))
        assertEquals("range rover", slug("Rang€ Rov€r"))
        assertEquals("asap", slug("A\$AP"))
    }

    @Test
    fun `slug keeps the letters of other alphabets`() {
        assertEquals("группа крови", slug("Группа крови!"))
        assertEquals("夜に駆ける", slug("「夜に駆ける」"))
        assertEquals("حبيبي", slug("حبيبي"))
        assertEquals("тату 200 км ч", slug("Тату - 200 км/ч"))
    }

    @Test
    fun `slug gives the same result for composed and decomposed text`() {
        for (text in listOf("Дельфин й", "ガラス", "봄날", "Björk")) {
            assertEquals(slug(text), slug(Normalizer.normalize(text, Normalizer.Form.NFD)), text)
        }
    }

    @Test
    fun `slug of a title made only of symbols is empty`() {
        assertEquals("", slug("!!! ***"))
    }
}
