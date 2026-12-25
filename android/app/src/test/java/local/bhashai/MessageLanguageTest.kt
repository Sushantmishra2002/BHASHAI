package local.bhashai

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class MessageLanguageTest {
    @Test fun allPickerPairs()=runBlocking {
        val languages=RuntimeEnvironment.getApplication().assets.open("languages.tsv")
            .bufferedReader().useLines{lines->lines.map{it.split('|')}.toList()}
        assertEquals(39,languages.distinctBy{it.first()}.size)
        val bases=mapOf("ks-Deva" to "ks-Arab","sd-Deva" to "sd-Arab","mni-Beng" to "mni-Mtei")
        for((from,_,native) in languages)for((to) in languages){
            assertEquals(to,incomingTarget("me","other",to,true,native))
            assertNull(incomingTarget("me","me",to,true,native))
            val start=bases[from]?:from
            val end=bases[to]?:to
            var cursor=start
            val google:TranslateStep={body,src,dst->
                assertEquals(cursor,src)
                assertFalse(usesMinT(src)||usesMinT(dst))
                cursor=dst
                body
            }
            val mint:TranslateStep={body,src,dst->
                assertEquals(cursor,src)
                assertTrue((mintCode(src)=="en") xor (mintCode(dst)=="en"))
                cursor=dst
                body
            }
            translateMessage(native,from,to,google,mint)
            assertEquals("$from → $to",end,cursor)
        }
    }
    @Test fun detectsSourceAndUsesRecipientChoice()=runBlocking {
        val google:TranslateStep={text,src,dst->
            assertEquals("auto",src)
            assertEquals("내일 몇 시에 만날까요?",text)
            when(dst){
                "fr"->"À quelle heure on se retrouve demain ?"
                "en"->"What time shall we meet tomorrow?"
                else->error("Bad target")
            }
        }
        val mint:TranslateStep={text,src,dst->
            assertEquals("What time shall we meet tomorrow?",text)
            assertEquals("en",src)
            assertEquals("brx",dst)
            "test result"
        }
        assertEquals("À quelle heure on se retrouve demain ?",translateMessage("내일 몇 시에 만날까요?","auto","fr",google,mint))
        assertEquals("test result",translateMessage("내일 몇 시에 만날까요?","auto","brx",google,mint))
    }
    @Test fun respectsScriptVariants(){
        val meitei="ꯃꯤꯇꯩꯂꯣꯟ"
        assertEquals("মিতৈলোন্",MessageScripts.display(meitei,"mni-Beng"))
        assertEquals(meitei,MessageScripts.source("মিতৈলোন্","mni-Beng"))
        for((tag,sample) in listOf("ks-Deva" to "ساروی کھوتہٕ نزدیٖک ریلوے سٹیشن کتہ چھ؟","sd-Deva" to "ويجھي ٽرين اسٽيشن ڪٿي آهي؟")){
            val result=MessageScripts.display(sample+" 12 🙂",tag)
            assertTrue(result,result.endsWith(" 12 🙂"))
            assertTrue(result,result.filter(Char::isLetter).all{it in '\u0900'..'\u097F'})
            assertEquals(sample,MessageScripts.display(sample,tag.substringBefore('-')+"-Arab"))
        }
    }
}
