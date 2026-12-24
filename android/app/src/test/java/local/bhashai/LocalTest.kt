package local.bhashai

import org.junit.Assert.*
import org.junit.Test

class LocalTest {
    @Test fun fixedSecureOrigin(){
        assertTrue(HOST.matches(Regex("""https://[a-z0-9]{20}[.]supabase[.]co/functions/v1/bhshai""")))
        assertFalse(HOST.contains("chatgpt"))
        for (path in listOf("../","/","//bad.example",""))assertThrows(IllegalArgumentException::class.java){ Link().bytes(path) }
    }
    @Test fun privateReasoning(){
        assertEquals("", AI.visible("<think>working",false))
        assertEquals("final",AI.visible("<think>unpublished</think> final",true))
    }
    @Test fun chunksPreserveUnicode(){
        val original="a".repeat(719)+"🎂"+"வணக்கம் \nこんにちは\n".repeat(240)
        val chunks=splitText(original)
        assertEquals(original,chunks.joinToString(""))
        assertTrue(chunks.all{it.length<=720&&!it.last().isHighSurrogate()})
    }
}
