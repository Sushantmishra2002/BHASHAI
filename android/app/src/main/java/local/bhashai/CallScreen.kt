package local.bhashai

import android.Manifest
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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

@Composable fun Model.CallOverlay(){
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
        val mic=rememberLauncherForActivityResult(RequestPermission()){ok->
            if(ok&&session===link)calls.answer(s)
            else calls.finish(s,"Microphone permission is needed to answer.")
        }
        var foreground by remember{mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))}
        DisposableEffect(lifecycle){
            val observer=LifecycleEventObserver{_,_->foreground=lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)}
            lifecycle.addObserver(observer)
            onDispose{lifecycle.removeObserver(observer)}
        }
        if(s.waiting&&foreground)DisposableEffect(s){
            val ring=runCatching{
                if(app.getSystemService(AudioManager::class.java).ringerMode!=AudioManager.RINGER_MODE_NORMAL||recording)null
                else RingtoneManager.getRingtone(app,RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))?.apply{
                    audioAttributes=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build()
                    isLooping=true;play()
                }
            }.getOrNull()
            onDispose{runCatching{ring?.stop()}}
        }
        Dialog(onDismissRequest={},properties=DialogProperties(dismissOnBackPress=false,dismissOnClickOutside=false)){
            Surface(shape=RoundedCornerShape(30.dp),color=MaterialTheme.colorScheme.surface){
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(22.dp),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(14.dp)){
                    s.rtc?.view?.let{web->
                        key(web){androidx.compose.ui.viewinterop.AndroidView(factory={
                            (web.parent as? android.view.ViewGroup)?.removeView(web)
                            web
                        },modifier=Modifier.size(1.dp))}
                    }
                    Note("BHSHAI   •   Voice call")
                    Box(Modifier.size(86.dp).background(actionBrush,CircleShape),contentAlignment=Alignment.Center){
                        Text(s.name.take(1).uppercase(),color=Color.White,fontWeight=FontWeight.Bold,fontSize=33.sp)
                    }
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
                    }else Note("Direct audio between mutual friends. Both phones need internet access. Your network address may be visible to your friend.")
                    if(s.waiting){
                        if(recording)Note("Stop voice recording before answering.")
                        Button({mic.launch(Manifest.permission.RECORD_AUDIO)},Modifier.fillMaxWidth().heightIn(min=50.dp),enabled=!recording){
                            Icon(painterResource(R.drawable.ic_voice_call),null)
                            Text("  Answer")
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
