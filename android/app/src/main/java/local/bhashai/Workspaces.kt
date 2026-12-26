package local.bhashai

import android.content.*
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.rotate
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import org.json.*
import java.text.DateFormat
import java.util.Date

val modes=listOf("General","Study help","Career planning","Future planning","College guidance","Scholarships","Exam preparation","Course comparison","Resume review","Mock interview","Personal guide")
@Composable fun Model.Tools(value:String,tag:String,ask:(()->Unit)?=null){
    val ctx=LocalContext.current
    Strip{
        Act("Copy"){ctx.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("BHSHAI",value));notice="Copied"}
        Act("Share"){ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,value),"BHSHAI"))}
        Act("Listen"){speak(value,tag)}
        Act("Stop audio"){tts?.stop()}
        if(ask!=null)Act("Ask AI"){ask()}
    }
}
@Composable fun Model.TranslationSetup(){
    if(live){
        Note("Online translation · Text goes to Google")
        Act("Switch all tools offline"){chooseNetwork("local")}
        return
    }
    Act("Switch to online tools"){chooseNetwork("ask");authorize{}}
    if(source==target){Note("Choose two different languages.")}
    else if(canTranslate(source,target)){
        Note("Offline translation · NLLB. Check names, amounts and dates.")
    }else if((source=="auto"&&detected=="")||fastPair(if(source=="auto")detected else source,target)){
        Note("First translation may download language files over Wi-Fi or mobile data (about 30 MB per language). Correct the source above if needed.")
    }else if(source=="auto"){
        Note("Select the detected source above to see the available language pack.")
    }else if(codes.has(source)&&codes.has(target)){
        if(installed)Note("Using Qwen. The dedicated translation pack is optional.")
        else Note("To translate this pair offline, enable the translation pack once.")
        if(hasMT())Act("Enable translation"){enableTranslation(true)}
        else{
            Note("NLLB · 908 MB from Hugging Face · Allow 1.1 GB free. CC BY-NC 4.0 for noncommercial study and research. Use Wi-Fi. You can resume here.")
            Act("Download translation pack"){installMT()}
        }
    }else if(!installed){
        Note("This pair requires an optional multilingual model. Quality varies by language.")
        Act("Language packs"){page="packs"}
    }else Note("Experimental Qwen translation. Verify the result.")
}
@Composable fun Model.PairPicker(auto:Boolean=true,swap:(()->Unit)?=null){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Choose("From",source,auto,Modifier.weight(1f)){source=it;detected="";result=obj();voiceResult=obj()}
        if(swap!=null)run{
            var spin by remember{mutableStateOf(0f)}
            val angle by androidx.compose.animation.core.animateFloatAsState(spin,label="Swap")
            androidx.compose.material3.IconButton({spin+=180f;swap()},enabled=busy==""&&(source!="auto"||detected!="")){
                Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_swap),tr("Swap languages"),Modifier.rotate(angle))
            }
        }
        Choose("To",target,false,Modifier.weight(1f)){target=it;result=obj();voiceResult=obj()}
    }
}
@Composable fun Model.Translator(go:(Int)->Unit){
    val ctx=LocalContext.current
    LaunchedEffect(policy,privateMode){if(policy=="yes"&&!privateMode&&busy.isBlank())net.prepareTranslation()}
    TranslateHeader(false,go)
    LaunchedEffect(draft,source,live){
        detected=""
        if(!live&&source=="auto"&&draft.isNotBlank()){
            kotlinx.coroutines.delay(250)
            detected=detect(draft)
        }
    }
    var overwrite by remember{mutableStateOf<(() -> Unit)?>(null)}
    fun replace(action:()->Unit){if(draft!="")overwrite=action else action()}
    PairPicker(){
            val old=if(source=="auto")detected else source;source=target;target=old;detected=""
            if(result.has("output"))draft=result.str("output")
            result=obj()
    }
    Panel{
        Text(if(source=="auto")if(detected=="")"Auto-detect" else "Detected · "+language(detected) else language(source),color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.Bold)
        androidx.compose.foundation.text.BasicTextField(draft,{draft=it.take(80000);result=obj()},Modifier.fillMaxWidth().heightIn(min=130.dp),maxLines=10,enabled=busy=="",textStyle=MaterialTheme.typography.bodyLarge.copy(color=MaterialTheme.colorScheme.onSurface),decorationBox={inner->Box{if(draft.isEmpty())Note("Enter or paste text");inner()}})
        Strip{
            if(draft.isNotEmpty())Note(draft.length.toString()+" characters")
            Act("Paste"){replace{draft=ctx.getSystemService(android.content.ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()}}
            IconButton({speak(draft,if(source=="auto")detected else source)}){Icon(androidx.compose.material.icons.Icons.Default.PlayArrow,"Listen to original")}
            IconButton({go(5)}){Icon(androidx.compose.ui.res.painterResource(R.drawable.microphone),"Voice input")}
            if(draft.isNotEmpty())Act("Clear"){replace{draft="";result=obj()}}
        }
    }
    Act("Translate",true,source!=target&&draft.isNotBlank()&&draft.length<=80000){translate("text")}
    if(overwrite!=null)Confirm("Replace the current text?",{overwrite=null}){overwrite?.invoke();overwrite=null}
    if(result.has("output")){
        val out=result.str("output")
        Panel{
            Note(result.str("route")+" · "+result.str("provider"))
            if(result.str("provider")=="Google Translate")Credit()
            if(result.str("intermediate")!="")Text("English · "+result.str("intermediate"))
            HorizontalDivider()
            SelectionContainer{Text(out,style=MaterialTheme.typography.titleLarge)}
            Tools(out,result.str("route").substringAfterLast(" ")){question=out;go(1)}
            items.find{it.str("request_id")==result.str("key")}?.let{Favorite(it)}
        }
    }
    TranslationSetup()
    Act("Translate a file in Chat"){go(1);openFiles=true}
}
@Composable fun Confirm(title:String,close:()->Unit,action:()->Unit){
    AlertDialog(onDismissRequest=close,title={Text(title)},confirmButton={TextButton(action){Text("Confirm")}},dismissButton={TextButton(close){Text("Cancel")}})
}
@Composable fun Model.Favorite(row:JSONObject){
    val star=row.optBoolean("favorite")
    Act(if(star)"★ Saved" else "☆ Favorite"){work{call("favorites/"+row.str("id")+"?value="+!star,"PUT");refresh()}}
}
@Composable fun Model.History(go:(Int)->Unit){
    if(!privateMode)unsaved?.let{pending->
        Panel{
            Text("Unsaved · "+pending.str("title"))
            Note("Only the last failed save is kept until you close the app.")
            Strip{
                Act("Retry save"){work{call("entries","POST",pending);unsaved=null;refresh()}}
                Act("Discard"){unsaved=null}
            }
        }
    }

    var q by remember{mutableStateOf("")};var kind by remember{mutableStateOf("")};var fav by remember{mutableStateOf(false)}
    var language by remember{mutableStateOf("")};var from by remember{mutableStateOf("")};var until by remember{mutableStateOf("")}
    var confirm by remember{mutableStateOf("")};var limit by remember{mutableIntStateOf(20)}
    Header(tr("History"),"Find your chats, translations and files",go)
    Field("Search",q){q=it}
    Strip{
        FilterChip(kind==""&&!fav,{kind="";fav=false},{Text("All")})
        FilterChip(fav,{fav=!fav},{Text(tr("Favorites"))})
        mapOf("chat" to "AI chats","text" to "Text","voice" to "Voice","document" to "Documents","plan" to "Plans","comparison" to "Comparisons").forEach{(v,label)->FilterChip(kind==v,{kind=if(kind==v)"" else v},{Text(label)})}
    }
    Strip{
        Act("Filters"){language=if(language=="")"*" else ""}
        Act("Refresh"){work{refresh()}}
        Act("Clear all"){confirm="all"}
    }
    if(language!=""){
        Field("Language tag or *",language){language=it}
        Field("From YYYY-MM-DD",from){from=it}
        Field("Until YYYY-MM-DD",until){until=it}
    }
    var date=""
    val rows=items.filter{r->
        val day=java.time.Instant.ofEpochMilli(r.getLong("updated")).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
        (!fav||r.optBoolean("favorite"))&&(kind==""||r.str("kind")==kind)&&r.toString().contains(q,true)&&
            (language==""||((language=="*"||r.str("language")==language)&&day>=from&&(until==""||day<=until)))
    }
    if(rows.isEmpty())Note("No matching activity.")
    rows.take(limit).forEach{r->key(r.str("id")){
        val d=DateFormat.getDateInstance(DateFormat.MEDIUM,java.util.Locale.forLanguageTag(ui)).format(Date(r.getLong("updated")))
        if(date!=d){Title(d);date=d}
        Panel{
            val path="history/"+r.str("id")
            var title by remember(r){mutableStateOf(r.str("title"))}
            Note(r.str("kind")+" · "+r.str("language"))
            Field("Title",title){title=it}
            Strip{
                Act("Open"){reopen(r,go)}
                Favorite(r)
                Act("Rename"){work{call(path,"PUT",obj("text" to title));refresh()}}
                Act("Delete"){confirm=path}
            }
            val data=r.getJSONObject("data")
            val text=data.optJSONArray("turns")?.rows()?.joinToString("\n"){it.str("content")}?:data.str("output").ifEmpty{data.toString(2)}
            Tools(text,r.str("language"))
        }
    }}
    if(rows.size>limit)Act("Load more"){limit+=20}
    if(confirm!="")Confirm("Delete "+(if(confirm=="all")"all activity?" else "this entry?"),{confirm=""}){
        val path=if(confirm=="all")"history?confirm=true" else confirm
        confirm="";work{call(path,"DELETE");refresh()}
    }
}
@Composable fun Model.Plan(go:(Int)->Unit){
    Title(tr("Plan my career"))
    var context by remember{mutableStateOf("")}
    var include by remember{mutableStateOf(false)}
    var extra by remember{mutableStateOf("")}
    Field("Goal",planTitle){planTitle=it}
    Strip{listOf(30,90).forEach{d->FilterChip(days==d,{days=d},{Text("$d days")})}}
    Row(verticalAlignment=Alignment.CenterVertically){Checkbox(include,{include=it});Text("Use my saved education, location, interests and goals")}
    val saved=if(include)listOf("education","location","interests","goals").mapNotNull{k->profile.str(k).takeIf{it.isNotBlank()}?.let{"$k = $it"}}.joinToString() else ""
    if(saved!="")Note(saved)
    Field("Additional details",context,lines=3){context=it}
    Note("Add missing details such as strengths, budget and weekly hours.")
    Act("Ask AI",true,planTitle!=""){
        newChat();mode="Career planning"
        question="Compare 2–3 paths and trade-offs for $planTitle. Create a $days-day roadmap with one milestone per line. Ask only for missing details. $saved $context"
        go(1)
    }
    Title("Checklist · "+tasks.count{it.second}+" / "+tasks.size)
    LinearProgressIndicator(progress={tasks.count{it.second}.toFloat()/tasks.size.coerceAtLeast(1)},modifier=Modifier.fillMaxWidth())
    tasks.forEachIndexed{i,t->
        Row(verticalAlignment=Alignment.CenterVertically){
            Checkbox(t.second,{done->tasks=tasks.toMutableList().apply{set(i,t.first to done)}})
            Box(Modifier.weight(1f)){Field("Milestone "+(i+1),t.first,lines=2){v->tasks=tasks.toMutableList().apply{set(i,v to t.second)}}}
            TextButton({tasks=tasks.toMutableList().apply{removeAt(i)}}){Text("×")}
        }
    }
    Field("New milestone",extra){extra=it}
    Act("Add",enabled=extra!=""){tasks=tasks+(extra to false);extra=""}
    Act("Save plan",true,!privateMode&&planTitle!=""&&tasks.isNotEmpty()){
        work{call("plans","POST",obj("title" to planTitle,"target" to answer,"days" to days,"request_id" to planId,"tasks" to JSONArray(tasks.map{obj("task" to it.first,"done" to it.second)})));refresh();notice="Plan saved"}
    }
}
@Composable fun Model.Colleges(){
    var filter by remember{mutableStateOf(obj())}
    val ctx=LocalContext.current
    Title(tr("Find colleges"))
    Note("Only sourced records. Two starter programmes from one college. Unknown fees are excluded when filtering by budget.")
    listOf("q","course","location","budget","exam","type").forEach{k->Field(if(k=="q")"Name" else k,filter.str(k)){filter=JSONObject(filter.toString()).put(k,it)}}
    Act("Search",true){work{
        val params=filter.keys().asSequence().filter{filter.str(it)!=""}.joinToString("&"){it+"="+Uri.encode(filter.str(it))}
        schools=call("colleges?$params").getJSONArray("items").rows()
        if(schools.isEmpty())notice="No matching imported records."
    }}
    if(selection.isNotEmpty()){
        Title("Comparison")
        selection.forEach{r->School(r)}
        Act("Save comparison",enabled=!privateMode&&selection.size>=2){work{
            call("entries","POST",obj("request_id" to fresh(),"kind" to "comparison","title" to selection.joinToString(" vs "){it.str("name")}.take(190),"data" to obj("schools" to JSONArray(selection))))
            refresh();notice="Comparison saved"
        }}
    }
    schools.forEach{r->School(r)}
    Act("Official search · AICTE"){ctx.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://www.aicte-india.org/")))}
}
@Composable fun Model.School(r:JSONObject){
    val ctx=LocalContext.current
    Panel{
        Title(r.str("name"));Text(r.str("course")+" · "+r.str("location"))
        listOf("fee","exam","type","year").forEach{k->Note(k+" · "+r.str(k).ifEmpty{"Not verified"})}
        Note("Checked "+r.str("checked")+if(r.str("year")==""||java.time.LocalDate.parse(r.str("checked")).plusMonths(6).isBefore(java.time.LocalDate.now()))" · Recheck academic year" else "")
        Strip{
            Act("Official source"){ctx.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(r.str("url"))))}
            val selected=selection.any{it.str("id")==r.str("id")}
            Act(if(selected)"Remove" else "Compare"){selection=if(selected)selection.filterNot{it.str("id")==r.str("id")} else selection+r}
            val saved=r.optBoolean("saved")
            Act(if(saved)"Unshortlist" else "Shortlist",enabled=!privateMode){work{
                call("shortlist/"+r.str("id")+"?value="+!saved,"PUT")
                fun change(list:List<JSONObject>)=list.map{if(it.str("id")==r.str("id"))JSONObject(it.toString()).put("saved",!saved) else it}
                schools=change(schools);selection=change(selection)
            }}
        }
    }
}
