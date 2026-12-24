package local.bhashai

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.*
import kotlin.math.abs

fun wavFile(pcm:ByteArray):ByteArray{
    val b=ByteBuffer.allocate(44+pcm.size).order(ByteOrder.LITTLE_ENDIAN)
    b.put("RIFF".toByteArray()).putInt(pcm.size+36).put("WAVEfmt ".toByteArray())
    b.putInt(16).putShort(1).putShort(1).putInt(16000).putInt(32000).putShort(2).putShort(16)
    return b.put("data".toByteArray()).putInt(pcm.size).put(pcm).array()
}

// No recording file is created. Release the microphone before network I/O.
class VoiceCapture {
    @Volatile var stopped=false
    @Volatile var discarded=false
    @Volatile var pause=false
    fun stop(discard:Boolean){
        if(discard)discarded=true
        stopped=true
    }
    @android.annotation.SuppressLint("MissingPermission")
    suspend fun capture(onLevel:(Float)->Unit):ByteArray?=withContext(Dispatchers.IO){
        val size=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT)
        check(size>0){"Use Android speech on this phone."}
        val rec=AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,maxOf(6400,size*2))
        val out=ByteArrayOutputStream()
        val frame=ShortArray(1600)
        val data=ByteBuffer.allocate(3200).order(ByteOrder.LITTLE_ENDIAN)
        var voiced=0
        var quiet=0
        try{
            check(rec.state==AudioRecord.STATE_INITIALIZED){"Audio input is unavailable."}
            rec.startRecording()
            check(rec.recordingState==AudioRecord.RECORDSTATE_RECORDING){"Could not start microphone."}
            while(!stopped&&out.size()<16000*2*60){
                ensureActive()
                val n=rec.read(frame,0,frame.size)
                check(n>0){"Recording interrupted. Please try again."}
                if(pause)continue
                data.clear()
                var energy=0L
                for(i in 0 until n){energy+=abs(frame[i].toInt());data.putShort(frame[i])}
                val avg=energy/n
                onLevel((avg/2500f).coerceIn(.02f,1f))
                if(avg>175){voiced++;quiet=0}else quiet++
                out.write(data.array(),0,n*2)
                if(voiced>=3&&quiet>=14)break
                if(voiced==0&&quiet>90)break
            }
        }finally{
            runCatching{rec.stop()}
            rec.release()
        }
        if(discarded)return@withContext null
        check(voiced>0&&out.size()>=6400){"No clear speech detected. Move closer to the microphone."}
        wavFile(out.toByteArray())
    }
}
