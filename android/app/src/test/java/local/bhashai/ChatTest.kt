package local.bhashai

import android.graphics.*
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.*
import androidx.lifecycle.ViewModelProvider
import androidx.compose.ui.semantics.*
import java.io.File
import java.time.Duration
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.json.*
import kotlinx.coroutines.runBlocking

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h790dp-normal-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChatTest {
    @Test fun calculations(){
        assertEquals("2 + 3 = 5",arithmetic("What is 2 + 3?"))
        assertEquals("(8-2)*3/4 = 4.5",arithmetic("(8-2)*3/4"))
        assertEquals("7+6*3 = 25",arithmetic("7+6*3"))
        assertNull(arithmetic("Explain photosynthesis"))
        assertNull(arithmetic("8 1 + 4"))
        assertTrue(arithmetic("9/0")!!.contains("undefined"))
    }
    @Test fun importHistory(){
        val item=obj("kind" to "text","request_id" to "req","id" to "previous","updated" to 123L,
            "data" to obj("text" to "Hello","output" to "नमस्ते"))
        val b=obj("items" to JSONArray(listOf(item,item))).toString().toByteArray()
        val read=phoneHistory(b,emptyList())
        assertEquals(1,read.size)
        assertEquals("नमस्ते",read.single().getJSONObject("data").str("output"))
        assertTrue(phoneHistory(b,read).isEmpty())
    }
    @Test fun messagesContainEveryPage(){
        val pages=(1..30).map{"Section "+it+" "+("行".repeat(1000))}
        val messages=liveMessages("Read",listOf(obj("role" to "user","content" to "Hi"),obj("role" to "assistant","content" to "Hello")),"What?",pages,listOf("abc"),emptyList())
        assertEquals(4,messages.length())
        val parts=messages.getJSONObject(3).getJSONArray("content")
        assertEquals(2,parts.length())
        val prompt=parts.getJSONObject(0).str("text")
        for(p in pages)assertTrue(prompt.contains(p))
        assertTrue(prompt.contains("[Page 30]"))
        assertTrue(parts.getJSONObject(1).getJSONObject("image_url").str("url").endsWith(",abc"))
    }
    @Test fun sourceDetection(){
        assertTrue(needsProof("Who is the current president of Nepal?"))
        assertTrue(needsProof("今日のニュース"))
        assertFalse(needsProof("Explain gravity in simple terms"))
        assertEquals("president Nepal",currentQuery("Who is the current president of Nepal?"))
    }
    @Test fun responseStream(){
        val r=StreamReader()
        assertFalse(r.receive(": connected"))
        assertFalse(r.receive("""data: {"choices":[{"delta":{"reasoning":"private"}}]}"""))
        assertTrue(r.receive("""data: {"choices":[{"delta":{"content":"Hello"}}]}"""))
        assertEquals("Hello",r.text)
        assertFalse(r.done)
        r.receive("""data: {"choices":[{"delta":{"content":" 世界"},"finish_reason":"stop"}]}""")
        assertEquals("Hello 世界",r.text)
        assertTrue(r.done)
        assertThrows(java.io.IOException::class.java){StreamReader().receive("""data: {"error":{"message":"error"}}""")}
    }
    @Test fun translationParser(){
        val t=readTranslated("""[[["おはよう","Good morning"],["。","."]],null,"en"]""")
        assertEquals("おはよう。",t.text)
        assertEquals("en",t.src)
        val original="अ".repeat(3799)+"😀"+"தமிழ் ".repeat(999)
        assertEquals(original,apiChunks(original).joinToString(""))
        assertTrue(apiChunks(original).all{it.length<=3800&&!it.last().isHighSurrogate()})
    }
    @Test fun microphoneFormat(){
        val wav=wavFile(ByteArray(32000))
        val reader=java.nio.ByteBuffer.wrap(wav).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF",String(wav,0,4))
        assertEquals(16000,reader.getInt(24))
        assertEquals(32000,reader.getInt(40))
        assertEquals(32044,wav.size)
    }
    @Test fun attachWithoutManualExtraction(){
        val m=Model(org.robolectric.RuntimeEnvironment.getApplication())
        m.privateMode=true
        m.openFiles=true
        runBlocking{m.attachFiles(listOf("notes.pdf" to File("src/test/resources/class.pdf").readBytes(),"intro.txt" to "हिन्दी".toByteArray()))}
        assertEquals(3,m.pages.size)
        assertTrue(m.pages.last().contains("हिन्दी"))
        assertFalse(m.openFiles)
        assertTrue(m.useDocument)
        val out=java.io.ByteArrayOutputStream()
        Bitmap.createBitmap(120,100,Bitmap.Config.ARGB_8888).apply{eraseColor(Color.RED);compress(Bitmap.CompressFormat.PNG,100,out)}
        runBlocking{m.attachFiles(listOf("pic.png" to out.toByteArray()))}
        assertEquals(1,m.images.size)
        assertTrue(m.pages.first().contains("[Image 1]"))
        m.detach()
        assertTrue(m.images.isEmpty())
        assertFalse(m.useDocument)
    }
    @Test fun dateFromChatWithoutNetwork(){
        val m=Model(org.robolectric.RuntimeEnvironment.getApplication())
        m.privateMode=true
        m.chooseNetwork("ask")
        m.question="What is the date today?"
        val before=clockAnswer(m.question,"en")
        m.send()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        assertNull(m.consent)
        assertEquals(m.notice,2,m.turns.size)
        val response=m.turns.last()
        assertEquals("Device clock",response.str("model"))
        assertTrue(response.str("content") in listOf(before,clockAnswer("What is the date today?","en")))
    }
    @Test fun approvalBeforeNetwork(){
        val m=Model(org.robolectric.RuntimeEnvironment.getApplication())
        m.chooseNetwork("ask");m.question="Hello";m.send()
        assertNotNull(m.consent);assertEquals("",m.busy)
        assertEquals("Hello",m.question);assertTrue(m.turns.isEmpty())
        m.consent=null;m.draft="Thank you";m.translate("text");assertNotNull(m.consent)
    }
}
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w390dp-h790dp-normal-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabsTest {
    @Test fun allTabs(){
        val controller=Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().windowFocusChanged(true)
        try{
            val a=controller.get()
            val m=ViewModelProvider(a)[Model::class.java]
            m.id="device"
            val main=shadowOf(Looper.getMainLooper())
            org.robolectric.shadows.ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
            org.robolectric.shadows.ShadowChoreographer.setPaused(true)
            fun render(){repeat(5){
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                main.idleFor(Duration.ofMillis(100))
                Thread.sleep(10)
            }}
            m.profile=obj("name" to "Student");m.handle="learner";m.verifiedEmail="learner@example.test"
            val v=a.window.decorView
            fun shot(name:String){
                render()
                val b=Bitmap.createBitmap(v.width,v.height,Bitmap.Config.ARGB_8888)
                v.draw(Canvas(b))
                File("build/screens").mkdirs()
                File("build/screens/$name.png").outputStream().use{b.compress(Bitmap.CompressFormat.PNG,100,it)}
                b.recycle()
            }
                fun findOwner(view:android.view.View):SemanticsOwner?{
                    val method=view.javaClass.methods.firstOrNull{it.name=="getSemanticsOwner"&&it.parameterCount==0}
                    if(method!=null)return method.invoke(view) as SemanticsOwner
                    if(view is android.view.ViewGroup)for(i in 0 until view.childCount){
                        findOwner(view.getChildAt(i))?.let{return it}
                    }
                    return null
                }
                fun walk(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap{walk(it)}
            fun click(label:String){
                val nodes=walk(findOwner(v)!!.rootSemanticsNode)
                val control=nodes.first { node->
                    node.config.getOrNull(SemanticsProperties.Text)?.any{it.text.trim()==label}==true &&
                        node.config.getOrNull(SemanticsActions.OnClick)!=null
                }
                assertTrue(control.config[SemanticsActions.OnClick].action!!.invoke())
                render()
            }
            a.setContent{m.Root()}
            shot("01-splash")
            fun splashVisible()=walk(findOwner(v)!!.rootSemanticsNode).any{node->
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("BHASHA AI")==true
            }
            main.idleFor(Duration.ofMillis(4200))
            assertTrue(splashVisible())
            main.idleFor(Duration.ofMillis(450))
            shot("02-welcome")
            assertFalse(splashVisible())
            m.stage.value="auth";shot("04-sign-in")
            click("Sign up");assertEquals("register",m.authAction);shot("04b-register")
            click("Log in");assertEquals("login",m.authAction)
            click("Forgot password?");assertEquals("recover",m.authAction);shot("04c-reset")
            m.id=fresh();m.online=true
            m.stage.value="main";shot("05-home")
            var readThrough=0L
            val caller=fresh()
            m.link=object:Link(){
                override fun bytes(path:String,method:String,json:JSONObject?):ByteArray{
                    val response=when(path){
                        "notifications?count=1"->obj("unread" to 3)
                        "notifications"->obj("items" to JSONArray().apply{
                            listOf("missed","message","follow").forEachIndexed{i,kind->
                                put(obj("kind" to kind,"seq" to 3-i,"peer" to caller,
                                    "username" to "haru","sent" to 1798210800000L,"read" to (readThrough==3L)))
                            }
                        })
                        "notifications/read"->{readThrough=json!!.getLong("through");obj()}
                        else->obj("state" to "idle")
                    }
                    return response.toString().toByteArray()
                }
            }
            fun rendered(label:String)=walk(findOwner(v)!!.rootSemanticsNode).any{node->
                node.config.getOrNull(SemanticsProperties.Text)?.any{it.text==label}==true
            }
            render()
            val bell=walk(findOwner(v)!!.rootSemanticsNode).first{node->
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.any{it.startsWith("Notifications,")}==true &&
                node.config.getOrNull(SemanticsActions.OnClick)!=null
            }
            assertTrue(bell.config[SemanticsActions.OnClick].action!!.invoke())
            repeat(8){if(!rendered("Mark all as read"))render()}
            assertTrue(rendered("Missed voice call")&&rendered("Sent you a message")&&rendered("Started following you"))
            shot("05b-notifications")
            click("Mark all as read")
            repeat(8){if(rendered("Mark all as read"))render()}
            assertEquals(3L,readThrough)
            assertFalse(rendered("Mark all as read"))
            m.link=null;m.page="main";render()
            click("Add friends");assertEquals("search",m.friendsTab)
            click("Messages");assertEquals("inbox",m.friendsTab)
            for(index in listOf(1,2,5,6,3,4,0,1)){
                val nodes=walk(findOwner(v)!!.rootSemanticsNode)
                val options=nodes.filter{it.config.getOrNull(SemanticsProperties.Role)==Role.Tab}
                assertEquals(5,options.size)
                val pos=listOf(0,1,2,6,4).indexOf(when(index){5->2;3->0;else->index})
                assertTrue(options[pos].config[SemanticsActions.OnClick].action!!.invoke())
                render()

                if(index==5)click("Voice")
                if(index==3)click("History")
                if(index==1){
                    shot("06-chat")
                    m.openFiles=true;shot("07-attachments")
                    m.privateMode=true
                    m.work{attachFiles(listOf("Study notes.pdf" to File("src/test/resources/class.pdf").readBytes()))}
                    val until=System.nanoTime()+45000000000L
                    while(m.busy.isNotEmpty()&&System.nanoTime()<until){
                        main.idleFor(Duration.ofMillis(40));Thread.sleep(30)
                    }
                    assertEquals(m.notice,2,m.pages.size)
                    m.question="When is the deadline?";shot("07b-ready")
                    m.privateMode=false;m.newChat();render()
                }
                if(index==2)shot("08-translate")
                if(index==5){
                    shot("09-voice")
                    click("Voice settings")
                    assertTrue(rendered("Two-person conversation"))
                    click("Voice settings")
                }
                if(index==6){
                    m.friendsTab="search";shot("09b-find");m.friendsTab="inbox"
                    val friend=obj("id" to fresh(),"username" to "haru","follower" to 1,"following" to 1)
                    m.friendLanguage="hi"
                    m.messageTranslator=object:MessageTranslator(){
                        override suspend fun read(text:String,target:String,source:String):String{
                            assertEquals("明日、学校で会いましょう。",text)
                            return when(target){
                                "hi"->"चलो कल स्कूल में मिलते हैं."
                                "fr"->if(source=="ja")"À demain à l’école !" else "Retrouvons-nous à l’école demain."
                                else->error("Unexpected target")
                            }
                        }
                    }
                    m.link=object:Link(){
                        override fun bytes(path:String,method:String,json:JSONObject?):ByteArray{
                            val r=when{
                                path.startsWith("friends/chat")->obj("items" to JSONArray().put(
                                    obj("seq" to 11,"body" to "明日、学校で会いましょう。","sender" to friend.str("id"),"sent" to 1798210800000L)),
                                    "canSend" to true,"person" to friend)
                                path.startsWith("friends/inbox")->obj("items" to JSONArray())
                                else->obj("state" to "idle")
                            }
                            return r.toString().toByteArray()
                        }
                    }
                    m.peer=friend
                    // Lazy lists first compose visible rows during measure/draw.
                    fun awaitContent(expected:String){
                        val buffer=Bitmap.createBitmap(v.width,v.height,Bitmap.Config.ARGB_8888)
                        try{
                            repeat(22){
                                render()
                                v.draw(Canvas(buffer))
                                if(walk(findOwner(v)!!.rootSemanticsNode).any{node->
                                    node.config.getOrNull(SemanticsProperties.Text)?.any{it.text==expected}==true
                                })return
                            }
                            fail("Missing message: "+expected)
                        }finally{buffer.recycle()}
                    }
                    awaitContent("चलो कल स्कूल में मिलते हैं.")
                    shot("09c-translated")
                    click("Show original")
                    awaitContent("明日、学校で会いましょう。")
                    shot("09d-original")
                    click("Show translation")
                    m.setReadingLanguage("fr")
                    awaitContent("Retrouvons-nous à l’école demain.")
                    m.setIncomingSource(friend.str("id"),"ja")
                    assertEquals("auto",m.incomingSource(fresh()))
                    awaitContent("À demain à l’école !")
                    m.setReadingLanguage("")
                    awaitContent("明日、学校で会いましょう。")
                    m.peer=null;m.link=null;render()
                }
                if(index==3)shot("10-history")
                if(index==0){
                    m.prefs=obj("theme" to "Dark")
                    shot("05-dark")
                    m.prefs=obj("theme" to "Light")
                    render()
                }
                if(index==4){
                    shot("11-profile")
                    listOf("12-edit","13-settings","14-privacy","15-help","16-about").forEachIndexed{i,name->m.profilePanel=i;shot(name)}
                    m.profilePanel=-1;render()
                }
                val after=walk(findOwner(v)!!.rootSemanticsNode)
                val selected=after.filter{it.config.getOrNull(SemanticsProperties.Role)==Role.Tab}
                val labels=selected.map{it.config.getOrNull(SemanticsProperties.Text).toString()}
                assertTrue("Wrong tab "+index+" of "+labels,selected[pos].config[SemanticsProperties.Selected])
                assertEquals("tab "+index+" of "+labels,index==1,m.chatVisible)
            }
            for(p in listOf("plan","colleges","packs")){m.page=p;shot(p)}
        }finally{controller.pause().stop().destroy()}
    }
}
