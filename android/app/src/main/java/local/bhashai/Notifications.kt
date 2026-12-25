package local.bhashai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date

fun notificationText(kind:String)=when(kind){
    "missed"->"Missed voice call"
    "follow"->"Started following you"
    else->"Sent you a message"
}

@Composable fun Model.NotificationBell(){
    var count by remember(id){mutableIntStateOf(0)}
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle,id,link){
        if(guest||link==null)return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED){
            while(isActive){
                try{count=call("notifications?count=1").optInt("unread")}
                catch(e:CancellationException){throw e}
                catch(_:Exception){}
                delay(15000)
            }
        }
    }
    Box(Modifier.padding(end=8.dp)){
        IconButton({page="notifications"},Modifier.size(44.dp).background(MaterialTheme.colorScheme.surface,CircleShape)){
            Icon(Icons.Default.Notifications,"Notifications, "+count+" unread",tint=MaterialTheme.colorScheme.primary)
        }
        if(count>0)Badge(Modifier.align(Alignment.TopEnd)){Text(if(count>99)"99+" else count.toString())}
    }
}

@Composable fun Model.Notifications(go:(Int)->Unit){
    var items by remember(id){mutableStateOf<List<JSONObject>>(emptyList())}
    var error by remember{mutableStateOf("")}
    var loaded by remember{mutableStateOf(false)}
    var refresh by remember{mutableIntStateOf(0)}
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(id,lifecycle,refresh){
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED){
            while(isActive){
                try{
                    items=call("notifications").getJSONArray("items").rows()
                    error=""
                }catch(e:CancellationException){throw e}
                catch(_:Exception){error="Unable to refresh notifications."}
                loaded=true
                delay(12000)
            }
        }
    }
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f)){Title("Notifications");Note("Messages, missed calls and new followers")}
        IconButton({refresh++}){Icon(Icons.Default.Refresh,"Refresh")}
    }
    CallAlertSetting()
    if(error.isNotEmpty())Note(error)
    if(items.isEmpty()&&error.isEmpty())Note(if(loaded)"You’re all caught up." else "Loading…")
    if(items.any{!it.optBoolean("read")}){
        TextButton({
            val upto=items.first().getLong("seq")
            work{call("notifications/read","POST",obj("through" to upto));refresh++}
        },enabled=busy.isEmpty()){Text("Mark all as read")}
    }
    for(item in items){
        val kind=item.str("kind")
        val unread=!item.optBoolean("read")
        val peerId=item.str("peer")
        Surface(onClick={
            work{
                call("notifications/read","POST",obj("seq" to item.getLong("seq")))
                if(kind=="follow"){peer=null;friendsTab="followers"}
                else peer=obj("id" to peerId,"username" to item.str("username"))
                busy=""
                go(6)
            }
        },enabled=busy.isEmpty(),shape=MaterialTheme.shapes.large,
          color=if(unread)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface){
            Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                Icon(when(kind){"follow"->Icons.Default.Person;"missed"->Icons.Default.Call;else->Icons.Default.Email},null,
                    tint=if(kind=="missed")MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)){
                    Text("@"+item.str("username"),fontWeight=FontWeight.Bold)
                    Text(notificationText(kind),fontSize=14.sp)
                    Note(DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(item.getLong("sent"))))
                }
                if(unread)Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.primary,CircleShape))
            }
        }
    }
}
