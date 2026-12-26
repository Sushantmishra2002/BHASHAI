package local.bhashai

import android.app.Application
import android.media.*
import android.media.audiofx.AcousticEchoCanceler
import android.os.SystemClock
import android.util.Base64
import kotlinx.coroutines.*
import okhttp3.*
import org.json.JSONObject
import java.nio.ByteBuffer
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Native mono audio. A fresh call key is supplied to the two accepted sessions over HTTPS. */
internal object VoiceFrames {
    const val rate=16000
    const val samples=1920 // 120 ms per packet
    fun encode(sample:Short):Byte{
        val v=sample.toInt()
        val magnitude=minOf(kotlin.math.abs(v),32635)+132
        val exp=24-Integer.numberOfLeadingZeros(magnitude)
        return ((if(v<0)128 else 0) or (exp shl 4) or ((magnitude shr (exp+3)) and 15)).inv().toByte()
    }
    fun decode(code:Byte):Short{
        val u=code.toInt().inv() and 255
        val v=(((u and 15)*8+132) shl ((u shr 4) and 7))-132
        return (if(u and 128!=0)-v else v).toShort()
    }
    fun seal(key:SecretKeySpec,caller:Boolean,seq:Int,data:ShortArray,muted:Boolean):ByteArray{
        val frame=ByteBuffer.allocate(samples+5).put(if(caller)1.toByte() else 0.toByte()).putInt(seq)
        for(x in data)frame.put(if(muted)0xff.toByte() else encode(x))
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key)
        return cipher.iv+cipher.doFinal(frame.array())
    }
    fun open(key:SecretKeySpec,caller:Boolean,last:Int,data:ByteArray):Pair<Int,ShortArray>?{
        if(data.size!=samples+33)return null
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,data,0,12))
        val frame=ByteBuffer.wrap(cipher.doFinal(data,12,data.size-12))
        if((frame.get().toInt()==1)==caller)return null
        val seq=frame.int
        if(seq<=last)return null
        return seq to ShortArray(samples){decode(frame.get())}
    }
}

open class AudioPeer(private val app:Application,private val changed:(String)->Unit){
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    @Volatile private var closed=false
    @Volatile private var muted=false
    @Volatile private var joined=false
    @Volatile private var received=0L
    private var recorder:AudioRecord?=null
    private var output:AudioTrack?=null
    private var effect:AcousticEchoCanceler?=null
    private var socket:WebSocket?=null
    private val queue=ArrayBlockingQueue<ShortArray>(3)
    private val rate=VoiceFrames.rate
    private val bytes=VoiceFrames.samples*2
    private fun failure(){if(!closed)changed("failed")}
    // Audio drivers may block while switching away from the ring stream. Serialize device
    // setup with release on worker threads, even if the user hangs up during setup.
    private val devices=Any()
    open suspend fun open()=withContext(Dispatchers.IO){
        synchronized(devices){check(!closed);openDevices()}
    }
    @Suppress("MissingPermission")
    private fun openDevices(){
        val format=AudioFormat.ENCODING_PCM_16BIT
        val size=maxOf(bytes*2,AudioRecord.getMinBufferSize(rate,AudioFormat.CHANNEL_IN_MONO,format))
        for(src in listOf(MediaRecorder.AudioSource.VOICE_COMMUNICATION,MediaRecorder.AudioSource.MIC)){
            val r=runCatching{AudioRecord(src,rate,AudioFormat.CHANNEL_IN_MONO,format,size)}.getOrNull()?:continue
            if(r.state==AudioRecord.STATE_INITIALIZED){recorder=r;break}
            runCatching{r.release()}
        }
        val r=checkNotNull(recorder)
        effect=runCatching{AcousticEchoCanceler.create(r.audioSessionId)?.apply{enabled=true}}.getOrNull()
        output=AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(format).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(bytes*2,AudioTrack.getMinBufferSize(rate,AudioFormat.CHANNEL_OUT_MONO,format)))
            .setTransferMode(AudioTrack.MODE_STREAM).build()
        check(output?.state==AudioTrack.STATE_INITIALIZED)
    }
    suspend fun startAudio(id:String,caller:Boolean,params:JSONObject)=withContext(Dispatchers.IO){
        synchronized(devices){check(!closed);connect(id,caller,params)}
    }
    open fun connect(id:String,caller:Boolean,params:JSONObject){
        val key=SecretKeySpec(Base64.decode(params.getString("secret"),Base64.NO_WRAP),"AES")
        val topic="realtime:voice-"+id
        val uri=HOST.substringBefore("/functions/").replaceFirst("https://","wss://")+
            "/realtime/v1/websocket?vsn=1.0.0&apikey="+android.net.Uri.encode(params.getString("key"))
        val out=checkNotNull(output)
        val input=checkNotNull(recorder)
        // Do not capture any audio while waiting for the other person to answer.
        check(!closed)
        input.startRecording()
        check(input.recordingState==AudioRecord.RECORDSTATE_RECORDING)
        out.play()
        val start=SystemClock.elapsedRealtime()
        socket=wire.newWebSocket(Request.Builder().url(uri).build(),object:WebSocketListener(){
            var last=0
            override fun onOpen(ws:WebSocket,response:Response){
                ws.send(obj("topic" to topic,"event" to "phx_join","ref" to "1","payload" to obj(
                    "config" to obj("private" to false,"broadcast" to obj("self" to false,"ack" to false)))).toString())
            }
            override fun onMessage(ws:WebSocket,text:String){
                if(closed||text.length>4400)return
                val m=runCatching{JSONObject(text)}.getOrNull()?:return
                if(m.str("topic")!=topic)return
                val p=m.optJSONObject("payload")?:return
                when(m.str("event")){
                    "phx_reply"->if(p.str("status")=="ok")joined=true else failure()
                    "phx_error","phx_close"->failure()
                    "broadcast"->{
                        if(p.str("event")!="audio")return
                        val packet=p.optJSONObject("payload")?.str("frame")?:return
                        val frame=runCatching{VoiceFrames.open(key,caller,last,Base64.decode(packet,Base64.NO_WRAP))}.getOrNull()?:return
                        last=frame.first
                        val first=received==0L
                        received=SystemClock.elapsedRealtime()
                        if(!queue.offer(frame.second)){queue.poll();queue.offer(frame.second)}
                        if(first)changed("connected")
                    }
                }
            }
            override fun onClosing(ws:WebSocket,code:Int,reason:String)=failure()
            override fun onFailure(ws:WebSocket,t:Throwable,response:Response?)=failure()
        })
        val ws=checkNotNull(socket)
        worker{
            var seq=0
            val samples=ShortArray(VoiceFrames.samples)
            while(!closed){
                var offset=0
                while(offset<samples.size&&!closed){
                    val n=input.read(samples,offset,samples.size-offset)
                    check(n>0);offset+=n
                }
                if(closed||!joined||ws.queueSize()>12000L)continue
                val frame=Base64.encodeToString(VoiceFrames.seal(key,caller,++seq,samples,muted),Base64.NO_WRAP)
                check(ws.send(obj("topic" to topic,"event" to "broadcast","ref" to (seq+1).toString(),
                    "payload" to obj("type" to "broadcast","event" to "audio","payload" to obj("frame" to frame))).toString()))
            }
        }
        worker{
            while(!closed){
                val data=queue.poll(400,TimeUnit.MILLISECONDS)?:continue
                var offset=0
                while(!closed&&offset<data.size){
                    val n=out.write(data,offset,data.size-offset)
                    check(n>0);offset+=n
                }
            }
        }
        scope.launch{
            var n=0
            while(isActive){
                delay(1000)
                val now=SystemClock.elapsedRealtime()
                if((received==0L&&now-start>25000L)||(received!=0L&&now-received>12000L)){failure();break}
                if(++n%15==0)ws.send(obj("topic" to "phoenix","event" to "heartbeat","ref" to "h$n","payload" to obj()).toString())
            }
        }
    }
    private fun worker(block:()->Unit){scope.launch{try{block()}catch(_:Exception){failure()}}}
    fun mute(value:Boolean){muted=value}
    fun dispose(){
        closed=true;scope.cancel()
        Thread{
            synchronized(devices){
                socket?.cancel();queue.clear()
                val input=recorder;val out=output;val aec=effect
                runCatching{input?.stop()};runCatching{out?.stop()}
                runCatching{aec?.release()};runCatching{input?.release()};runCatching{out?.release()}
            }
        }.start()
    }
    companion object {
        private val wire=OkHttpClient.Builder().pingInterval(15,TimeUnit.SECONDS).connectTimeout(12,TimeUnit.SECONDS).build()
    }
}
