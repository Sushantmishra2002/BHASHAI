package local.bhashai

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import org.json.JSONObject

import java.io.IOException

fun canCall(person:JSONObject)=person.optInt("following")==1&&person.optInt("follower")==1

class VoiceCalls(private val app:Application,private val scope:CoroutineScope){
    class Session(val link:Link,val name:String,val incoming:Boolean,var id:String=""){
        var waiting by mutableStateOf(incoming)
        var status by mutableStateOf(if(incoming)"Incoming voice call" else "Calling…")
        var started by mutableLongStateOf(0L)
        var microphoneOff by mutableStateOf(false)
        var loud by mutableStateOf(false)
        var connected=false
        var rtc by mutableStateOf<AudioPeer?>(null)
        var route:CallRoute?=null
        var job:Job?=null
        var timer:Job?=null
        var service=false
    }
    var active by mutableStateOf<Session?>(null)
        private set
    var feedback by mutableStateOf("")
    private var revision=0
    private suspend fun Link.request(path:String,body:JSONObject?=null)=withContext(Dispatchers.IO){
        JSONObject(String(bytes("calls/"+path,if(body==null)"GET" else "POST",body),Charsets.UTF_8))
    }
    suspend fun listen(link:Link){
        while(currentCoroutineContext().isActive){
            val current=active
            val version=revision
            if(current==null||current.waiting)try{
                val r=link.request("incoming")
                currentCoroutineContext().ensureActive()
                if(version==revision){
                    if(current!=null){
                        if(current.waiting&&current.id!=r.str("id"))finish(current,"Call ended",false)
                    }else if(r.str("state")=="ringing"&&r.str("id").isNotEmpty()){
                        val s=Session(link,r.str("username"),true,r.str("id"))
                        revision++;feedback="";active=s
                        s.timer=scope.launch{delay(r.optLong("remaining",42000).coerceIn(1,45000));if(s.waiting)finish(s,"Missed call from @"+s.name,false)}
                    }
                }
            }catch(e:CancellationException){throw e}
            catch(_:Exception){delay(3000)}
            delay(if(active?.waiting==true)1800 else 4800)
        }
    }
    fun dial(link:Link,person:JSONObject){
        if(active!=null)return
        val s=Session(link,person.str("username"),false)
        revision++;feedback="";active=s
        begin(s,person.str("id"))
    }
    fun answer(s:Session){
        if(active!==s||!s.waiting)return
        revision++;s.timer?.cancel();s.waiting=false;CallAlerts.clear(app)
        begin(s,null)
    }
    private fun begin(s:Session,peer:String?){
        s.status=if(peer==null)"Answering…" else "Calling…"
        s.job=scope.launch{
            try{
                s.service=true
                VoiceService.start(app){finish(s,"Call ended")}
                // Open the microphone before announcing an answer or sending an invitation.
                val audio=AudioPeer(app){state->scope.launch{connection(s,state)}}
                s.rtc=audio
                audio.open()
                ensureActive()
                if(peer!=null){
                    // A quick cancel while the invitation is in flight must retract the server invitation.
                    withContext(NonCancellable){
                        s.id=s.link.request("start",obj("peer" to peer)).getString("id")
                        if(active!==s)runCatching{s.link.request("end",obj("id" to s.id))}
                    }
                    ensureActive()
                    s.status="Ringing…"
                }else s.link.request("accept",obj("id" to s.id))
                runCall(s)
            }catch(e:CancellationException){if(e is TimeoutCancellationException)finish(s,"Connection timed out. Try again.") else throw e}
            catch(e:Failure){finish(s,e.message?:"Call unavailable.")}
            catch(_:IOException){finish(s,"Connection lost. Try calling again.")}
            catch(_:Exception){finish(s,"Couldn’t connect audio. Check microphone access and try another network.")}
            catch(_:LinkageError){finish(s,"Check Android System WebView and try again.")}
        }
    }
    private suspend fun runCall(s:Session){
        val payload=obj("id" to s.id)
        var remoteSet=false
        var lastOK=SystemClock.elapsedRealtime()
        var accepted=0L
        val started=lastOK
        while(active===s){
            val r=try{s.link.request("pulse",payload.put("connected",s.connected))}
            catch(e:Failure){throw e}
            catch(e:IOException){
                if(SystemClock.elapsedRealtime()-lastOK>20000)throw e
                delay(1200);continue
            }
            currentCoroutineContext().ensureActive()
            lastOK=SystemClock.elapsedRealtime()
            if(r.str("state")=="ended"){
                finish(s,if(s.started>0L)"Call ended" else if(accepted==0L)"No answer or call declined" else "Call ended",false)
                return
            }
            if(r.str("state")=="ringing"){
                if(lastOK-started>46000){finish(s,"No answer");return}
                delay(1300);continue
            }
            check(r.str("state")=="accepted")
            val remote=r.str("remote")
            if(accepted==0L){
                accepted=lastOK
                s.status="Connecting audio…"
                val route=CallRoute(app){scope.launch{finish(s,"Audio interrupted")}}
                s.route=route;route.open()
                if(!s.incoming)signal(s,checkNotNull(s.rtc).local(true))
            }
            if(!remoteSet&&remote.isNotBlank()){
                val audio=checkNotNull(s.rtc)
                audio.remote(remote,s.incoming)
                remoteSet=true
                if(s.incoming)signal(s,audio.local(false))
            }
            if(!s.connected&&s.started==0L&&lastOK-accepted>40000){
                finish(s,"Audio couldn’t connect. Try another Wi-Fi or mobile network.");return
            }
            delay(if(s.connected)3500 else 950)
        }
    }
    private suspend fun signal(s:Session,text:String){
        val r=s.link.request("signal",obj("id" to s.id,"sdp" to text))
        check(r.str("state")=="accepted")
    }
    private fun connection(s:Session,state:String){
        if(active!==s)return
        when(state){
            "connected"->{
                s.timer?.cancel();s.connected=true;s.status="Connected"
                if(s.started==0L)s.started=SystemClock.elapsedRealtime()
            }
            "disconnected"->{
                s.connected=false;s.status="Reconnecting…";s.timer?.cancel()
                s.timer=scope.launch{delay(12000);if(!s.connected)finish(s,"Voice connection lost.")}
            }
            "failed","closed"->
                finish(s,if(s.started==0L)"Audio unavailable. Check your microphone permission, Android System WebView and connection." else "Voice connection ended.")
            else->Unit
        }
    }
    fun mute(s:Session){if(active===s){s.microphoneOff=!s.microphoneOff;s.rtc?.mute(s.microphoneOff)}}
    fun speaker(s:Session){if(active===s&&runCatching{s.route?.loud(!s.loud)}.getOrNull()==true)s.loud=!s.loud}
    fun finish(s:Session,message:String="",notify:Boolean=true){
        if(active!==s)return
        revision++;active=null;feedback=message
        s.timer?.cancel();s.job?.cancel();CallAlerts.clear(app)
        runCatching{s.rtc?.dispose()};runCatching{s.route?.close()}
        if(s.service)runCatching{VoiceService.finish(app)}
        if(notify&&s.id.isNotBlank())scope.launch(NonCancellable){
            repeat(2){if(runCatching{s.link.request("end",obj("id" to s.id))}.isSuccess)return@launch;delay(500)}
        }
    }
    fun shutdown(){active?.let{finish(it)};feedback="";revision++}
}
