package local.bhashai

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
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
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject

fun incomingTarget(owner:String,sender:String,choice:String,online:Boolean,text:String):String? =
    choice.takeIf { online && it.isNotBlank() && sender.isNotBlank() && sender!=owner &&
        text.any(Char::isLetter) && !Regex("""(?i)^(https?://|www\.)\S+$""").matches(text.trim()) }

open class MessageTranslator {
    private val gate=Semaphore(3)
    private val online=Online()
    fun clear()=online.clear()
    open suspend fun read(text:String,target:String,source:String)=gate.withPermit {
        withTimeout(if(usesMinT(source)||usesMinT(target))32000L else 13500L){
            translateMessage(text,source,target,{body,from,to->online.translate(body,from,to,true).text},online::indicMessage)
        }
    }
}

@Composable fun Model.FriendLanguage(){
    var open by remember { mutableStateOf(false) }
    val current=languages.firstOrNull{it.tag==friendLanguage}
    val enabled=live&&current!=null
    Surface(onClick={open=true},shape=RoundedCornerShape(16.dp),color=MaterialTheme.colorScheme.surface.copy(.86f),
        modifier=Modifier.fillMaxWidth(),border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){
        Row(Modifier.padding(horizontal=13.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            Icon(painterResource(R.drawable.ic_translate),null,tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(21.dp))
            Text("Read messages in",Modifier.weight(1f),fontSize=14.sp)
            Text(if(enabled)current!!.native else "Original",fontSize=14.sp,fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.primary)
            Icon(Icons.Default.ArrowDropDown,"Choose message language")
        }
    }
    if(open)Dialog({open=false}){
        val sender=peer?.str("id").orEmpty()
        val source=incomingSource(sender)
        var editingSource by remember(sender){mutableStateOf(false)}
        var search by remember(editingSource){mutableStateOf("")}
        val chosen=if(editingSource)source else friendLanguage
        val matches=languages.filter{it.name.contains(search.trim(),true)||it.native.contains(search.trim(),true)||it.tag.equals(search.trim(),true)}
        fun select(tag:String){
            if(editingSource)setIncomingSource(sender,tag.ifEmpty{"auto"}) else setReadingLanguage(tag)
            messageTranslator.clear()
            open=false
        }
        Panel{
            Title(if(editingSource)"Friend writes in" else "Read messages in")
            if(live){
                if(sender.isNotEmpty()&&enabled)TextButton({editingSource=!editingSource}){
                    val label=languages.firstOrNull{it.tag==source}?.name?:"Auto-detect"
                    Text(if(editingSource)"← Back to reading language" else "Friend writes in · $label  ▾")
                }
                Field("Find language",search){search=it}
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f,fill=false)){
                item {
                    if(live){
                        Note(if(editingSource)"Only for this chat. Use this if auto-detect gets it wrong."
                            else "All incoming chats and previews on this phone. Your own messages stay as written.")
                        Note("Translation sends text to Google Translate. Selecting Bodo or Kashmiri also uses Wikimedia MinT.")
                    }else Note("Enable online tools in Profile to translate messages.")
                    val label=if(editingSource)"Auto-detect" else "Original messages"
                    TextButton({select("")}){Text(if(chosen==""||chosen=="auto")"✓  "+label else label)}
                }
                if(live&&matches.isEmpty())item { Note("No match. Try the English or native name.") }
                if(live)items(matches,key={it.tag}){l->
                    Row(Modifier.fillMaxWidth().clickable{select(l.tag)}.padding(horizontal=10.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically){
                        Column(Modifier.weight(1f)){Text(l.native,fontWeight=FontWeight.Bold);Note(l.name)}
                        if(l.tag==chosen)Icon(Icons.Default.Check,"Selected")
                    }
                }
            }
            TextButton({open=false}){Text("Cancel")}
        }
    }
}

@Composable fun Model.FriendText(row:JSONObject,preview:Boolean=false,display:@Composable (String)->Unit){
    val original=row.str("body")
    val target=incomingTarget(id,row.str("sender"),friendLanguage,live,original)
    if(target==null){display(original);return}
    val source=incomingSource(row.str("sender"))
    key(id,row.optLong("seq"),original,target,source){
        var translated by remember{mutableStateOf("")}
        var reveal by remember{mutableStateOf(false)}
        var failed by remember{mutableStateOf(false)}
        var retry by remember{mutableIntStateOf(0)}
        LaunchedEffect(retry){
            failed=false
            try{
                val text=messageTranslator.read(original,target,source)
                ensureActive()
                translated=text
            }catch(e:TimeoutCancellationException){failed=true}
            catch(e:CancellationException){throw e}
            catch(_:Exception){failed=true}
        }
        display(if(reveal||translated.isEmpty())original else translated)
        if(!preview){
            val hint=when{
                failed->"Original · Retry translation"
                translated.isEmpty()->"Translating…"
                translated==original->""
                reveal->"Show translation"
                else->"Show original"
            }
            if(hint.isNotEmpty())Text(hint,color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.SemiBold,fontSize=12.sp,
                modifier=Modifier.clickable(enabled=failed||translated.isNotEmpty()){
                    if(failed)retry++ else reveal=!reveal
                }.padding(vertical=8.dp))
        }
    }
}
