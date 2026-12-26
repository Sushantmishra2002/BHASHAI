package local.bhashai

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.*
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.*
import org.json.*

@Composable fun Model.Profile(go:(Int)->Unit){
    val pick=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri->if(uri!=null)work{
        val raw=withContext(Dispatchers.IO){app.readLimit(uri)}
        call("photo","PUT",upload=raw);refresh(true)
    }}
    var password by remember{mutableStateOf("")}
    var next by remember{mutableStateOf("")}
    var deleting by remember{mutableStateOf(false)}
    var switching by remember{mutableStateOf(false)}
    if(switching)Confirm("Sign out of this account to log in or sign up with another email?",{switching=false}){switching=false;logout(false)}
    val panel=profilePanel
    val labels=listOf("Edit profile","Language, appearance & voice","Privacy and security","Help and support","About BHSHAI")
    val used=items.flatMap{listOf(it.str("language"),it.optJSONObject("data")?.str("source").orEmpty())}.filter{it.isNotBlank()&&it!="auto"}.distinct()
    if(panel<0){
        Row(verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){Title("My Profile");Note("Manage your account and preferences")}
            SettingDot{profilePanel=1}
        }
        GardenBanner{
            Column(Modifier.padding(15.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
                    Box(Modifier.size(66.dp).clip(CircleShape).background(actionBrush).border(2.dp,Color.White,CircleShape).clickable{profilePanel=0},contentAlignment=Alignment.Center){
                        photo?.let{Image(it.asImageBitmap(),"Profile photo",Modifier.fillMaxSize())}?:Text(profile.str("name").take(1).uppercase().ifBlank{"B"},fontSize=28.sp,color=Color.White,fontWeight=FontWeight.Bold)
                    }
                    Column(Modifier.background(Color.White.copy(.80f),RoundedCornerShape(16.dp)).padding(10.dp)){
                        Text(profile.str("name").ifEmpty{"Student"},fontWeight=FontWeight.Bold,fontSize=18.sp,color=darkInk)
                        if(verifiedEmail!="")Text(verifiedEmail,color=darkInk,fontSize=12.sp)
                        Text(language(ui)+" · "+if(guest)"On device" else if(online)"Connected" else "Offline",color=forest,fontSize=12.sp)
                    }
                }
                Stats(used.size)
            }
        }
        Panel{
            Row(verticalAlignment=Alignment.CenterVertically){
                Text("@"+handle,Modifier.weight(1f),fontWeight=FontWeight.Bold)
                if(!guest)TextButton({switching=true},enabled=busy.isEmpty()){Text("Switch account")}
            }
            Strip{Act("Followers"){profilePanel=5};Act("Following"){profilePanel=6}}
            Strip{Act("Add friends"){friendsTab="search";go(6)};Act("Blocked"){profilePanel=7}}
        }
        Text("Languages used",fontWeight=FontWeight.Bold)
        if(used.isEmpty())Note("Your recent languages will appear here.")
        else Strip{used.forEach{tag->AssistChip({profilePanel=1},{Text(languages.find{it.tag==tag}?.native?:tag)})}}
        Panel{
            labels.forEachIndexed{i,label->
                Row(Modifier.fillMaxWidth().clickable{profilePanel=i}.padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
                    Icon(painterResource(listOf(R.drawable.ic_user,R.drawable.ic_translate,R.drawable.ic_heart,R.drawable.ic_chat,R.drawable.ic_book)[i]),null,Modifier.size(23.dp),tint=MaterialTheme.colorScheme.primary)
                    Text(label,Modifier.weight(1f),fontWeight=FontWeight.Medium);Text("›",fontSize=24.sp)
                }
            }
        }
        Strip{Act("History"){page="history"};Act("Language packs"){page="packs"}}
        if(!guest)Act("Sign out",true){logout(false)}
        return
    }
    androidx.activity.compose.BackHandler{profilePanel=-1}
    TextButton({profilePanel=-1}){Text("‹  My Profile")}
    if(panel>=5){
        val section=listOf("followers","following","blocked")[panel-5]
        Title(section.replaceFirstChar{it.uppercase()})
        NetworkList(section,""){person->peer=person;go(6)}
        return
    }
    Title(labels[panel])
    if(panel==3)Panel{
        Text("Tap + in Chat to attach a file or photo directly. Tap the name to review text. Online AI uses your attachments when you send a question.")
        Text("Choose Translate for text and Voice for speech. Network services have shared limits. Language packs are optional.")
        Text("Allow microphone access in Android settings. Try system recognition if an offline voice is unavailable.")
        Act("Language packs"){page="packs"}
    }
    if(panel==4)Panel{Logo(76.dp);Title("BHSHAI Connect "+BuildConfig.VERSION_NAME);Note("Multilingual study assistant · Supabase · Kilo · OVHcloud · Tavily · Open-Meteo · Google Translate · Android speech · PDFBox. Verify generated answers before use.")}
    if(panel==0)Panel{
        photo?.let{Image(it.asImageBitmap(),tr("Profile"),Modifier.size(110.dp).clip(CircleShape))}
        Note("Profile photos are visible to signed-in users in search and chats. Blocked accounts cannot view yours.")
        Strip{
            Act("Choose photo"){pick.launch("image/*")}
            if(photo!=null)Act("Remove"){work{call("photo","DELETE");refresh(true)}}
        }
        Strip{listOf("Student","Professional","General").forEach{r->FilterChip(profile.str("role")==r,{profile=JSONObject(profile.toString()).put("role",r)},{Text(tr(r))})}}
        listOf("name","location","education","institution","department","year","interests","goals").forEach{k->
            Field(k.replaceFirstChar{it.uppercase()},profile.str(k)){profile=JSONObject(profile.toString()).put(k,it)}
        }
        Act("Save profile",true){work{
            require(verifiedEmail.let{it==""||android.util.Patterns.EMAIL_ADDRESS.matcher(it).matches()}){"Check email."}
            call("profile","PUT",profile);saveLocal();notice="Profile saved"
        }}
    }
    if(panel==1)Panel{
        Choose("App language",ui){setLanguage(it)}
        Choose("Answer language",if(autoAnswer)"auto" else answer,true){autoAnswer=it=="auto";if(!autoAnswer)answer=it}
        fun set(k:String,v:String){prefs=JSONObject(prefs.toString()).put(k,v)}
        mapOf("style" to listOf("Simple","Detailed","Step by step"),"theme" to listOf("System","Light","Dark"),"font" to listOf("1.0","1.15","1.3"),"speed" to listOf("0.75","1.0","1.25")).forEach{(k,options)->
            Note(tr(k))
            Strip{options.forEach{v->FilterChip(prefs.str(k).ifEmpty{if(k=="speed")"1.0" else options.first()}==v,{set(k,v)},{Text(tr(v))})}}
        }
        Row(verticalAlignment=Alignment.CenterVertically){Switch(prefs.str("play")=="yes",{set("play",if(it)"yes" else "no")});Text("  Auto-play")}
        Act("Save preferences",true){work{set("ui",ui);set("autoAnswer",autoAnswer.toString());set("answer",answer);call("preferences","PUT",prefs);saveLocal();notice="Preferences saved"}}
    }
    if(panel==2)Panel{
        NetworkChoice()
        Note("Switching private mode clears open work and drafts. No new activity is saved in private mode. Explicit changes to your account still persist.")
        Row(verticalAlignment=Alignment.CenterVertically){Switch(privateMode,{enabled->resetContent();privateMode=enabled
            prefs=JSONObject(prefs.toString()).put("private",if(enabled)"yes" else "no")
            work{saveLocal();call("preferences","PUT",prefs)}},enabled=busy=="");Text("  "+tr("Private mode"))}
        Note((if(guest)"Phone" else "Hosted account")+" · "+items.size+" saved entries")
        WriteFile("Export account","application/json","json"){
            if(guest)obj("profile" to profile,"preferences" to prefs,"photoBase64" to avatar,"items" to JSONArray(items)).toString(2).toByteArray()
            else fetch("export")
        }
        val restore=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
            if(uri!=null&&!privateMode)work("Importing phone history…"){
                val extra=withContext(Dispatchers.IO){phoneHistory(app.readLimit(uri),items)}
                var done=0
                try{
                    for(row in extra){
                        val payload=obj("request_id" to row.str("request_id"),"title" to row.str("title").take(120),"kind" to row.str("kind"),"target" to row.str("language"),"data" to row.getJSONObject("data"))
                        val saved=call("entries","POST",payload)
                        if(row.optBoolean("favorite"))call("favorites/"+saved.str("id")+"?value=true","PUT")
                        done++
                    }
                    notice="Imported "+done+" new items."
                }finally{refresh()}
            }
        }
        Note("Choose an old BHSHAI JSON export to copy saved activity to this account. This uploads its history, including saved document text.")
        Act("Import phone history",enabled=!privateMode){restore.launch(arrayOf("application/json","text/plain","application/octet-stream"))}
        Strip{
            Act("Reconnect"){work{refresh(true)}}
            Act("Clear phone cache"){work{shelf.wipe();cacheFile().delete();items=emptyList();resetContent();notice="Cache cleared"}}
        }
        Field("Current password",password,true){password=it}
        Field("New password",next,true){next=it}
        Act("Change password",enabled=password!=""&&next.length>=8){work{
            call("password","POST",obj("current" to password,"password" to next));forget()
        }}
        Strip{
            Act("Sign out"){logout(false)}
            Act("Sign out everywhere"){logout(true)}
        }
        Act("Delete account",enabled=password!=""){deleting=true}
        if(deleting)Confirm("Permanently delete this account, history, follows and messages for both sides?",{deleting=false}){
            deleting=false;work{call("account","DELETE",obj("current" to password));forget()}
        }
    }
}
@Composable fun Model.Packs(){
    Title(tr("Language packs"))
    Panel{
        Title("Chat service")
        NetworkChoice()
    }
    Note("Optional multilingual Qwen3 models for chat and translation. Downloads use Hugging Face, with no account or paid endpoint. Both models use Apache 2.0. Keep extra space for temporary files. Results vary by language.")
    val version=packVersion
    models.forEachIndexed{i,p->
        val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->if(uri!=null)install(i,uri)}
        Panel{
            val present=remember(version,i){modelFile(i).isFile}
            Text(p.title+if(present&&selectedAI==i&&!live)" · Active" else "")
            Note(if(i==0)"614 MB · Allow 750 MB free. Best for smaller phones." else "2.28 GB · Allow 2.5 GB free. Requires more memory. Try this for multilingual questions.")
            Note(p.url.substringAfterLast("/"))
            Strip{
                if(present){
                    if(selectedAI!=i||live)Act("Use offline"){chooseModel(i);chooseNetwork("local")}
                    Act("Remove"){if(modelFile(i).delete()){packVersion++;chooseModel(if(modelFile(1-i).exists())1-i else i)}}
                }else{
                    Act("Download"){install(i)}
                    Act("Import file"){picker.launch(arrayOf("*/*"))}
                }
            }
        }
    }
    Panel{
        Title("Translation pack")
        Note("Meta NLLB-200 distilled 600M · quantized by Xenova · 908 MB. Allow 1.1 GB free. For noncommercial study and research only under CC BY-NC 4.0. Download from Hugging Face. Uses your phone’s CPU. Accuracy varies. Avoid sensitive or official translations.")
        val ctx=androidx.compose.ui.platform.LocalContext.current
        Act("License and attribution"){ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse("https://huggingface.co/facebook/nllb-200-distilled-600M")))}
        if(remember(version){hasMT()}){
            Act(if(useMT)"Disable translation pack" else "Enable translation pack"){enableTranslation(!useMT)}
            Act("Remove pack"){enableTranslation(false);mtDir().deleteRecursively();packVersion++}
        }else Act("Download for noncommercial study",true){installMT()}
    }
    Title("Language support")
    Note("Multilingual chat is included. First use of translation may download language data. Check translations before relying on them. Offline speech requires Android 12+ and a matching installed language. For scans, download Tesseract 3.04 data from GitHub under Apache 2.0. Digital PDF text needs no pack.")
    var filter by remember{mutableStateOf("")}
    Field("Find language",filter){filter=it}
    languages.filter{it.name.contains(filter,true)||it.native.contains(filter,true)||it.tag.contains(filter,true)}.forEach{l->
        Panel{
            Text(l.native+" · "+l.name)
            val tag=l.tag
            val uiState=when{tag=="en"->"English";packs.has(tag)->"Partial · unreviewed";else->"English fallback"}
            Note("UI · $uiState")
            Note(if(live)"Chat · Online" else "Chat · Offline")
            Note("Translation both ways · "+when{useMT&&codes.has(tag)->"NLLB · experimental";fastPair("en",tag)||tag=="en"->"ML Kit";installed->"Qwen · experimental";codes.has(tag)->"Install translation pack";else->"Requires Qwen"})
            Note("Speech input · "+if(canListen())"Check installed language" else "Unavailable")
            Note("Offline voice · "+if(voice(tag)!=null)"Installed" else "Unavailable")
            when {
                bundledScan(tag)->Note("OCR · Included")
                !ocrSizes.has(l.ocr)->Note("OCR · Unavailable for this language")
                ocrFile(l.ocr).isFile->Act("Remove OCR"){ocrFile(l.ocr).delete();packVersion++}
                else->Act("Install OCR · "+((ocrSizes.getLong(l.ocr)+999999)/1000000)+" MB"){install(0,ocr=l.ocr)}
            }
        }
    }
}
