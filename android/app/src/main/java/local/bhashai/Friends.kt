package local.bhashai

import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import org.json.*
import java.net.URLEncoder
import java.text.DateFormat
import java.util.Date

private fun JSONObject.followsMe()=optInt("follower")==1
private fun JSONObject.following()=optInt("following")==1
fun mergeThread(old:List<JSONObject>,incoming:List<JSONObject>)=(old+incoming).distinctBy{it.getLong("seq")}.sortedBy{it.getLong("seq")}
private fun stamp(o:JSONObject)=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(o.getLong("sent")))
private val imageSlots=Semaphore(4)
internal fun avatarPath(person:JSONObject):String?{
    val uid=person.str("id")
    val version=person.str("photo")
    if(!listOf(uid,version).all{it.matches(Regex("[a-f0-9-]{36}"))})return null
    return "friends/photo?peer="+uid+"&v="+version
}
@Composable fun Model.FriendAvatar(person:JSONObject,size:Int=44){
    val client=link
    val path=avatarPath(person)
    var photo by remember(client,path){mutableStateOf<android.graphics.Bitmap?>(null)}
    LaunchedEffect(client,path){
        if(client==null||path==null)return@LaunchedEffect
        try{
            photo=withContext(Dispatchers.IO){imageSlots.withPermit{
                val bytes=client.bytes(path)
                val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
                if(bounds.outWidth !in 1..4096||bounds.outHeight !in 1..4096)return@withPermit null
                val opts=BitmapFactory.Options().apply{
                    while(maxOf(bounds.outWidth,bounds.outHeight)/inSampleSize.coerceAtLeast(1)>384)inSampleSize=inSampleSize.coerceAtLeast(1)*2
                }
                BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
            }}
        }catch(e:CancellationException){throw e}catch(_:Exception){}
    }
    Box(Modifier.size(size.dp).clip(CircleShape).background(actionBrush),contentAlignment=Alignment.Center){
        val b=photo
        if(b!=null)Image(b.asImageBitmap(),"Profile photo of @"+person.str("username"),Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
        else Text(person.str("username").take(1).uppercase(),color=Color.White,fontWeight=FontWeight.Bold,fontSize=(size*.42f).sp)
    }
}
@Composable private fun Model.Identity(person:JSONObject,detail:String){
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        FriendAvatar(person)
        Column(Modifier.weight(1f)){
            Text("@"+person.str("username"),fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
            Text(detail,maxLines=1,overflow=TextOverflow.Ellipsis,fontSize=14.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if(person.optInt("unread")>0)Badge(containerColor=forest,contentColor=Color.White){Text(person.optInt("unread").toString())}
    }
}
@Composable fun Model.Friends(){
    val current=peer
    if(current!=null){key(current.str("id")){Direct(current)};return}
    var term by remember{mutableStateOf("")}
    Body{
        Row(verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){Title("Friends");Note("Your username is @"+handle)}
            Icon(painterResource(R.drawable.ic_friends),null,Modifier.size(35.dp),tint=MaterialTheme.colorScheme.primary)
        }
        FriendLanguage()
        Field("Search by username",term){
            term=it.trim().removePrefix("@").take(32)
            friendsTab=if(term.isEmpty())"inbox" else "search"
        }
        listOf(listOf("inbox" to "Messages","search" to "Add friends"),listOf("followers" to "Followers","following" to "Following")).forEach{pair->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                pair.forEach{(k,label)->
                    FilterChip(friendsTab==k,{friendsTab=k;if(k!="search")term=""},{Text(label,fontWeight=FontWeight.SemiBold)},
                        modifier=Modifier.weight(1f).heightIn(min=42.dp))
                }
            }
        }
        if(friendsTab=="search")Note("Enter a username, then tap Follow. Follow each other to start voice calls.")
        key(friendsTab){NetworkList(friendsTab,term){peer=it}}
    }
}

@Composable fun Model.NetworkList(kind:String,term:String,open:(JSONObject)->Unit){
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val query=if(kind=="search")term.lowercase() else ""
    val inbox=kind=="inbox"
    var people by remember(kind,query){mutableStateOf<List<JSONObject>?>(null)}
    var offset by remember(kind,query){mutableIntStateOf(0)}
    var more by remember(kind,query){mutableStateOf(false)}
    var revision by remember{mutableIntStateOf(0)}
    var issue by remember{mutableStateOf("")}
    var confirm by remember{mutableStateOf<JSONObject?>(null)}
    if(kind=="search"&&(query.length<2||query.contains("..")||!query.matches(Regex("[a-z0-9_.-]+")))){Note("Type at least two username characters.");return}
    fun change(user:JSONObject,op:String,remove:Boolean=false){
        work("Updating…"){
            call("friends/"+op+"?peer="+user.str("id"),if(remove)"DELETE" else "PUT")
            revision++
        }
    }
    LaunchedEffect(kind,query,revision,lifecycle,offset){
        issue=""
        if(id.isBlank()||guest||link==null)return@LaunchedEffect
        if(kind=="search")delay(350)
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED){
            do{
                try{
                    val path=if(inbox)"inbox?offset="+offset else "people?kind="+kind+"&q="+URLEncoder.encode(query,"UTF-8")+"&offset="+offset
                    val r=call("friends/"+path)
                    ensureActive()
                    people=r.getJSONArray("items").rows();more=r.optBoolean("more");issue=""
                }catch(e:CancellationException){throw e}
                catch(e:Failure){if(e.status==401){forget();return@repeatOnLifecycle};issue=e.message.orEmpty()}
                catch(_:Exception){issue="Couldn’t refresh. Check your connection."}
                if(inbox)delay(5500)
            }while(inbox&&isActive)
        }
    }
    if(issue!=""){Note(issue);Act("Retry"){revision++}}
    else if(people==null)Note("Loading…")
    else if(people.isNullOrEmpty()){
        if(inbox)Panel{
            Text("Start a conversation",fontWeight=FontWeight.Bold)
            Note("Find someone by username. You can message your followers and reply to people you follow.")
            Act("Add friends",true){friendsTab="search"}
        }else Note(when(kind){"followers"->"No followers yet.";"following"->"You’re not following anyone yet.";"blocked"->"No blocked accounts.";else->"No matching usernames."})
    }
    people.orEmpty().forEach{p->
        key(p.str("id")){
            val mutual=p.followsMe()&&p.following()
            val label=when{
                inbox->(if(p.str("sender")==id)"You · " else "")+p.str("body")
                mutual->"Following each other"
                p.followsMe()->"Follows you"
                p.following()->"Following"
                kind=="blocked"->"Blocked"
                else->"Member"
            }
            Panel{
                if(inbox){
                    Column(Modifier.fillMaxWidth().clickable{open(p)}){FriendText(p,true){body->Identity(p,if(p.str("sender")==id)"You · "+body else body)};Text(stamp(p),fontSize=12.sp,modifier=Modifier.align(Alignment.End))}
                }else{
                    Identity(p,label)
                    if(kind=="blocked")Act("Unblock"){change(p,"block",true)}
                    else{
                        Strip{
                            if(p.followsMe())Act("Message"){open(p)}
                            Act(if(p.following())"Unfollow" else if(p.followsMe())"Follow back" else "Follow"){change(p,"follow",p.following())}
                        }
                        Row{
                            if(p.followsMe())TextButton({change(p,"follower",true)}){Text("Remove follower")}
                            TextButton({confirm=p}){Text("Block")}
                        }
                    }
                }
            }
        }
    }
    if(offset>0||more)Strip{
        if(offset>0)Act("Previous"){offset-=50;people=null}
        if(more)Act("Next"){offset+=50;people=null}
    }
    confirm?.let{p->Confirm("Block @"+p.str("username")+"? This stops direct messages and removes both follows.",{confirm=null}){confirm=null;change(p,"block")}}
}

@Composable private fun Model.Direct(person:JSONObject){
    val uid=person.str("id")
    var identity by remember(person){mutableStateOf(JSONObject(person.toString()).put("unread",0))}
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val list=rememberLazyListState()
    val scope=rememberCoroutineScope()
    var messages by remember{mutableStateOf(emptyList<JSONObject>())}
    var mutual by remember{mutableStateOf(false)}
    var canSend by remember{mutableStateOf(false)}
    var older by remember{mutableStateOf(false)}
    var loaded by remember{mutableStateOf(false)}
    var sending by remember{mutableStateOf(false)}
    var loading by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    var sendError by remember{mutableStateOf("")}
    var text by remember{mutableStateOf("")}
    var nonce by remember{mutableStateOf(fresh())}
    var confirm by remember{mutableStateOf(false)}
    var seen by remember{mutableLongStateOf(0L)}
    // Advance only from server pages. A concurrent send can have a higher ID than an unread incoming message.
    var cursor by remember{mutableLongStateOf(0L)}
    val path="friends/chat?peer="+uid
    fun close(){if(!sending)peer=null}
    BackHandler{close()}
    suspend fun failure(e:Exception){
        if(e is CancellationException)throw e
        if(e is Failure&&e.status==401){forget();return}
        if(e is Failure&&e.status==404){messages=emptyList();canSend=false;peer=null;notice="Conversation unavailable.";return}
        error=if(e is Failure)e.message.orEmpty() else "Connection lost. Reconnecting…"
    }
    LaunchedEffect(uid,lifecycle){
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED){
            while(isActive&&peer?.str("id")==uid){
                try{
                    val last=cursor
                    val r=call(path+"&after="+last)
                    ensureActive()
                    val batch=r.getJSONArray("items").rows()
                    val atBottom=list.firstVisibleItemIndex==0
                    if(!loaded)older=r.optBoolean("more")
                    if(batch.isNotEmpty()){messages=mergeThread(messages,batch);cursor=batch.last().getLong("seq")}
                    val fresh=r.getJSONObject("person")
                    if(fresh.str("photo")!=identity.str("photo")||fresh.str("username")!=identity.str("username"))identity=fresh
                    mutual=canCall(fresh)
                    canSend=r.optBoolean("canSend");loaded=true;error=""
                    if(batch.isNotEmpty()&&atBottom)list.scrollToItem(0)
                    val incoming=messages.lastOrNull{it.str("sender")==uid}?.optLong("seq")?:0
                    if(incoming>seen){
                        call("friends/read?peer="+uid,"POST",obj("seq" to incoming));seen=incoming
                    }
                    if(last>0&&r.optBoolean("more"))continue
                }catch(e:Exception){failure(e)}
                delay(if(error.isEmpty())1400L else 5000L)
            }
        }
    }
    fun send(){
        if(!canSend||sending||text.isBlank())return
        val input=text.trim()
        sending=true;sendError=""
        scope.launch{
            try{
                val sent=call(path,"POST",obj("body" to input,"nonce" to nonce))
                messages=mergeThread(messages,listOf(sent))
                text="";nonce=fresh()
                list.scrollToItem(0)
            }catch(e:Exception){
                if(e is CancellationException)throw e
                if(e is Failure&&e.status in listOf(401,404))failure(e)
                else sendError=if(e is Failure)e.message.orEmpty() else "Message not sent. Tap send to retry."
            }finally{sending=false}
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal=12.dp,vertical=8.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            IconButton({close()}){Icon(Icons.Default.ArrowBack,"Back to friends")}
            Box(Modifier.weight(1f)){Identity(identity,if(!loaded)"Connecting…" else if(error=="")"Direct messages" else "Reconnecting…")}
            CallButton(identity,loaded&&error.isEmpty()&&mutual,loaded)
            TextButton({confirm=true},contentPadding=PaddingValues(4.dp)){Text("Block")}
        }
        FriendLanguage()
        if(loaded&&!mutual&&error.isEmpty())Note("Follow each other to enable voice calls.")
        if(privateMode)Note("Both people keep these messages, even in private mode.")
        if(error!="")Note(error)
        if(loaded&&messages.isEmpty())Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){Note("Say hello to @"+person.str("username"))}
        else LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=list,reverseLayout=true,verticalArrangement=Arrangement.spacedBy(9.dp),contentPadding=PaddingValues(vertical=14.dp)){
            items(messages.asReversed(),key={it.getLong("seq")}){row->
                val mine=row.str("sender")==id
                Row(Modifier.fillMaxWidth(),horizontalArrangement=if(mine)Arrangement.End else Arrangement.Start){
                    Surface(Modifier.widthIn(max=282.dp),shape=RoundedCornerShape(19.dp,19.dp,if(mine)4.dp else 19.dp,if(mine)19.dp else 4.dp),
                        color=if(mine)forest else MaterialTheme.colorScheme.surface,contentColor=if(mine)Color.White else MaterialTheme.colorScheme.onSurface){
                        Column(Modifier.padding(horizontal=14.dp,vertical=9.dp)){
                            FriendText(row){body->SelectionContainer{Text(body)}}
                            Text(stamp(row),fontSize=11.sp,modifier=Modifier.align(Alignment.End))
                        }
                    }
                }
            }
            if(older)item{TextButton(enabled=!loading,onClick={
                loading=true
                scope.launch{
                    try{
                        val r=call(path+"&before="+messages.first().getLong("seq"))
                        messages=mergeThread(messages,r.getJSONArray("items").rows());older=r.optBoolean("more")
                    }catch(e:Exception){failure(e)}finally{loading=false}
                }
            }){Text(if(loading)"Loading…" else "Earlier messages")}}
        }
        if(loaded&&!canSend)Note("This person needs to follow you before you can start a chat.")
        if(sendError!="")Note(sendError)
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedTextField(text,{if(!sending){text=it.take(3000);sendError="";nonce=fresh()}},Modifier.weight(1f),enabled=canSend&&!sending,placeholder={Text("Message")},maxLines=5,shape=RoundedCornerShape(24.dp))
            FilledIconButton({send()},enabled=canSend&&!sending&&text.isNotBlank(),modifier=Modifier.size(48.dp)){
                if(sending)CircularProgressIndicator(Modifier.size(18.dp))else Icon(painterResource(R.drawable.send_arrow),"Send")
            }
        }
    }
    if(confirm)Confirm("Block @"+person.str("username")+" and stop messages?",{confirm=false}){
        confirm=false;work{call("friends/block?peer="+uid,"PUT");peer=null}
    }
}
