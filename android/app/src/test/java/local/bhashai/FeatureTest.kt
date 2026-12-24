package local.bhashai
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.zip.*
import java.io.ByteArrayOutputStream
import org.json.*
import kotlinx.coroutines.runBlocking

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class FeatureTest {
    @Test fun languageClues(){
        assertEquals("hi",scriptGuess("मेरा नाम राहुल है।"))
        assertEquals("mai",scriptGuess("हमर नाम मोहन अछि।"))
        assertEquals("ne",scriptGuess("म नेपालमा बस्छु। मेरो घर यहाँ छ।"))
        assertEquals("ta",scriptGuess("என் பெயர்"))
        assertEquals("ja",scriptGuess("日本に行きます"))
        assertEquals("hi",scriptGuess("kal meri exam hai"))
        assertEquals("",scriptGuess("1"))
        assertTrue(fastPair("hi","ta"))
        assertFalse(fastPair("en","ne"))
    }
    @Test fun digitalPdfPages(){
        val m=Model(RuntimeEnvironment.getApplication())
        val bytes=java.io.File("src/test/resources/class.pdf").readBytes()
        val pages=runBlocking{m.extract(bytes,"en")}
        assertEquals(2,pages.size)
        assertTrue(pages[0].str("text").contains("17 July"))
        assertTrue(pages[1].str("text").contains("student ID"))
    }
    @Test fun conversationsReopenWithFiles(){
        val m=Model(RuntimeEnvironment.getApplication())
        m.id="device"
        val data=obj("mode" to "General","files" to JSONArray(listOf("Apply by 17 July.")),"source" to "en","turns" to JSONArray(listOf(obj("role" to "user","content" to "When?"),obj("role" to "assistant","content" to "July"))))
        m.deviceCall("entries","POST",obj("kind" to "chat","title" to "Deadline","request_id" to "item","data" to data,"target" to "en"))
        val id=m.items.single().str("id")
        m.deviceCall("history/$id","PUT",obj("text" to "New title"))
        assertEquals("New title",m.items.single().str("title"))
        m.reopen(m.items.single()){assertEquals(1,it)}
        assertTrue(m.useDocument)
        assertEquals("Apply by 17 July.",m.pages.single())
        assertEquals(2,m.turns.size)
        m.newChat()
        assertFalse(m.useDocument)
    }
    @Test fun multilingualDocx(){
        val sample="Hello & <college>\nनमस्ते\nவணக்கம் 2026\nمرحبا\nこんにちは"
        assertEquals(sample,readDocx(makeDocx(sample)))
    }
    @Test fun blockedArchive(){
        val bytes=ByteArrayOutputStream()
        ZipOutputStream(bytes).use{it.putNextEntry(ZipEntry("../document.xml"));it.write("x".toByteArray())}
        assertThrows(IllegalArgumentException::class.java){readDocx(bytes.toByteArray())}
    }
    @Test fun citationsAndMissingFacts(){
        val pages=listOf("Programme overview","Engineering\nScholarships are available.")
        val refs=rankedPages(pages,"Which scholarships are available?",false)
        assertEquals(2,refs.getJSONObject(0).getInt("page"))
        assertEquals(2,refs.getJSONObject(0).getInt("paragraph"))
        assertEquals(0,rankedPages(pages,"What is the tuition fee?",false).length())
    }
    @Test fun activityPlanAndControls(){
        val m=Model(RuntimeEnvironment.getApplication())
        m.id="device"
        val plan=obj("request_id" to "a","title" to "SQL","target" to "ta","days" to 30,"tasks" to JSONArray().put(obj("task" to "Practice","done" to false)))
        m.deviceCall("plans","POST",plan)
        val id=m.items.single().str("id")
        m.deviceCall("favorites/$id?value=true","PUT",obj())
        plan.getJSONArray("tasks").getJSONObject(0).put("done",true)
        m.deviceCall("plans","POST",plan)
        assertTrue(m.items.single().optBoolean("favorite"))
        m.reopen(m.items.single()){}
        assertTrue(m.tasks.single().second)
        assertEquals("SQL",m.planTitle)
        m.deviceCall("history/$id","DELETE",obj())
        assertTrue(m.items.isEmpty())
        assertEquals(2,m.deviceCall("colleges?location=Coimbatore","GET",obj()).getJSONArray("items").length())
        assertEquals(0,m.deviceCall("colleges?budget=2000","GET",obj()).getJSONArray("items").length())
    }
    @Test fun plainTextAndMissingModel(){
        val m=Model(RuntimeEnvironment.getApplication())
        val text="こんにちは\nनमस्ते"
        assertEquals(text,runBlocking{m.extract(text.toByteArray(),"ja")}.single().str("text"))
        assertThrows(IllegalArgumentException::class.java){runBlocking{m.extract(byteArrayOf(0,1,2,0),"en")}}
        assertThrows(IllegalStateException::class.java){runBlocking{m.infer("hello")}}
        assertEquals(33,m.codes.length())
    }
}
