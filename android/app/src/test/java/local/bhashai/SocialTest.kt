package local.bhashai

import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class SocialTest {
    @Test fun backgroundRingAndCancellation(){
        val c=org.robolectric.Robolectric.buildService(CallAlerts::class.java).create()
        val service=c.get()
        val manager=service.getSystemService(android.app.NotificationManager::class.java)
        manager.createNotificationChannel(android.app.NotificationChannel("ring","Incoming",4))
        val r=obj("state" to "ringing","id" to "sample","username" to "demo","remaining" to 21000)
        try{
            CallAlerts.visible=true
            service.update(r)
            assertFalse(manager.activeNotifications.any{it.id==41})
            CallAlerts.visible=false
            service.update(r)
            val ring=manager.activeNotifications.single{it.id==41}.notification
            assertEquals(android.app.Notification.CATEGORY_CALL,ring.category)
            assertEquals(21000L,ring.timeoutAfter)
            assertNotNull(ring.contentIntent)
            service.update(r)
            assertEquals(1,manager.activeNotifications.count{it.id==41})
            service.update(obj("state" to "idle"))
            assertFalse(manager.activeNotifications.any{it.id==41})
        }finally{CallAlerts.visible=false;c.destroy()}
    }
    @Test fun failedMicrophoneDoesNotAcceptCall(){
        val app=org.robolectric.RuntimeEnvironment.getApplication()
        val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
        val requests=java.util.concurrent.CopyOnWriteArrayList<String>()
        val link=object:Link(){
            override fun bytes(path:String,method:String,json:JSONObject?):ByteArray{
                requests.add(path)
                return obj("state" to "ringing","username" to "demo","id" to "incoming").toString().toByteArray()
            }
        }
        val calls=VoiceCalls(app,scope)
        fun waitUntil(ok:()->Boolean){
            repeat(200){
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                if(ok())return
                Thread.sleep(10)
            }
            fail("Event not received. Requests: "+requests)
        }
        try{
            scope.launch{calls.listen(link)}
            waitUntil{calls.active!=null}
            val session=checkNotNull(calls.active)
            calls.answer(session)
            waitUntil{session.rtc?.view!=null}
            assertFalse("calls/accept" in requests)
            session.rtc!!.Bridge().event("failed","")
            waitUntil{"calls/end" in requests}
            assertNull(calls.active)
            assertFalse("calls/accept" in requests)
            assertTrue(calls.feedback.isNotBlank())
        }finally{calls.shutdown();scope.cancel()}
    }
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
    @Test fun callWakeSignal(){
        assertTrue(callTopic("ring-"+"a".repeat(64)))
        assertFalse(callTopic("ring-username"))
        assertFalse(callTopic("ring-"+"A".repeat(64)))
    }
    @Test fun incomingAlertsExpire(){
        val r=obj("state" to "ringing","id" to "i","remaining" to 49000)
        assertEquals(45000L,ringTime(r))
        assertEquals(0L,ringTime(r.put("remaining",-5)))
        assertEquals(0L,ringTime(r.put("remaining",10000).put("state","ended")))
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
