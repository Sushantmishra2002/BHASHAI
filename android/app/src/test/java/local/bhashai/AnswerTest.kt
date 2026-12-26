package local.bhashai

import android.Manifest
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.*
import androidx.lifecycle.ViewModelProvider
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h790dp-normal-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AnswerTest {
    @Test fun androidAnswerButtonConnectsBothSidesAndEndsOnce(){
        val controller=Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().windowFocusChanged(true)
        val a=controller.get()
        val m=ViewModelProvider(a)[Model::class.java]
        val scope=CoroutineScope(Dispatchers.Main.immediate+SupervisorJob())
        val invite=fresh()
        val events=CopyOnWriteArrayList<String>()
        val state=AtomicReference("idle")
        val api=object:Link(){
            override fun bytes(path:String,method:String,json:JSONObject?):ByteArray{
                events.add(path)
                when(path){
                    "calls/start"->state.set("ringing")
                    "calls/accept"->state.set("accepted")
                    "calls/end"->state.set("ended")
                }
                return obj("id" to invite,"username" to "haru","state" to state.get(),
                    "remaining" to 42000,"media" to "relay").toString().toByteArray()
            }
        }
        fun phone(side:Boolean)=VoiceCalls(a.application,scope){app,callback->object:AudioPeer(app,callback){
            override suspend fun open(){events.add("open-$side")}
            override fun connect(id:String,caller:Boolean,params:JSONObject){
                assertEquals(invite,id)
                assertEquals(side,caller)
                callback("connected")
            }
        }}
        val sender=phone(true)
        val receiver=phone(false)
        val main=shadowOf(Looper.getMainLooper())
        fun tick(){
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            main.idleFor(Duration.ofMillis(64))
            Thread.sleep(8)
        }
        fun until(done:()->Boolean){
            repeat(150){tick();if(done())return}
            fail("Timed out: $events, ${receiver.feedback}")
        }
        fun owner(view:android.view.View):SemanticsOwner?{
            val method=view.javaClass.methods.firstOrNull{it.name=="getSemanticsOwner"&&it.parameterCount==0}
            if(method!=null)return method.invoke(view) as SemanticsOwner
            if(view is android.view.ViewGroup)for(i in 0 until view.childCount)owner(view.getChildAt(i))?.let{return it}
            return null
        }
        fun nodes(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap{nodes(it)}
        fun click(text:String,twice:Boolean=false){
            repeat(4){tick()}
            val button=nodes(owner(a.window.decorView)!!.rootSemanticsNode).first{n->
                n.config.getOrNull(SemanticsProperties.Text)?.any{it.text.trim()==text}==true&&
                    n.config.getOrNull(SemanticsActions.OnClick)!=null}
            val action=button.config[SemanticsActions.OnClick].action!!
            action()
            if(twice)action()
        }
        try{
            shadowOf(a.application).grantPermissions(Manifest.permission.RECORD_AUDIO)
            m.id=fresh();m.link=api
            sender.dial(api,obj("username" to "learner","id" to m.id))
            until{state.get()=="ringing"}
            CallAlerts.visible=true
            a.setContent{m.CallOverlay(receiver)}
            until{receiver.active?.waiting==true}
            click("Answer",twice=true)
            until{receiver.active?.connected==true&&sender.active?.connected==true}
            assertFalse(a.isFinishing)
            assertTrue(CallAlerts.handled(a,invite))
            assertEquals(1,events.count{it=="calls/accept"})
            assertEquals(1,events.count{it=="open-false"})
            assertTrue(events.indexOf("open-false")<events.indexOf("calls/accept"))
            click("Mute")
            assertTrue(receiver.active!!.microphoneOff)
            click("End call")
            until{receiver.active==null&&sender.active==null}
            assertEquals(1,events.count{it=="calls/end"})
        }finally{
            CallAlerts.visible=false
            receiver.shutdown();sender.shutdown();scope.cancel()
            controller.pause().stop().destroy()
        }
    }
}
