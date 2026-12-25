package local.bhashai

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class SocialTest {
    @Test fun authenticatedSessionsOnly(){
        val account=obj("id" to fresh(),"username" to "study.room","email" to "reader@example.test","token" to "7".repeat(64))
        assertTrue(validSession(account))
        for(key in listOf("id","username","email","token")){
            assertFalse(validSession(JSONObject(account.toString()).apply{remove(key)}))
        }
        assertFalse(validSession(obj("id" to "device")))
        assertFalse(validSession(account.put("id","device")))
    }
    @Test fun receiverLanguage(){
        assertEquals("hi",incomingTarget("one","two","hi",true,"こんにちは"))
        assertEquals("ja",incomingTarget("two","one","ja",true,"नमस्ते"))
        assertNull(incomingTarget("one","one","hi",true,"Hello"))
        assertNull(incomingTarget("one","two","",true,"Hello"))
        assertNull(incomingTarget("one","two","hi",false,"Hello"))
        assertNull(incomingTarget("one","two","hi",true,"https://example.org"))
        assertNull(incomingTarget("one","two","hi",true,"123 🙏"))
    }
    @Test fun notificationLabels(){
        assertEquals("Missed voice call",notificationText("missed"))
        assertEquals("Started following you",notificationText("follow"))
        assertEquals("Sent you a message",notificationText("message"))
    }
    @Test fun callingPermissions(){
        for(inbound in 0..1)for(outbound in 0..1)
            assertEquals(inbound==1&&outbound==1,canCall(obj("following" to outbound,"follower" to inbound)))
        assertFalse(canCall(JSONObject()))
    }
    @Test fun handles(){
        assertTrue(validHandle("sushant_1"))
        assertTrue(validHandle("study.jp"))
        for(handle in listOf("jo","two words","a..b","a@b","a".repeat(33)))assertFalse(validHandle(handle))
    }
    @Test fun messagesStayOrdered(){
        fun row(n:Long)=obj("seq" to n,"body" to "こんにちは")
        val rows=mergeThread(listOf(row(41),row(44)),listOf(row(42),row(44),row(43)))
        assertEquals(listOf(41L,42L,43L,44L),rows.map{it.getLong("seq")})
        assertEquals(40L,mergeThread(rows,listOf(row(40))).first().getLong("seq"))
    }
}
