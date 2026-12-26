package local.bhashai

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.*
import android.media.*
import android.os.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import okhttp3.*
import org.json.JSONObject
import java.util.concurrent.TimeUnit

const val OPEN_CALL="local.bhashai.OPEN_CALL"
fun callTopic(topic:String)=topic.matches(Regex("ring-[a-f0-9]{64}"))
fun ringTime(r:JSONObject)=if(r.str("state")=="ringing"&&r.str("id").isNotBlank())
    r.optLong("remaining").coerceIn(0L,45000L) else 0L

/** No microphone access. Keeps a single opt-in call subscription after the activity closes. */
class CallAlerts:Service(){
    companion object {
        private const val LISTENING=40
        private const val RINGING=41
        @Volatile var visible=false
        private fun prefs(c:Context)=c.getSharedPreferences("call-alerts",0)
        // Keep the invitation dismissed even after process death before the network response.
        fun consume(c:Context,id:String){
            runCatching{if(id.isNotEmpty()&&!handled(c,id))prefs(c).edit().putString("handled",id).commit()}
        }
        fun handled(c:Context,id:String)=id.isNotBlank()&&prefs(c).getString("handled",null)==id
        fun enabled(c:Context,id:String)=id.isNotEmpty()&&prefs(c).getString("owner",null)==id
        fun clear(c:Context){runCatching{c.getSystemService(NotificationManager::class.java).cancel(RINGING)}}
        fun disable(c:Context){
            prefs(c).edit().remove("owner").apply()
            clear(c);c.stopService(Intent(c,CallAlerts::class.java))
        }
        fun enable(c:Context,id:String):Boolean{
            val nm=c.getSystemService(NotificationManager::class.java)
            if(id.isBlank()||!nm.areNotificationsEnabled()||nm.getNotificationChannel("ring")?.importance==0)return false
            prefs(c).edit().putString("owner",id).apply()
            return runCatching{c.startForegroundService(Intent(c,CallAlerts::class.java));true}.getOrElse{disable(c);false}
        }
    }
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private val nm by lazy{getSystemService(NotificationManager::class.java)}
    private val client=OkHttpClient.Builder().pingInterval(25,TimeUnit.SECONDS).build()
    private var job:Job?=null
    private var current=""
    private var pending=false
    private fun open()=PendingIntent.getActivity(this,41,Intent(this,MainActivity::class.java).setAction(OPEN_CALL)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE)
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        if(intent?.action=="off"){disable(this);return START_NOT_STICKY}
        nm.createNotificationChannel(NotificationChannel("availability","Call availability",NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel("ring","Incoming voice calls",NotificationManager.IMPORTANCE_HIGH).apply{
            enableVibration(true)
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build())
        })
        val stop=PendingIntent.getService(this,42,Intent(this,CallAlerts::class.java).setAction("off"),PendingIntent.FLAG_IMMUTABLE)
        val status=Notification.Builder(this,"availability").setSmallIcon(R.drawable.ic_voice_call)
            .setContentTitle("BHSHAI call alerts").setContentText("Listening for incoming calls").setOngoing(true)
            .setContentIntent(open()).addAction(Notification.Action.Builder(null,"Turn off",stop).build()).build()
        try{
            if(Build.VERSION.SDK_INT>=34)startForeground(LISTENING,status,ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(LISTENING,status)
        }catch(_:RuntimeException){stopSelf();return START_NOT_STICKY}
        if(job?.isActive!=true)job=scope.launch{
            val saved=runCatching{settings.data.first()[stringPreferencesKey("account")]?.let{JSONObject(Key.open(it))}}.getOrNull()
            if(saved==null||!enabled(this@CallAlerts,saved.str("id"))){stopSelf();return@launch}
            val link=Link().apply{token=saved.str("token")}
            var retry=1000L
            while(isActive){
                try{
                    val info=JSONObject(String(link.bytes("calls/listen")))
                    listen(link,info){retry=1000L}
                }catch(e:CancellationException){throw e}
                catch(e:Failure){if(e.status==401){stopSelf();return@launch}}
                catch(_:Exception){}
                delay(retry);retry=minOf(30000L,retry*2)
            }
        }
        return START_STICKY
    }
    private suspend fun listen(link:Link,info:JSONObject,joined:()->Unit){
        val topic=info.getString("topic")
        require(callTopic(topic))
        val channel="realtime:"+topic
        val endpoint=HOST.substringBefore("/functions/").replaceFirst("https://","wss://")+
            "/realtime/v1/websocket?vsn=1.0.0&apikey="+android.net.Uri.encode(info.getString("key"))
        val events=Channel<String>(Channel.CONFLATED)
        val socket=client.newWebSocket(Request.Builder().url(endpoint).build(),object:WebSocketListener(){
            override fun onOpen(webSocket:WebSocket,response:Response){
                webSocket.send(obj("topic" to channel,"event" to "phx_join","ref" to "1",
                    "payload" to obj("config" to obj("private" to false,"broadcast" to obj("self" to false)))).toString())
            }
            override fun onMessage(webSocket:WebSocket,text:String){
                val m=runCatching{JSONObject(text)}.getOrNull()?:return
                if(m.str("topic")!=channel)return
                when(m.str("event")){
                    "phx_reply"->if(m.optJSONObject("payload")?.str("status")=="ok")events.trySend("joined") else events.close()
                    "phx_close","phx_error"->events.close()
                    "broadcast"->events.trySend("check")
                }
            }
            override fun onFailure(webSocket:WebSocket,t:Throwable,response:Response?){events.close()}
            override fun onClosing(webSocket:WebSocket,code:Int,reason:String){events.close()}
        })
        try{
            var ref=1
            while(currentCoroutineContext().isActive){
                val event=withTimeoutOrNull(if(ref==1)12000L else if(pending)2500L else 22000L){events.receiveCatching()}
                if(event?.isClosed==true)return
                if(event==null&&ref==1)return
                if(event!=null||pending){
                    if(event?.getOrNull()=="joined")joined()
                    val sent=SystemClock.elapsedRealtime()
                    val r=JSONObject(String(link.bytes("calls/incoming")))
                    r.put("remaining",ringTime(r)-(SystemClock.elapsedRealtime()-sent))
                    currentCoroutineContext().ensureActive()
                    withContext(Dispatchers.Main){update(r)}
                }
                if(!socket.send(obj("topic" to "phoenix","event" to "heartbeat","ref" to (++ref).toString(),"payload" to obj()).toString()))return
            }
        }finally{socket.cancel();events.close()}
    }
    internal fun update(r:JSONObject){
        val remaining=if(handled(this,r.str("id")))0L else ringTime(r)
        pending=remaining>0L
        if(!pending||visible){current="";clear(this);return}
        if(current==r.str("id"))return
        val n=Notification.Builder(this,"ring").setSmallIcon(R.drawable.ic_voice_call)
            .setContentTitle("Incoming BHSHAI call").setContentText("@"+r.str("username")+" is calling. Tap to answer.")
            .setCategory(Notification.CATEGORY_CALL).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(open()).setAutoCancel(true).setTimeoutAfter(remaining).build()
        n.flags=n.flags or Notification.FLAG_INSISTENT
        nm.notify(RINGING,n);current=r.str("id")
    }
    override fun onDestroy(){
        scope.cancel();clear(this);super.onDestroy()
    }
}

@Composable fun Model.CallAlertSetting(){
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    var on by remember(id){mutableStateOf(CallAlerts.enabled(app,id))}
    var denied by remember{mutableStateOf(false)}
    DisposableEffect(lifecycle,id){
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_RESUME)on=CallAlerts.enabled(app,id)}
        lifecycle.addObserver(observer)
        onDispose{lifecycle.removeObserver(observer)}
    }
    fun enable(){
        on=CallAlerts.enable(app,id)
        denied=!on
    }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){ok->
        if(ok)enable() else denied=true
    }
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f)){
            Text("Incoming call alerts")
            Note("Ring when the app is closed. Keeps a small status notification visible and uses battery.")
        }
        Switch(on,{want->
            if(!want){CallAlerts.disable(app);on=false;denied=false}
            else if(Build.VERSION.SDK_INT>=33)permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else enable()
        })
    }
    if(denied)TextButton({app.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,app.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}){
        Text("Allow calls in Android notification settings")
    }
}
