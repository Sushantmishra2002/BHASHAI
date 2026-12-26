package local.bhashai

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.flow.first
import android.media.*
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.Locale

@Composable fun Model.CallButton(person:JSONObject,allowed:Boolean,loaded:Boolean){
    val session=link
    val mic=rememberLauncherForActivityResult(RequestPermission()){ok->
        if(!ok)calls.feedback="Allow microphone access in Android settings to call."
        else if(session!=null&&session===link&&allowed)calls.dial(session,person)
    }
    FilledIconButton(onClick={mic.launch(Manifest.permission.RECORD_AUDIO)},enabled=allowed&&calls.active==null&&session!=null&&!recording){
        Icon(painterResource(R.drawable.ic_voice_call),if(loaded&&!allowed)"Calls require mutual follows" else "Voice call")
    }
}

@Composable fun Model.CallOverlay(calls:VoiceCalls=this.calls){
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val session=link?:return
    LaunchedEffect(session,lifecycle){
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED){
            if(CallAlerts.enabled(app,id))CallAlerts.enable(app,id)
            calls.listen(session)
        }
    }
    val s=calls.active
    if(s==null){
        if(calls.feedback.isNotEmpty())AlertDialog(onDismissRequest={calls.feedback=""},title={Text("Voice call")},
            text={Text(calls.feedback)},confirmButton={TextButton({calls.feedback=""}){Text("OK")}})
        return
    }
    key(s){
        // Only the active invitation can use a permission result, including after rotation.
        var answering by rememberSaveable(s.id){mutableStateOf(false)}
        var granted by rememberSaveable(s.id){mutableStateOf(false)}
        val mic=rememberLauncherForActivityResult(RequestPermission()){ok->
            if(ok&&session===link&&answering)granted=true
            else calls.finish(s,"Microphone permission is needed to answer.")
        }
        val lifecycleState by lifecycle.currentStateFlow.collectAsState()
        if(s.waiting&&!answering&&!recording&&lifecycleState.isAtLeast(Lifecycle.State.STARTED)){
            IncomingTone(app)
        }
        LaunchedEffect(granted){
            if(!granted)return@LaunchedEffect
            lifecycle.currentStateFlow.first{it.isAtLeast(Lifecycle.State.RESUMED)}
            if(session===link&&!recording)calls.answer(s)
            else calls.finish(s,"Cannot answer while the microphone is in use.")
        }
        BackHandler{}
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha=.48f))
            .clickable(remember{MutableInteractionSource()},indication=null){}
            .safeDrawingPadding().padding(20.dp),contentAlignment=Alignment.Center){
            Surface(modifier=Modifier.widthIn(max=400.dp),shape=RoundedCornerShape(30.dp),color=MaterialTheme.colorScheme.surface){
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(22.dp),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(14.dp)){
                    Note("BHSHAI   •   Voice call")
                    FriendAvatar(s.person,86)
                    Title("@"+s.name)
                    Text(s.status,color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.SemiBold)
                    if(s.started>0){
                        var seconds by remember{mutableLongStateOf(0L)}
                        LaunchedEffect(s.started){while(true){seconds=(SystemClock.elapsedRealtime()-s.started)/1000;delay(1000)}}
                        Text(String.format(Locale.ROOT,"%02d:%02d",seconds/60,seconds%60),fontSize=22.sp)
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            FilterChip(s.microphoneOff,{calls.mute(s)},{Text(if(s.microphoneOff)"Unmute" else "Mute")})
                            FilterChip(s.loud,{calls.speaker(s)},{Text("Speaker")})
                        }
                    }else Note("Encrypted audio via Supabase. Only people who follow each other can call.")
                    if(s.waiting){
                        if(recording)Note("Stop voice recording before answering.")
                        Button({
                            if(!answering&&s.waiting){
                                answering=true
                                try{mic.launch(Manifest.permission.RECORD_AUDIO)}
                                catch(_:RuntimeException){calls.finish(s,"Could not request microphone permission.")}
                            }
                        },Modifier.fillMaxWidth().heightIn(min=50.dp),enabled=!recording&&!answering){
                            Icon(painterResource(R.drawable.ic_voice_call),null)
                            Text(if(answering)"  Answering…" else "  Answer")
                        }
                    }
                    Button({calls.finish(s)},Modifier.fillMaxWidth().heightIn(min=50.dp),
                        colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFB42337),contentColor=Color.White)){
                        Text(if(s.waiting)"Decline" else "End call")
                    }
                }
            }
        }
    }
}

// Keep short ring pulses on the ring stream. Dispose before opening the capture device.
// No looping system media player or second Android window survives the answer action.
@Composable private fun IncomingTone(app:android.app.Application){
    val tone=remember{mutableStateOf<ToneGenerator?>(null)}
    DisposableEffect(Unit){
        onDispose{
            val t=tone.value
            runCatching{t?.stopTone()}
            runCatching{t?.release()}
        }
    }
    LaunchedEffect(Unit){
        val manager=app.getSystemService(AudioManager::class.java)
        while(true){
            runCatching{
                if(manager.ringerMode==AudioManager.RINGER_MODE_NORMAL){
                    val t=tone.value?:ToneGenerator(AudioManager.STREAM_RING,70).also{tone.value=it}
                    t.startTone(ToneGenerator.TONE_SUP_RINGTONE,900)
                }
            }
            delay(2600)
        }
    }
}
