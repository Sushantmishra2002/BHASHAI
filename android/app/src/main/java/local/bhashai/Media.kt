package local.bhashai

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.speech.*
import android.net.Uri
import android.text.StaticLayout
import android.text.TextPaint
import android.text.Layout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import org.json.*
import java.io.*

fun Context.readLimit(uri:Uri):ByteArray{
    val result=ByteArrayOutputStream()
    contentResolver.openInputStream(uri)!!.use{input->
        val buf=ByteArray(16384)
        while(true){
            val n=input.read(buf)
            if(n<0)break
            require(result.size()+n<=12582912){"Files must fit in 12 MiB."}
            result.write(buf,0,n)
        }
    }
    return result.toByteArray()
}
fun makePdf(text:String):ByteArray{
    val doc=PdfDocument()
    val paint=TextPaint(Paint.ANTI_ALIAS_FLAG).apply{textSize=13f;color=android.graphics.Color.BLACK}
    val layout=StaticLayout.Builder.obtain(text,0,text.length,paint,511).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(4f,1f).setIncludePad(true).build()
    var start=0;var count=0
    try{
        while(start<layout.lineCount){
            val top=layout.getLineTop(start)
            var end=start+1
            while(end<layout.lineCount && layout.getLineBottom(end)-top<750)end++
            val page=doc.startPage(PdfDocument.PageInfo.Builder(595,842,++count).create())
            val c=page.canvas
            c.save();c.translate(42f,42f);c.clipRect(-4,0,515,layout.getLineBottom(end-1)-top)
            c.translate(0f,-top.toFloat());layout.draw(c);c.restore()
            c.drawText("BHSHAI     /     $count",42f,817f,paint)
            doc.finishPage(page);start=end
        }
        return ByteArrayOutputStream().apply{doc.writeTo(this)}.toByteArray()
    }finally{doc.close()}
}
@Composable fun Model.WriteFile(label:String,mime:String,name:String,content:suspend ()->ByteArray){
    val picker=rememberLauncherForActivityResult(CreateDocument(mime)){uri->
        if(uri!=null)work("Exporting…"){
            withContext(Dispatchers.IO){
                val bytes=content()
                app.contentResolver.openOutputStream(uri,"wt")!!.use{it.write(bytes)}
            };notice="Export saved"
        }
    }
    Act(label){picker.launch("BHSHAI.$name")}
}
fun Model.canListen()=android.os.Build.VERSION.SDK_INT>=31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(app)
@Composable fun Model.Voice(go:(Int)->Unit){
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    LaunchedEffect(policy,privateMode){if(policy=="yes"&&!privateMode&&busy.isBlank())net.prepareTranslation()}
    var capture by remember{mutableStateOf<VoiceCapture?>(null)}
    var rec by remember{mutableStateOf<SpeechRecognizer?>(null)}
    var paused by remember{mutableStateOf(false)}
    var seconds by remember{mutableIntStateOf(0)}
    var samples by remember{mutableStateOf(listOf<Float>())}
    var level by remember{mutableFloatStateOf(0f)}
    var system by remember{mutableStateOf(!canListen())}
    var options by remember{mutableStateOf(false)}
    var two by remember{mutableStateOf(false)}
    var before by remember{mutableStateOf("")}
    var prefix by remember{mutableStateOf("")}
    val owner=LocalLifecycleOwner.current
    fun release(){
        val s=rec;rec=null;s?.cancel();s?.destroy()
    }
    fun finish(save:Boolean){
        if(!recording)return
        capture?.let{it.stop(!save);return}
        if(save&&!paused&&rec!=null){rec?.stopListening();return}
        release();recording=false;paused=false
        if(!save)transcript=before
    }
    fun start(resume:Boolean=false){
        if(live&&cloudMic){
            if(policy!="yes"){notice="Allow online voice first.";return}
            if(recording||busy.isNotEmpty())return
            val active=VoiceCapture()
            val inputTag=source
            before=transcript;transcript="";voiceResult=obj();detected=""
            seconds=0;samples=emptyList();paused=false;tts?.stop()
            capture=active;recording=true
            scope.launch{
                try{
                    val wave=active.capture{level=it}
                    if(wave==null||active.discarded){transcript=before;return@launch}
                    work("Recognizing speech…"){
                        val (spoken,text)=net.transcribe(wave,inputTag)
                        transcript=text
                        detected=if(source!="auto")source else languages.firstOrNull{it.tag==spoken}?.tag.orEmpty()
                        if(dictate){question=text;dictate=false}
                        else translateNow("voice")
                    }
                }catch(e:CancellationException){throw e}
                catch(e:Exception){notice=if(e is IllegalStateException)e.message.orEmpty() else "Check microphone access or try Android speech."}
                finally{capture=null;recording=false;paused=false;level=0f}
            }
            return
        }
        if(system&&!SpeechRecognizer.isRecognitionAvailable(ctx)){
            notice="Enable a speech service in Android or use keyboard dictation below.";return
        }
        detected=""
        if(!resume){before=transcript;seconds=0;samples=emptyList();prefix="";transcript="";voiceResult=obj()}else prefix=transcript.trim()+" "
        paused=false;tts?.stop()
        runCatching{
            val s=if(system)SpeechRecognizer.createSpeechRecognizer(ctx) else SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
            rec=s;recording=true
            s.setRecognitionListener(object:RecognitionListener{
                override fun onReadyForSpeech(params:android.os.Bundle?){}
                override fun onBeginningOfSpeech(){}
                override fun onBufferReceived(buffer:ByteArray?){}
                override fun onEvent(eventType:Int,params:android.os.Bundle?){}
                override fun onEndOfSpeech(){level=0f}
                override fun onRmsChanged(rmsdB:Float){level=((rmsdB+2f)/14f).coerceIn(0f,1f)}
                override fun onError(error:Int){
                    if(rec!==s)return
                    release();recording=false;paused=false
                    if(transcript.isEmpty())transcript=before
                    notice=when(error){
                        12,13->"Speech language missing. Try system recognition or change the spoken language."
                        6,7->"No clear speech heard. Retry in a quieter place."
                        9->"Allow microphone access or type below."
                        else->"Recognition interrupted. Try system speech, check the connection or type below."
                    }
                }
                override fun onLanguageDetection(results:android.os.Bundle){
                    if(rec===s&&source=="auto"&&android.os.Build.VERSION.SDK_INT>=34)detected=results.getString(SpeechRecognizer.DETECTED_LANGUAGE).orEmpty().substringBefore("-")
                }
                override fun onPartialResults(results:android.os.Bundle?){
                    if(rec!==s)return
                    results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let{transcript=prefix+it}
                }
                override fun onResults(results:android.os.Bundle?){
                    if(rec!==s)return
                    onPartialResults(results);release();recording=false;paused=false
                    if(transcript.isNotBlank()){
                        if(dictate){question=transcript;dictate=false}
                        else translate("voice")
                    }else notice="No speech detected. Try recording again."
                }
            })
            s.startListening(android.content.Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply{
                if(source!="auto")putExtra(RecognizerIntent.EXTRA_LANGUAGE,source)
                else if(android.os.Build.VERSION.SDK_INT>=34)putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION,true)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,!system)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true)
            })
        }.onFailure{release();recording=false;transcript=before;notice="Speech service did not start. Try a different service or type below."}
    }
    val mic=rememberLauncherForActivityResult(RequestPermission()){if(it)start()else notice="Microphone unavailable. Edit the transcript below."}
    fun begin(){
        if(busy!=""||recording)return
        authorize{if(ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)start() else mic.launch(Manifest.permission.RECORD_AUDIO)}
    }
    DisposableEffect(owner){
        val ob=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_STOP)finish(false)}
        owner.lifecycle.addObserver(ob)
        onDispose{owner.lifecycle.removeObserver(ob);finish(false)}
    }
    LaunchedEffect(recording,paused){
        var ticks=0
        while(recording&&!paused){
            delay(100);samples=(samples+level).takeLast(50)
            if(++ticks%10==0)seconds++
            if(seconds>=120){finish(false);notice="Recording timed out. Try a shorter sentence.";break}
        }
    }

    if(!recording){
        PairPicker(!two){val old=if(source=="auto")detected else source;source=target;target=old;detected="";voiceResult=obj();transcript=""}
        Panel{
            if(two)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                Act("Mic · $source"){begin()}
                Act("Mic · $target"){val t=target;target=source;source=t;begin()}
            }else{
                Column(Modifier.fillMaxWidth().padding(vertical=10.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)){
                    FilledIconButton({begin()},enabled=busy.isEmpty(),modifier=Modifier.size(74.dp)){
                        Icon(androidx.compose.ui.res.painterResource(R.drawable.microphone),"Microphone",Modifier.size(32.dp))
                    }
                    TextButton({begin()},enabled=busy.isEmpty()){Text(if(transcript.isBlank())"Start recording" else "Record again")}
                }
            }
            if(live&&cloudMic)Note("Speak until you pause. Up to 60 seconds of audio go to Kilo for transcription.")
            if((!live||!cloudMic)&&system)Note("Your Android speech service may send audio to its provider. You can type below instead.")
            if((!live||!cloudMic)&&source=="auto")Note("Uses the device language if automatic recognition is unavailable.")
            HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().clickable{options=!options}.heightIn(min=44.dp),verticalAlignment=Alignment.CenterVertically){
                Text("Voice settings",Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                Text(if(options)"Hide" else "Show",color=MaterialTheme.colorScheme.primary)
            }
            if(options){
                if(live)Row(verticalAlignment=Alignment.CenterVertically){
                    Text("Online voice detection",Modifier.weight(1f))
                    Switch(cloudMic,{cloudMic=it},enabled=busy.isEmpty())
                }
                if((!live||!cloudMic)&&canListen())Row(verticalAlignment=Alignment.CenterVertically){
                    Text("Use system recognition",Modifier.weight(1f))
                    Switch(system,{system=it})
                }
                if(!dictate){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text("Speak translations",Modifier.weight(1f))
                        Switch(prefs.str("voiceplay")!="off",{prefs=JSONObject(prefs.toString()).put("voiceplay",if(it)"on" else "off")})
                    }
                    Strip{listOf("0.75","1.0","1.25").forEach{v->FilterChip(prefs.str("speed").ifEmpty{"1.0"}==v,{prefs=JSONObject(prefs.toString()).put("speed",v)},{Text(v+"×")})}}
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text("Two-person conversation",Modifier.weight(1f))
                        Switch(two,{two=it;if(it&&source=="auto")source="en"})
                    }
                }
            }
        }
    }else{
        Text("$source · "+seconds+if(capture==null)" s / 120 s" else " s / 60 s")
        val color=MaterialTheme.colorScheme.secondary
        Canvas(Modifier.fillMaxWidth().height(90.dp)){
            samples.forEachIndexed{i,v->
                val x=i*size.width/50;val h=2+v*size.height*.47f
                drawLine(color,Offset(x,center.y-h),Offset(x,center.y+h),5f)
            }
        }
        Strip{
            Act(if(paused)"Resume" else "Pause"){
                if(capture!=null){paused=!paused;capture?.pause=paused} else if(paused)start(true) else {release();paused=true;level=0f}
            }
            Act("Stop"){finish(true)}
            Act("Cancel"){finish(false)}
        }
    }
    if(detected.isNotEmpty())Note("Detected · "+language(detected))
    if(recording||busy.isNotEmpty())Text(transcript) else Field("Edit transcript",transcript,lines=3){transcript=it;detected="";voiceResult=obj()}
    if(transcript.isNotBlank())Act("Ask AI",false,!recording){question=transcript;go(1)}
    if(dictate)return
    if(!recording&&!live)TranslationSetup()
    Act("Translate",true,!recording && transcript.isNotBlank()){translate("voice")}
    if(voiceResult.has("output")){
        Panel{
            Note(voiceResult.str("route")+" · "+voiceResult.str("provider"))
            Text(voiceResult.str("text"));val out=voiceResult.str("output")
            SelectionContainer{Text(out)}
            if(voiceResult.str("provider")=="Google Translate")Credit()
            Tools(out,voiceResult.str("route").substringAfterLast(" ")){question=out;go(1)}
        }
    }
    if(two)dialogue.forEachIndexed{i,s->Text("Turn "+(i+1)+" · "+s)}
}
@Composable fun Model.Documents(go:(Int)->Unit){
    var translated by remember{mutableStateOf(false)}
    val pick=rememberLauncherForActivityResult(OpenMultipleDocuments()){uris->if(uris.isNotEmpty())work("Reading files…"){
        require(uris.size<=6){"Select up to six files."}
        val additions=withContext(Dispatchers.IO){
            var size=0
            uris.map{uri->
                val name=app.contentResolver.query(uri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0) else null}?:"Attachment"
                val data=app.readLimit(uri);size+=data.size;require(size<=12582912){"Choose files totaling up to 12 MiB."}
                name to data
            }
        }
        attachFiles(additions)
    }}
    val shot=remember{File(app.cacheDir,"capture/photo.jpg")}
    val camera=rememberLauncherForActivityResult(TakePicture()){ok->
        if(ok)work("Reading image…"){
            try{val image=withContext(Dispatchers.IO){require(shot.length() in 1L..12582912L){"Photo limit is 12 MiB."};shot.readBytes()};attachFiles(listOf("Camera.jpg" to image))}finally{shot.delete()}
        }else shot.delete()
    }
    Note("Choose up to six files together. Up to 12 MiB, 30 pages and 80,000 characters. Your files will appear in Chat. Online tools receive them only when you send a question.")
    if(useDocument)Note("Choosing new files replaces the current attachment.")
    listOf("Upload image" to arrayOf("image/jpeg","image/png","image/webp"),"Upload PDF" to arrayOf("application/pdf"),"Upload Word document" to arrayOf("application/msword","application/vnd.openxmlformats-officedocument.wordprocessingml.document"),"Upload text file" to arrayOf("text/plain"),"Browse files" to arrayOf("*/*")).chunked(2).forEach{group->
        Strip{group.forEach{(label,types)->Act(label){pick.launch(types)}}}
    }
    Act("Take photo"){runCatching{shot.parentFile!!.mkdirs();shot.delete();camera.launch(androidx.core.content.FileProvider.getUriForFile(app,app.packageName+".camera",shot))}.onFailure{notice="No camera. Use the system file picker."}}
    if(images.isNotEmpty()){
        Note("Pictures and scans are included for this conversation. They are not kept in saved chats. Ask for translation or transcription in Chat.")
        images.forEach{picture->
            val bitmap=remember(picture){
                val b=java.util.Base64.getDecoder().decode(picture)
                BitmapFactory.decodeByteArray(b,0,b.size,BitmapFactory.Options().apply{inSampleSize=4})
            }
            bitmap?.let{Image(it.asImageBitmap(),"Attachment preview",Modifier.fillMaxWidth().heightIn(max=170.dp))}
        }
        Act("Back to chat",true){go(1)}
        Act("Remove attachment"){detach();go(1)}
        return
    }
    if(pages.isEmpty())return
    Title(attachmentName.ifBlank{"Attached text"})
    PrimaryAction("Back to chat",busy.isBlank()){useDocument=true;go(1)}
    PairPicker()
    Act("Remove attachment"){detach();go(1)}
    Note("Page "+(current+1)+" of "+pages.size)
    Strip{pages.indices.forEach{i->FilterChip(i==current,{current=i},{Text("Page "+(i+1))})}}
    Strip{Act("Original"){translated=false};Act("Translation"){translated=true}}
    val wide=androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp>=720
    if(wide&&translated)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(14.dp)){
        Box(Modifier.weight(1f)){SelectionContainer{Text(pages[current])}}
        Box(Modifier.weight(1f)){SelectionContainer{Text(docOut[current].ifEmpty{"Translate this page first."})}}
    }else if(!translated)Field("Review text",pages[current],lines=6){v->
        pages=pages.toMutableList().apply{set(current,v)}
        docOut=docOut.toMutableList().apply{set(current,"")}
    }else SelectionContainer{Text(docOut[current].ifEmpty{"Translate this page first."})}
    TranslationSetup()
    Strip{
        Act("Translate page",enabled=source!=target){translateDocs(listOf(current));translated=true}
        Act("Translate all",enabled=source!=target){translateDocs(pages.indices.toList());translated=true}
    }
    if(!privateMode)Act("Save corrections"){work{
        storeEntry("document",attachmentName.ifBlank{pages.first()},docId,target,obj("source" to source,"pages" to JSONArray(pages.mapIndexed{i,t->obj("text" to t,"output" to docOut[i])})))
        if(unsaved==null)notice="Document saved"
    }}
    Strip{listOf("Ask AI","Summary","Key takeaways","Study notes","Quiz","Correct grammar","Rewrite","Simplify").forEach{m->
        Act(m){mode=m;useDocument=true;question=when(m){"Ask AI"->"";"Correct grammar","Rewrite","Simplify"->"$m throughout the entire document." else->"Create $m from the document."};go(1)}
    }}
    if(translated&&(live||fastPair(source,target)&&!canTranslate(source,target)))Credit()
    Note("Export edited text")
    Strip{
        WriteFile("TXT","text/plain","txt"){pages.joinToString("\n\n").toByteArray()}
        WriteFile("PDF","application/pdf","pdf"){makePdf(pages.joinToString("\n\n"))}
        WriteFile("DOCX","application/vnd.openxmlformats-officedocument.wordprocessingml.document","docx"){makeDocx(pages.joinToString("\n\n"))}
    }
    if(docOut.any{it.isNotEmpty()}){
        Note("Export translation")
        val text=docOut.mapIndexed{i,s->"Page "+(i+1)+"\n"+s.ifEmpty{"[Untranslated]"}}.joinToString("\n\n")
        Tools(text,target)
        Strip{
            WriteFile("TXT","text/plain","txt"){text.toByteArray()}
            WriteFile("PDF","application/pdf","pdf"){makePdf(text)}
            WriteFile("DOCX","application/vnd.openxmlformats-officedocument.wordprocessingml.document","docx"){makeDocx(text)}
        }
    }
}
