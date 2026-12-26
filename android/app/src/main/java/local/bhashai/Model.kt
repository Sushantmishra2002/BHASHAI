package local.bhashai

import android.app.Application
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.datastore.preferences.core.*
import androidx.room.Room
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.*
import java.util.UUID
import java.io.IOException

fun fresh()=UUID.randomUUID().toString()
data class Lang(val tag:String,val name:String,val native:String,val code:String,val ocr:String,val speech:String)
class Model(val app:Application):AndroidViewModel(app) {
    val languages=app.assets.open("languages.tsv").bufferedReader().readLines().map{
        val c=it.split('|'); Lang(c[0],c[1],c[2],c[3],c[4],c[5])
    }
    val packs=JSONObject(app.assets.open("ui.json").bufferedReader().readText())
    val codes=JSONObject(app.assets.open("nllb.json").bufferedReader().readText())
    val ocrSizes=JSONObject(app.assets.open("ocr.json").bufferedReader().readText())
    var ui by mutableStateOf("en")
    fun tr(k:String)=packs.optJSONObject(ui)?.optString(k,k)?:k
    val stage=MutableStateFlow("splash")
    var online by mutableStateOf(false)
    var busy by mutableStateOf("")
    var notice by mutableStateOf("")
    var handle by mutableStateOf("")
    var verifiedEmail by mutableStateOf("")
    var friendLanguage by mutableStateOf("")
    private val friendPrefs=app.getSharedPreferences("friend.language",0)
    private val sourceFor=mutableStateMapOf<String,String>()
    fun incomingSource(sender:String)=sourceFor[sender]?:friendPrefs.getString("source.$id.$sender",null)
        ?.takeIf{tag->languages.any{it.tag==tag}}?:"auto"
    fun setIncomingSource(sender:String,tag:String){
        sourceFor[sender]=tag
        friendPrefs.edit().putString("source.$id.$sender",tag).apply()
    }
    fun setReadingLanguage(tag:String){
        friendLanguage=tag
        friendPrefs.edit().putString(id,tag).putBoolean("mint.$id",usesMinT(tag)).apply()
    }
    var messageTranslator=MessageTranslator()
        internal set
    val calls=VoiceCalls(app,viewModelScope)
    var friendsTab by mutableStateOf("inbox")
    var peer by mutableStateOf<JSONObject?>(null)
    val guest get()=id=="device"
    var avatar=""
    var unsaved by mutableStateOf<JSONObject?>(null)
    var chatVisible by mutableStateOf(false)
    var pending by mutableStateOf("")
    var retrying by mutableStateOf(false)
    var installed by mutableStateOf(false)
    var selectedAI by mutableIntStateOf(0)
    var useMT by mutableStateOf(app.getSharedPreferences("models",0).getBoolean("mt",false))
    var packVersion by mutableIntStateOf(0)
    var id by mutableStateOf("")
    var link by mutableStateOf<Link?>(null)
    var profile by mutableStateOf(obj())
    var prefs by mutableStateOf(obj())
    var photo by mutableStateOf<Bitmap?>(null)
    var items by mutableStateOf(listOf<JSONObject>())
    var caps by mutableStateOf(obj())
    var profilePanel by mutableIntStateOf(-1)
    var authAction by mutableStateOf("login")
    var page by mutableStateOf("main")
    var privateMode by mutableStateOf(false)
    var source by mutableStateOf("auto")
    var target by mutableStateOf("hi")
    var answer by mutableStateOf("en")
    var draft by mutableStateOf("")
    var question by mutableStateOf("")
    var result by mutableStateOf(obj())
    var turns by mutableStateOf(listOf<JSONObject>())
    var partial by mutableStateOf("")
    var thread=fresh()
    var mode by mutableStateOf("General")
    var request=""
    var translationKey=fresh()
    var previousInput=""
    var job:Job?=null
    val languageEngine=LanguageEngine()
    var research:Translator?=null
    var idleJob:Job?=null
    var openFiles by mutableStateOf(false)
    var dictate by mutableStateOf(false)
    val net=Online()
    private val access=app.getSharedPreferences("network",0)
    var policy by mutableStateOf(access.getString("mode","ask")?:"ask")
    var consent by mutableStateOf<(() -> Unit)?>(null)
    val live get()=policy!="local"
    fun chooseNetwork(value:String){
        net.clear();messageTranslator.clear()
        policy=value
        access.edit().putString("mode",value).apply()
    }
    fun authorize(block:()->Unit){
        if(policy=="ask")consent=block else block()
    }
    var images by mutableStateOf(listOf<String>())
    var missingImage by mutableStateOf(false)
    var searchWeb by mutableStateOf(false)
    var cloudMic by mutableStateOf(true)
    var voiceFrom="auto"
    var textFrom="auto"
    fun detach(){
        images=emptyList();missingImage=false;pages=emptyList();docOut=emptyList();useDocument=false;attachmentName="";mode="General"
    }
    var detected by mutableStateOf("")
    var autoAnswer by mutableStateOf(true)
    var editIndex by mutableIntStateOf(-1)
    var attachmentName by mutableStateOf("")
    var docs by mutableStateOf(false)
    var pages by mutableStateOf(listOf<String>())
    var docOut by mutableStateOf(listOf<String>())
    var docId=fresh()
    var current by mutableIntStateOf(0)
    var fileLanguage by mutableStateOf("en")
    var useDocument by mutableStateOf(false)
    var transcript by mutableStateOf("")
    var voiceResult by mutableStateOf(obj())
    var dialogue by mutableStateOf(listOf<String>())
    var planId=fresh()
    var planTitle by mutableStateOf("")
    var days by mutableIntStateOf(30)
    var tasks by mutableStateOf(listOf<Pair<String,Boolean>>())
    var schools by mutableStateOf(listOf<JSONObject>())
    var selection by mutableStateOf(listOf<JSONObject>())
    var tts:TextToSpeech?=null
    var ready by mutableStateOf(false)
    var recording by mutableStateOf(false)
    val shelf=Room.databaseBuilder(app,Vault::class.java,"shelf.db").build().shelf()
    private val account=stringPreferencesKey("account")
    private val locale=stringPreferencesKey("language")
    init {
        selectedAI=app.getSharedPreferences("models",0).getInt("pack",0);installed=modelFile().exists()
        tts=TextToSpeech(app){ready=it==TextToSpeech.SUCCESS}
        viewModelScope.launch {
            try{
                val settings=app.settings.data.first()
                ui=settings[locale]?:"en"
                val saved=settings[account]
                if(saved==null){delay(650);stage.value="auth"}
                else restoreSession(JSONObject(Key.open(saved)))
            }catch(e:CancellationException){throw e}
            catch(_:Exception){
                if(stage.value=="splash"){id="";link=null;stage.value="auth";notice="Please sign in again."}
            }
        }
    }
    fun releaseModels(){
        val t=research;research=null
        if(t!=null)Thread{runCatching{t?.close()}}.start()
    }
    override fun onCleared(){calls.shutdown();messageTranslator.clear();net.clear();tts?.shutdown();languageEngine.clear();releaseModels()}
    fun voice(tag:String)=if(!ready)null else tts?.voices?.firstOrNull{
        !it.isNetworkConnectionRequired && it.locale.language==java.util.Locale.forLanguageTag(tag).language && "notInstalled" !in it.features.orEmpty()
    }
    fun speak(text:String,tag:String){
        if(recording){notice="Stop recording before playback.";return}
        val v=voice(tag)?:run{notice="No offline voice. Download voice data in Android text-to-speech settings or read the text.";return}
        tts?.voice=v
        tts?.setSpeechRate(prefs.str("speed").toFloatOrNull()?:1f)
        text.chunked(3000).forEachIndexed{i,t->tts?.speak(t,if(i==0)0 else 1,null,fresh())}
    }
    fun setLanguage(tag:String){ui=tag;viewModelScope.launch{app.settings.edit{it[locale]=tag}}}
    fun work(label:String="Connecting…",action:suspend Model.()->Unit){
        if(busy.isNotEmpty())return
        idleJob?.cancel();busy=label;notice=""
        job=viewModelScope.launch {
            try{action()}
            catch(e:TimeoutCancellationException){notice="This took too long. Try a shorter request or retry on Wi-Fi."}
            catch(e:CancellationException){notice="Cancelled"}
            catch(e:Failure){notice=e.message.orEmpty();if(e.status==401 && id!="")forget()}
            catch(e:javax.net.ssl.SSLException){notice="Certificate verification failed. Check your internet connection.";online=false}
            catch(e:IOException){
                if(pending!=""&&live)notice="Connection lost. Check your internet and retry."
                else if(guest)notice="Could not read or save this file. Check your phone storage and retry."
                else{online=false;notice="Connection failed. Check your internet and try again."}
            }
            catch(e:LinkageError){notice="Unavailable on this phone. Check Android and CPU compatibility."}
            catch(e:OutOfMemoryError){notice="Low memory. Try a smaller model or a shorter page."}
            catch(e:Exception){notice=if((e is IllegalStateException || e is IllegalArgumentException)&&e.message?.contains("requirement failed",true)==false)e.message.orEmpty().take(160) else "Could not complete this request. Check the input and try again."}
            finally{idleJob=viewModelScope.launch{delay(90000);if(busy.isEmpty())releaseModels()};pending="";retrying=false;partial="";busy="";request=""}
        }
    }
    fun stop(){
        net.cancel();job?.cancel();link?.stop();AI.stop();downloads.dispatcher.cancelAll()
    }
    suspend fun fetch(path:String,method:String="GET",data:JSONObject?=null):ByteArray {
        val l=link?:throw IOException()
        return withContext(Dispatchers.IO){l.bytes(path,method,data)}
    }
    suspend fun call(path:String,method:String="GET",data:JSONObject?=null,upload:ByteArray?=null):JSONObject{
        val payload=if(upload!=null)withContext(Dispatchers.Default){obj("photo" to shrinkPhoto(upload))} else data
        val response=JSONObject(String(fetch(path,method,payload),Charsets.UTF_8))
        online=true
        return response
    }
    suspend fun authenticate(action:String,user:String,password:String,email:String,ticket:String){
        link=Link()
        val result=call(action,"POST",obj("username" to user.trim(),"password" to password,"email" to email.trim(),"ticket" to ticket))
        require(validSession(result)){"Sign in again."}
        app.settings.edit{it[account]=Key.wrap(result.toString())}
        restoreSession(result)
    }
    private suspend fun restoreSession(info:JSONObject){
        check(validSession(info))
        id=info.str("id");handle=info.str("username");verifiedEmail=info.str("email")
        link=Link().apply{token=info.str("token")}
        sourceFor.clear()
        // Existing Google-only permission does not authorize sending text to another provider.
        friendLanguage=friendPrefs.getString(id,"").orEmpty().takeIf{tag->
            languages.any{it.tag==tag} && (!usesMinT(tag)||friendPrefs.getBoolean("mint.$id",false))
        }.orEmpty()
        profile=obj("name" to handle,"role" to "Student")
        try{
        shelf.read(id)?.let{
            val saved=withContext(Dispatchers.IO){JSONObject(Key.open(if(it.sealedData=="file")cacheFile().readText() else it.sealedData))}
            avatar=saved.str("avatar")
            if(avatar!="")photo=android.util.Base64.decode(avatar,0).let{BitmapFactory.decodeByteArray(it,0,it.size)}
            profile=saved.getJSONObject("profile");prefs=saved.getJSONObject("prefs")
            items=saved.getJSONArray("history").rows()
            draft=saved.str("draft");question=saved.str("question")
            autoAnswer=prefs.str("autoAnswer")!="false";answer=prefs.str("answer").ifEmpty{"en"}
        }
        }catch(e:CancellationException){throw e}
        catch(_:Exception){notice="Refreshing saved history from your account."}
        privateMode=prefs.str("private")=="yes"
        stage.value="main"
        if(busy.isEmpty())work("Syncing…"){refresh(true)} else refresh(true)
    }
    fun cacheFile()=java.io.File(app.filesDir,"snapshot")
    val saveLock=kotlinx.coroutines.sync.Mutex()
    suspend fun saveLocal(){
        saveLock.lock()
        try{writeLocal()}finally{saveLock.unlock()}
    }
    suspend fun writeLocal(){
        if(id.isEmpty())return
        val cache=obj("avatar" to avatar,"profile" to profile,"prefs" to prefs,"history" to JSONArray(items),
            "draft" to if(privateMode)"" else draft,"question" to if(privateMode)"" else question)
        val owner=id
        withContext(Dispatchers.IO){val sealed=Key.wrap(cache.toString())
            if(sealed.length>1100000){
                val temp=java.io.File(app.filesDir,"new-cache")
                temp.writeText(sealed);check(temp.renameTo(cacheFile()))
                shelf.put(Snapshot(owner,"file"))
            }else{shelf.put(Snapshot(owner,sealed));cacheFile().delete()}}
    }
    fun pause(){
        if(id!="" && stage.value=="main")viewModelScope.launch{
            try{saveLocal()}
            catch(e:CancellationException){throw e}
            catch(_:Exception){notice="Could not save on this device."}
        }
    }
    suspend fun refresh(full:Boolean=false){
        if(guest){
            photo=if(avatar=="")null else android.util.Base64.decode(avatar,0).let{BitmapFactory.decodeByteArray(it,0,it.size)}
            saveLocal();return
        }
        if(full){
            val data=call("profile");require(data.str("id")==id)
            profile=data.getJSONObject("profile");prefs=data.getJSONObject("preferences")
            autoAnswer=prefs.str("autoAnswer")!="false";answer=prefs.str("answer").ifEmpty{"en"}
            privateMode=prefs.str("private")=="yes"
            if(prefs.str("ui")!="")setLanguage(prefs.str("ui"))
            photo=if(data.optBoolean("photo"))withContext(Dispatchers.IO){
                val bytes=fetch("photo");avatar=android.util.Base64.encodeToString(bytes,android.util.Base64.NO_WRAP);BitmapFactory.decodeByteArray(bytes,0,bytes.size)
            }else{avatar="";null}
            caps=obj()
        }
        val all=mutableListOf<JSONObject>()
        do {
            val batch=call("history?limit=50&offset="+all.size).getJSONArray("items").rows()
            all.addAll(batch)
        }while(batch.size==50)
        items=all;saveLocal()
    }
    fun newChat(){detach();searchWeb=false;editIndex=-1;thread=fresh();turns=emptyList();partial="";useDocument=false;question="";mode="General"}
    fun resetContent(){
        newChat();profilePanel=-1;authAction="login";unsaved=null;previousInput="";translationKey=fresh();draft="";transcript="";pages=emptyList();docOut=emptyList();current=0;docId=fresh()
        result=obj();voiceResult=obj();selection=emptyList();schools=emptyList();dialogue=emptyList()
        tasks=emptyList();planTitle="";planId=fresh();tts?.stop();page="main"
    }
    suspend fun forget()=withContext(NonCancellable){
        CallAlerts.disable(app)
        sourceFor.clear();friendLanguage="";messageTranslator.clear();calls.shutdown()
        id="";link=null;online=false;handle="";verifiedEmail="";peer=null;friendsTab="inbox";privateMode=false;photo=null;items=emptyList();profile=obj();prefs=obj()
        net.clear();chooseNetwork("ask");languageEngine.clear();openFiles=false;dictate=false;detected="";attachmentName="";autoAnswer=true;resetContent();caps=obj();answer="en";target="hi";source="auto";voiceFrom="auto";textFrom="auto";consent=null;avatar=""
        stage.value="auth"
        app.settings.edit{it.remove(account)}
        saveLock.lock()
        try{shelf.wipe();cacheFile().delete()}finally{saveLock.unlock()}
    }
    fun logout(all:Boolean)=work{
        if(all)call("logout?all=true","POST") else runCatching{call("logout","POST")}
        forget()
    }
    fun translate(kind:String){authorize{work("Translating…"){translateNow(kind)}}}
    suspend fun translateNow(kind:String){
        busy="Translating…"
        val input=if(kind=="voice")transcript else draft
        val to=target
        require(input.isNotBlank()){"Enter text to translate."}
        var from=if(source=="auto"&&kind=="voice"&&detected.isNotBlank())detected else source
        var provider="Google Translate"
        var route="Online"
        val output=if(live){
            check(policy=="yes"){"Allow online tools first."}
            val t=onlineTranslation(input,from,to)
            if(from=="auto")from=t.src
            t.text
        }else{
            if(from=="auto")from=detect(input).ifBlank{error("Choose the original language.")}
            route="On device"
            provider=when{canTranslate(from,to)->"NLLB 600M";fastPair(from,to)->"Google Translate";else->"Qwen"}
            convert(input,from,to)
        }
        detected=from
        val key=listOf(kind,from,to,input).joinToString("|")
        if(key!=previousInput){translationKey=fresh();previousInput=key}
        request=translationKey
        val r=obj("key" to request,"provider" to provider,"target" to to,"source" to from,"text" to input,"output" to output,"route" to "$route · $from → $to")
        if(kind=="voice"){
            voiceResult=r;dialogue=dialogue+"$from · $input\n$to · $output"
        }else result=r
        if(if(kind=="voice")prefs.str("voiceplay")!="off" else prefs.str("play")=="yes")speak(output,to)
        if(!privateMode)storeEntry(kind,input,request,to,r)
    }
    suspend fun storeEntry(kind:String,title:String,key:String,lang:String,data:JSONObject){
        val payload=obj("kind" to kind,"title" to title.take(120),"request_id" to key,"target" to lang,"data" to data)
        try{
            val row=call("entries","POST",payload)
            if(unsaved?.str("request_id")==key)unsaved=null
            run{
                val prev=items.find{it.str("request_id")==key}
                val now=obj("id" to row.str("id"),"request_id" to key,"kind" to kind,"data" to data,
                    "language" to lang,"title" to if(kind=="chat"&&prev!=null)prev.str("title") else title.take(120),
                    "favorite" to (prev?.optBoolean("favorite")?:false),"updated" to System.currentTimeMillis())
                items=listOf(now)+items.filterNot{it.str("request_id")==key}
                saveLocal()
            }
        }catch(e:IOException){
            if(e is Failure && e.status==401)throw e
            unsaved=payload
            notice="Activity not saved. Keep the app open and retry from History."
        }catch(e:IllegalStateException){
            unsaved=payload
            notice="Reconnect in Profile and retry saving in History."
        }
    }
    fun send(retry:Boolean=false){
        if(busy!=""||question.isBlank())return
        if(!useDocument&&clockAnswer(question)!=null)sendNow(retry) else authorize{sendNow(retry)}
    }
    private fun sendNow(retry:Boolean)=work("Answering…"){
        val q=question.trim()
        require(q.isNotEmpty()){"Enter a question."}
        request=thread;partial="";pending=q;retrying=retry
        val earlier=when{retry->turns.dropLast(2);editIndex>=0->turns.take(editIndex);else->turns}
        val localClock=!useDocument&&clockAnswer(q)!=null
        val input=prefs.str("input").ifBlank{"auto"}.let{if(it=="auto") (if(live||localClock)scriptGuess(q) else detect(q)).ifBlank{"en"} else it}
        if(autoAnswer)answer=languages.firstOrNull{Regex("(?i)\\b(?:in|into|using) "+Regex.escape(it.name)+"\\b").containsMatchIn(q)}?.tag?:input
        val sent=System.currentTimeMillis()
        val calendar=if(localClock)clockAnswer(q,answer) else null
        val calc=if(!useDocument&&answer=="en"&&!localClock)arithmetic(q) else null
        val refs=if(useDocument&&!live)passages(q) else JSONArray()
        val web=when{
            calendar!=null||calc!=null->null
            missingImage->error("This chat included a photo or scan. Reattach it before asking a follow-up.")
            live->{
                check(policy=="yes"){"Allow online tools before sending."}
                onlineReply(q,earlier)
            }
            else->null
        }
        val response=calendar?:calc?:web?.first?.text?:run{
            require(installed){"Offline chat is unavailable. Choose Online in chat settings."}
            require(images.isEmpty()){"Choose Online to analyze images."}
            (if(useDocument)readAll(q) else null)?:ask(q,earlier,refs,input)
        }
        currentCoroutineContext().ensureActive()
        val links=JSONArray(web?.second.orEmpty().map{obj("title" to it.title,"url" to it.url,"excerpt" to it.excerpt)})
        turns=earlier+listOf(obj("role" to "user","time" to sent,"content" to q,"attachment" to if(useDocument)attachmentName else ""),
            obj("time" to System.currentTimeMillis(),"role" to "assistant","content" to response,"language" to answer,"citations" to refs,
                "model" to (web?.first?.model?:if(calendar!=null)"Device clock" else if(calc!=null)"Calculator" else "Offline"),"links" to links))
        partial=response
        val range=mapOf("ta" to 0xB80..0xBFF,"hi" to 0x900..0x97F,"ne" to 0x900..0x97F,"mai" to 0x900..0x97F,"te" to 0xC00..0xC7F,"bn" to 0x980..0x9FF,"ja" to 0x3040..0x9FFF,"kn" to 0xC80..0xCFF,"ml" to 0xD00..0xD7F,"ur" to 0x600..0x6FF)[answer]
        if(range!=null && partial.count{it.isLetter()}>5 && partial.none{it.code in range})notice="The reply may be in another language. Choose an answer language or translate the answer."
        else if(prefs.str("play")=="yes")speak(partial,answer)
        editIndex=-1;partial="";question="";pending="";retrying=false
        if(!privateMode)storeEntry("chat",turns.first().str("content"),thread,answer,obj("mode" to mode,"requiresImage" to images.isNotEmpty(),"turns" to JSONArray(turns),"files" to JSONArray(if(useDocument)pages else emptyList()),"attachment" to if(useDocument)attachmentName else "","source" to source))
    }
    fun translateDocs(indices:List<Int>){authorize{translatePages(indices)}}
    private fun translatePages(indices:List<Int>)=work("Translating document…"){
        for((number,index) in indices.withIndex()){
            request=fresh();busy="Translating document…"
            current=index
            val output=if(live)onlineTranslation(pages[index],source,target).text else convert(pages[index],source,target)
            docOut=docOut.toMutableList().apply{set(index,output)}
        }
        if(!privateMode){
            val body=obj("source" to source,"pages" to JSONArray(pages.mapIndexed{i,s->obj("text" to s,"output" to docOut[i])}))
            storeEntry("document",attachmentName.ifBlank{pages.first()},docId,target,body)
        }
    }
    fun reopen(r:JSONObject,go:(Int)->Unit){
        if(busy.isNotEmpty())return
        val data=r.getJSONObject("data")
        page="main";val key=r.str("request_id")
        when(r.str("kind")){
            "chat"->{newChat();thread=key;turns=data.getJSONArray("turns").rows();answer=r.str("language");mode=data.str("mode")
                data.optJSONArray("files")?.let{arr->if(arr.length()>0){pages=List(arr.length()){arr.getString(it)};current=0;docOut=pages.map{""};useDocument=true;attachmentName=data.str("attachment");docId=fresh();source=data.str("source")}}
                missingImage=data.optBoolean("requiresImage")
                if(missingImage){useDocument=true;attachmentName="Reattach photo or scan"}
                go(1)}
            "text"->{source=data.str("source");target=r.str("language");draft=data.str("text");result=data;go(2)}
            "voice"->{voiceFrom=data.str("source");target=r.str("language");transcript=data.str("text");voiceResult=data;go(5);source=voiceFrom}
            "document"->{newChat();attachmentName=r.str("title");docs=true;docId=key;current=0;source=data.str("source");val list=data.getJSONArray("pages").rows()
                pages=list.map{it.str("text")};docOut=list.map{it.str("output")};if(docOut.any{it!=""})target=r.str("language");go(1);openFiles=true}
            "plan"->{planId=key;planTitle=r.str("title");days=data.getInt("days");tasks=data.getJSONArray("tasks").rows().map{it.str("task") to it.optBoolean("done")};page="plan"}
            "comparison"->{selection=data.getJSONArray("schools").rows();page="colleges"}
        }
    }
}
