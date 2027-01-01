package com.worddrill.app.util

import org.junit.Assert.*
import org.junit.Test

class VoiceIndexTest {
    @Test fun preserveAbbreviationsAndNeverResolveArbitraryFileNames() {
        val index = VoiceIndex(sequenceOf("IT\tvoice001.wdr\t0\t240", "it\tvoice001.wdr\t240\t200", "don't\tvoice002.wdr\t0\t123"))
        assertEquals(0L, index["IT"]!!.offset)
        assertEquals(240L, index[" It "]!!.offset)
        assertEquals("voice002.wdr", index["don’t"]!!.bundle)
        assertNull(index["../voice001.wdr"])
    }
}
