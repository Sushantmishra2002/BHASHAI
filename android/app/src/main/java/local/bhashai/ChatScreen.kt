package local.bhashai

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import org.json.JSONObject
import kotlinx.coroutines.launch

private val ink=forest
@Composable private fun ToolIcon(image:ImageVector,label:String,onClick:()->Unit){
    IconButton(onClick){Icon(image,label,Modifier.size(21.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)}
}
@Composable private fun RichReply(raw:String){
    val lines=raw.lines()
    val fence=96.toChar().toString().repeat(3)
    if(lines.any{it.trim().startsWith("|")||it.startsWith(fence)}){
        var pos=0
        while(pos<lines.size){
            val line=lines[pos]
            if(line.startsWith(fence)){
                val start=++pos
                while(pos<lines.size&&!lines[pos].startsWith(fence))pos++
                val block=lines.subList(start,pos).joinToString("\n");pos++
                SelectionContainer{Text(block,Modifier.background(Color(0xff12351b),RoundedCornerShape(12.dp)).horizontalScroll(rememberScrollState()).padding(12.dp),color=Color.White,fontFamily=FontFamily.Monospace,fontSize=14.sp)}
            }else if(line.trim().startsWith("|")){
                val start=pos
                while(pos<lines.size&&lines[pos].trim().startsWith("|"))pos++
                val table=lines.subList(start,pos)
                Column(Modifier.horizontalScroll(rememberScrollState())){
                    table.forEachIndexed{idx,row->
                        val cells=row.trim().trim('|').split('|')
                        if(!cells.all{it.trim().trim(':','-').isBlank()})Row(Modifier.height(IntrinsicSize.Min)){cells.forEach{cell->Text(cell.trim().replace("**",""),Modifier.width(140.dp).fillMaxHeight().border(1.dp,MaterialTheme.colorScheme.outlineVariant).padding(6.dp),fontWeight=if(idx==0)FontWeight.Bold else FontWeight.Normal)}}
                    }
                }
            }else{pos++;if(line.isNotBlank())RichReply(line)}
        }
        return
    }
    val value=remember(raw){
        buildAnnotatedString{
            var code=false
            raw.lines().forEachIndexed{i,line->
                if(line.startsWith("```")){code=!code;return@forEachIndexed}
                if(i>0&&length>0)append("\n")
                val heading=line.startsWith("#")
                val body=line.trimStart('#').trimStart().replaceFirst(Regex("^[-*] "),"• ")
                if(code)withStyle(SpanStyle(fontFamily=FontFamily.Monospace,fontSize=14.sp)){append(line)}
                else withStyle(SpanStyle(fontWeight=if(heading)FontWeight.Bold else FontWeight.Normal)){
                    body.split("**").forEachIndexed{n,part->
                        if(n%2==1)withStyle(SpanStyle(fontWeight=FontWeight.Bold)){append(part)}
                        else append(part)
                    }
                }
            }
        }
    }
    SelectionContainer{Text(value,fontSize=16.sp,lineHeight=25.sp)}
}
@Composable private fun Model.Bubble(msg:String,edit:Boolean,index:Int=-1,time:Long=0){
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.Bottom){
        if(edit&&busy.isEmpty())IconButton({question=msg;editIndex=index}){
            Icon(Icons.Default.Edit,tr("Edit & resend"),Modifier.size(17.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha=.64f))
        }
        Surface(Modifier.widthIn(max=440.dp).weight(1f,fill=false),shape=RoundedCornerShape(21.dp,21.dp,5.dp,21.dp),
            color=Color.Transparent){
            Column(Modifier.background(actionBrush).padding(horizontal=16.dp,vertical=10.dp),horizontalAlignment=Alignment.End){
                SelectionContainer{Text(msg,color=Color.White,fontSize=16.sp,lineHeight=23.sp)}
                if(time>0)Text(clock(time),fontSize=11.sp,color=Color.White)
            }
        }
    }
}
fun clock(time:Long)=java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(time))
@Composable private fun Model.Reply(message:JSONObject?,last:Boolean,go:(Int)->Unit){
    val ctx=LocalContext.current
    var more by remember{mutableStateOf(false)}
    val content=message?.str("content")?:partial
    val language=message?.str("language")?.ifBlank{answer}?:answer
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface.copy(.94f),RoundedCornerShape(5.dp,21.dp,21.dp,21.dp)).padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Logo(24.dp)
            Text("BHSHAI",fontWeight=FontWeight.Bold,fontSize=14.sp)
            message?.optLong("time")?.takeIf{it>0}?.let{Text(clock(it),fontSize=11.sp)}
            if(message==null&&content.isBlank()){
                CircularProgressIndicator(Modifier.size(14.dp),strokeWidth=2.dp)
                Text(busy,fontSize=12.sp,modifier=Modifier.weight(1f))
            }
        }
        if(content.isNotEmpty())RichReply(content)
        if(message!=null){
            if(message.str("model")!="")Note(message.str("model"))
            message.optJSONArray("links")?.rows()?.forEachIndexed{i,item->
                val url=item.str("url")
                if(validSourceUrl(url)){
                    TextButton({runCatching{ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(url)))}.onFailure{notice="No browser was found."}}){Text("["+(i+1)+"] "+item.str("title")+" · "+android.net.Uri.parse(url).host)}
                    Note(item.str("excerpt"))
                }
            }
            message.optJSONArray("citations")?.rows()?.forEach{ref->
                var show by remember(ref){mutableStateOf(false)}
                TextButton({show=!show}){Text("Page "+ref.str("page")+" · ¶"+ref.str("paragraph"))}
                if(show)SelectionContainer{Text(ref.str("text"))}
            }
            Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically){
                IconButton({
                    ctx.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("BHSHAI",content))
                    android.widget.Toast.makeText(ctx,"Copied",android.widget.Toast.LENGTH_SHORT).show()
                }){Icon(painterResource(R.drawable.copy),tr("Copy"),Modifier.size(19.dp))}
                ToolIcon(Icons.Default.Share,tr("Share")){
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,content),"BHSHAI"))
                }
                ToolIcon(Icons.Default.PlayArrow,tr("Listen")){if(tts?.isSpeaking==true)tts?.stop() else speak(content,language)}
                IconButton({source=language;if(target==source)target=if(language=="en")"hi" else "en";draft=content;result=obj();go(2)},enabled=busy.isEmpty()){
                    Icon(painterResource(R.drawable.ic_translate),"Translate reply",Modifier.size(20.dp))
                }
                if(last&&busy.isEmpty()){
                    ToolIcon(Icons.Default.Refresh,tr("Regenerate")){question=turns[turns.lastIndex-1].str("content");send(true)}
                    Box {
                        ToolIcon(Icons.Default.MoreVert,"More actions"){more=true}
                        DropdownMenu(more,{more=false}){
                            DropdownMenuItem({Text(tr("Make checklist"))},{
                                more=false;planId=fresh();planTitle=turns.first().str("content").take(90)
                                tasks=content.lines().filter{it.isNotBlank()}.take(90).map{it.take(1500) to false};page="plan"
                            })
                            items.find{it.str("request_id")==thread}?.let{row->
                                val star=row.optBoolean("favorite")
                                DropdownMenuItem({Text(if(star)"Remove favorite" else tr("Favorite"))},{
                                    more=false;work{call("favorites/"+row.str("id")+"?value="+!star,"PUT");refresh()}
                                })
                            }
                        }
                    }
                }
            }
        }
    }
}
@Composable private fun Model.ChatOptions(close:()->Unit){
    Dialog(close){
        Surface(shape=RoundedCornerShape(24.dp)){
            Column(Modifier.fillMaxWidth().heightIn(max=590.dp).verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement=Arrangement.spacedBy(12.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text("Chat settings",fontSize=20.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f))
                    ToolIcon(Icons.Default.Close,"Close",close)
                }
                NetworkChoice()
                Choose("Question language",prefs.str("input").ifEmpty{"auto"},true){prefs=JSONObject(prefs.toString()).put("input",it)}
                Choose("Answer language",if(autoAnswer)"auto" else answer,true){autoAnswer=it=="auto";if(!autoAnswer)answer=it}
                if(live)Note("Dates and times use your phone’s clock. Current questions use live sources when available. For weather, include a city.")
                Act("Language packs"){close();page="packs"}
                Text("Reply style",fontWeight=FontWeight.Bold)
                Strip{listOf("Simple","Detailed","Step by step").forEach{style->
                    FilterChip(prefs.str("style").ifEmpty{"Simple"}==style,{prefs=JSONObject(prefs.toString()).put("style",style)},{Text(tr(style))})
                }}
                Text("Topic",fontWeight=FontWeight.Bold)
                (modes+if(useDocument)listOf("Summary","Key takeaways","Study notes","Quiz")else emptyList()).forEach{m->
                    Row(Modifier.fillMaxWidth().clickable{mode=m;close()}.padding(vertical=9.dp),verticalAlignment=Alignment.CenterVertically){
                        Text(tr(m),Modifier.weight(1f))
                        if(mode==m)Icon(Icons.Default.Check,null)
                    }
                }
            }
        }
    }
}
@Composable private fun Model.Welcome(submit:(String)->Unit){
    val colors=MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
        Logo(54.dp)
        Spacer(Modifier.height(16.dp))
        Text(if(useDocument)"Ask about your document" else if(mode!="General")tr(mode) else "What can I help with?",
            fontSize=26.sp,lineHeight=33.sp,letterSpacing=(-.7).sp,fontWeight=FontWeight.SemiBold,textAlign=TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        val suggestions=when{
            useDocument->listOf("Summarize the main points" to "Summary","Make a quiz" to "Quiz")
            mode=="General"->listOf("Explain gravity in simple terms" to "", "Give me three study tips" to "", "What is photosynthesis?" to "")
            else->listOf("Help me get started with "+mode.lowercase() to "")
        }
        suggestions.forEachIndexed{i,(label,topic)->
            Surface(onClick={if(topic!="")mode=topic;submit(label)},enabled=busy=="",
                modifier=Modifier.widthIn(max=400.dp).fillMaxWidth().padding(bottom=9.dp),
                shape=RoundedCornerShape(17.dp),color=colors.surface,border=BorderStroke(1.dp,colors.outlineVariant)){
                Row(Modifier.padding(horizontal=14.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    Icon(listOf(Icons.Default.Info,Icons.Default.Check,Icons.Default.Star)[i],null,Modifier.size(19.dp),tint=if(i==1)colors.secondary else colors.primary)
                    Text(label,Modifier.weight(1f),fontSize=14.sp,lineHeight=20.sp)
                    Icon(Icons.Default.ArrowForward,null,Modifier.size(16.dp),tint=colors.onSurfaceVariant)
                }
            }
        }
    }
}
@Composable fun Model.Chat(go:(Int)->Unit){
    val colors=MaterialTheme.colorScheme
    val focus=LocalFocusManager.current
    var settings by remember{mutableStateOf(false)}

    val list=rememberLazyListState()
    val waiting=pending.isNotEmpty()
    val idle=busy.isEmpty()
    val shown=if(retrying)turns.dropLast(2) else if(waiting&&editIndex>=0)turns.take(editIndex) else turns
    val enter:(String)->Unit={q->if(idle&&q.isNotBlank()){focus.clearFocus();question=q;send()}}
    DisposableEffect(Unit){chatVisible=true;onDispose{chatVisible=false}}
    if(settings)ChatOptions{settings=false}
    if(openFiles||dictate){
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                IconButton({openFiles=false;dictate=false},enabled=idle){Icon(Icons.Default.ArrowBack,"Back to chat")}
                Title(if(dictate)"Voice message" else "Attach to chat")
            }
            if(dictate)Voice{dictate=false} else Documents{openFiles=false}
        }
        androidx.activity.compose.BackHandler{if(idle){openFiles=false;dictate=false}}
        return
    }
    Column(Modifier.fillMaxSize(),horizontalAlignment=Alignment.CenterHorizontally){
        Row(Modifier.fillMaxWidth().padding(horizontal=6.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
            ToolIcon(Icons.Default.Menu,tr("History")){go(3)}
            Logo(31.dp)
            Spacer(Modifier.weight(1f))
            Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable(enabled=idle){settings=true}.padding(horizontal=10.dp,vertical=4.dp),horizontalAlignment=Alignment.CenterHorizontally){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text("BHSHAI",fontSize=17.sp,fontWeight=FontWeight.Bold)
                    Icon(Icons.Default.KeyboardArrowDown,"Chat settings",Modifier.size(19.dp))
                }
                Text((if(live)"Online" else "Offline")+" · "+(if(autoAnswer)"Auto" else languages.find{it.tag==answer}?.native?:answer),fontSize=12.sp,lineHeight=16.sp,color=colors.onSurfaceVariant)
            }
            Spacer(Modifier.weight(1f))
            ToolIcon(Icons.Default.Settings,"Chat options"){if(idle)settings=true}
            IconButton({focus.clearFocus();newChat();notice=""},enabled=idle){Icon(Icons.Default.Edit,tr("New chat"))}
        }
        if(useDocument||mode!="General")Row(Modifier.padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically){
            Text(if(useDocument)attachmentName.ifBlank{"Document"}+if(pages.isNotEmpty())" · "+pages.size+" pages" else "" else tr(mode),Modifier.weight(1f).clickable{if(useDocument&&idle)openFiles=true},maxLines=2,color=colors.primary)
            if(mode=="Career planning")TextButton({page="plan"},enabled=idle){Text(tr("Plan my career"))}
            if(mode=="College guidance")TextButton({page="colleges"},enabled=idle){Text(tr("Find colleges"))}
            IconButton({detach()},enabled=idle){Icon(Icons.Default.Close,tr("Detach"))}
        }
        Box(Modifier.weight(1f).widthIn(max=740.dp).fillMaxWidth()){
            if(shown.isEmpty()&&!waiting)Welcome(enter)
            else{
                var follow by remember(thread){mutableStateOf(true)}
                LaunchedEffect(list){
                    snapshotFlow{list.isScrollInProgress}.collect{scrolling->
                        if(!scrolling)follow=!list.canScrollForward
                    }
                }
                LaunchedEffect(thread,waiting,shown.size,partial){
                    if(follow||partial==""||!waiting)list.scrollToItem(shown.size+if(waiting)2 else 0)
                }
                LazyColumn(Modifier.fillMaxSize(),state=list,contentPadding=PaddingValues(horizontal=18.dp,vertical=10.dp),
                    verticalArrangement=Arrangement.spacedBy(14.dp)){
                    itemsIndexed(shown){i,msg->
                        if(msg.str("role")=="user"){
                            Column{if(msg.str("attachment")!="")Note(msg.str("attachment"));Bubble(msg.str("content"),true,i,msg.optLong("time"))}
                        }
                        else Reply(msg,i==shown.lastIndex&&i>0,go)
                    }
                    if(waiting){item{Bubble(pending,false)};item{Reply(null,false,go)}}
                    item{Spacer(Modifier.height(2.dp))}
                }
                if(!follow&&list.canScrollForward){
                    val scope=rememberCoroutineScope()
                    SmallFloatingActionButton({follow=true;scope.launch{list.scrollToItem(shown.size+if(waiting)2 else 0)}},Modifier.align(Alignment.BottomCenter)){
                        Icon(Icons.Default.KeyboardArrowDown,"Latest message")
                    }
                }
            }
        }
        if(live&&!useDocument&&idle){
            Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically){
                FilterChip(searchWeb,{searchWeb=!searchWeb},{Text(if(searchWeb)"Search on" else "Search")},leadingIcon={Icon(Icons.Default.Search,null,Modifier.size(17.dp))})
                Spacer(Modifier.width(9.dp))
                Text(if(searchWeb)"Check sources for every question" else "Auto for current questions",fontSize=12.sp)
            }
        }
        if(editIndex>=0&&idle)TextButton({editIndex=-1;question=""}){Text("Cancel edit · Resending replaces later replies")}
        Surface(Modifier.widthIn(max=740.dp).fillMaxWidth().padding(horizontal=12.dp,vertical=5.dp),
            shape=RoundedCornerShape(28.dp),color=colors.surface,shadowElevation=3.dp,border=BorderStroke(1.dp,colors.outlineVariant)){
            Row(Modifier.padding(6.dp),verticalAlignment=Alignment.CenterVertically){
                IconButton({openFiles=true},enabled=idle){Icon(Icons.Default.Add,"Add to chat")}
                BasicTextField(if(waiting)"" else question,{question=it},Modifier.weight(1f).padding(vertical=8.dp),
                    enabled=idle,maxLines=5,cursorBrush=SolidColor(colors.primary),
                    textStyle=MaterialTheme.typography.bodyLarge.copy(color=colors.onSurface),
                    decorationBox={inner->
                        Box{if(question.isBlank()||waiting)Text(if(waiting)"Replying…" else "Message BHSHAI",color=colors.onSurfaceVariant.copy(alpha=.78f));inner()}
                    })
                Spacer(Modifier.width(6.dp))
                if(idle&&question.isEmpty())IconButton({dictate=true}){
                    Icon(painterResource(R.drawable.microphone),"Voice input",Modifier.size(21.dp))
                }
                val enabled=waiting||(idle&&question.isNotBlank())
                IconButton({if(waiting)stop() else enter(question)},Modifier.size(44.dp).clip(CircleShape).background(if(enabled)ink else colors.onSurface.copy(alpha=.08f)),enabled=enabled){
                    if(waiting)Box(Modifier.size(14.dp).clip(RoundedCornerShape(3.dp)).background(Color.White).semantics{contentDescription="Stop response"})
                    else Icon(painterResource(R.drawable.send_arrow),tr("Send"),tint=if(enabled)Color.White else colors.onSurfaceVariant)
                }
            }
        }
        if(WindowInsets.ime.getBottom(LocalDensity.current)==0)
            Text("AI can make mistakes. Check important facts.",Modifier.padding(vertical=4.dp),fontSize=11.sp,lineHeight=14.sp,color=colors.onSurfaceVariant)
    }
}

@Composable fun Model.NetworkChoice(){
    Text("Online tools",fontWeight=FontWeight.Bold)
    Note(if(live)"Chat, translation and voice use free online services. Avoid confidential content." else "Offline translation uses language files. Offline chat requires a compatible optional model.")
    Strip{
        FilterChip(live,{if(policy!="yes"){chooseNetwork("ask");authorize{}}},{Text("Online")},enabled=busy.isEmpty())
        FilterChip(!live,{chooseNetwork("local")},{Text("Offline")},enabled=busy.isEmpty())
    }
}
