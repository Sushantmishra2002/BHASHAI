package local.bhashai

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.media.*

/** Only started from a visible call/answer action with RECORD_AUDIO granted. */
class VoiceService:Service(){
    companion object {
        var hangup:(()->Unit)?=null
        fun start(app:Application,stop:()->Unit){
            hangup=stop
            // A visible activity starts this service. A fast cancel can arrive before onStartCommand.
            try{app.startService(Intent(app,VoiceService::class.java))}
            catch(e:RuntimeException){hangup=null;throw e}
        }
        fun finish(app:Application){
            hangup=null
            app.stopService(Intent(app,VoiceService::class.java))
        }
    }
    private var owner:(()->Unit)?=null
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        if(intent?.action=="end"||hangup==null){hangup?.invoke();stopSelf();return START_NOT_STICKY}
        owner=hangup
        try{
            val manager=getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel("voice","Voice calls",NotificationManager.IMPORTANCE_LOW))
            val opts=PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            val open=PendingIntent.getActivity(this,5,Intent(this,MainActivity::class.java).setAction(OPEN_CALL).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),opts)
            val stop=PendingIntent.getService(this,6,Intent(this,VoiceService::class.java).setAction("end"),opts)
            val n=Notification.Builder(this,"voice").setSmallIcon(R.drawable.ic_voice_call)
                .setCategory(Notification.CATEGORY_CALL).setContentTitle("BHSHAI voice call")
                .setContentText("Tap to return to the call").setOngoing(true).setContentIntent(open)
                .addAction(Notification.Action.Builder(null,"End call",stop).build()).build()
            if(Build.VERSION.SDK_INT>=30)startForeground(33,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            else startForeground(33,n)
        }catch(_:RuntimeException){
            // A rejected background service must not tear down an on-screen conversation.
            owner=null
            if(!CallAlerts.visible)hangup?.invoke()
            stopSelf()
        }
        return START_NOT_STICKY
    }
    override fun onDestroy(){if(owner===hangup)owner?.invoke();super.onDestroy()}
}

@Suppress("DEPRECATION")
class CallRoute(app:Application,private val interrupt:()->Unit) {
    private val audio=app.getSystemService(AudioManager::class.java)
    private val previous=audio.mode
    private val speaker=audio.isSpeakerphoneOn
    private val focus=AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setOnAudioFocusChangeListener{if(it==AudioManager.AUDIOFOCUS_LOSS)interrupt()}.build()
    fun open(){
        audio.requestAudioFocus(focus)
        audio.mode=AudioManager.MODE_IN_COMMUNICATION
        loud(false)
    }
    fun loud(on:Boolean):Boolean {
        if(Build.VERSION.SDK_INT>=31){
            if(!on){audio.clearCommunicationDevice();return true}
            val device=audio.availableCommunicationDevices.firstOrNull{it.type==AudioDeviceInfo.TYPE_BUILTIN_SPEAKER}
            return device!=null&&audio.setCommunicationDevice(device)
        }
        audio.isSpeakerphoneOn=on
        return true
    }
    fun close(){
        if(Build.VERSION.SDK_INT>=31)audio.clearCommunicationDevice() else audio.isSpeakerphoneOn=speaker
        audio.mode=previous
        audio.abandonAudioFocusRequest(focus)
    }
}
