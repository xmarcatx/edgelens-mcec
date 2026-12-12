package it.uniroma1.edgelens.data

import it.uniroma1.edgelens.data.local.LabelCodec
import it.uniroma1.edgelens.data.settings.SettingsRepository
import it.uniroma1.edgelens.domain.LabelScore
import org.junit.Assert.assertEquals
import org.junit.Test

class LabelCodecTest {
    @Test fun roundTrip() {
        val labels = listOf(LabelScore("golden retriever", 0.91f, "litert"), LabelScore("Dog", 0.8f, "mlkit"))
        assertEquals(labels, LabelCodec.decode(LabelCodec.encode(labels)))
    }

    @Test fun separatorsInsideLabelsAreEscaped() {
        val decoded = LabelCodec.decode(LabelCodec.encode(listOf(LabelScore("a|b;c", 0.5f, "x"))))
        assertEquals(1, decoded.size)
        assertEquals("a/b,c", decoded[0].label)
    }

    @Test fun emptyAndMalformed() {
        assertEquals(emptyList<LabelScore>(), LabelCodec.decode(""))
        assertEquals(emptyList<LabelScore>(), LabelCodec.decode("broken"))
    }

    @Test fun normalizeUrl_addsSchemeAndSlash() {
        assertEquals("http://192.168.1.10:5000/", SettingsRepository.normalizeUrl("192.168.1.10:5000"))
        assertEquals("https://x.y/", SettingsRepository.normalizeUrl(" https://x.y "))
        assertEquals("http://a/", SettingsRepository.normalizeUrl("http://a/"))
    }
}
