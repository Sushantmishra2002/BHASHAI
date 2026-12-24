package local.bhashai
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.material3.Text
import androidx.compose.ui.unit.sp
import com.google.android.gms.tasks.Task
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.*
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import kotlinx.coroutines.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

suspend fun <T> Task<T>.completeTask(msg:String):T=suspendCancellableCoroutine{cc->
    addOnCompleteListener{r->if(cc.isActive){if(r.isSuccessful)cc.resume(r.result) else cc.resumeWithException(IllegalStateException(msg))}}
}
fun scriptGuess(text:String):String{
    val s=" "+text.lowercase().replace(Regex("[^\\p{L}\\p{M}]+")," ")+" "
    if(s.trim() in setOf("hi","hello","thanks","please","good morning","thank you")||s.startsWith(" what is ")||s.startsWith(" how do ")||s.startsWith(" explain "))return "en"
    val clues=mapOf(
        "mai" to "अछि छी अहाँ हमर हमरा हमसभ केँ मे सँ लेल छल छथि करैत सभ जाइत",
        "ne" to "म मेरो मलाई तपाईं हामी हाम्रो यो त्यो छ छन् छु जान्छु जान्छ भोलि आजको बाट मा र गर्न गर्छु हुन्छ नेपाली",
        "hi" to "मैं मुझे मेरा मेरी अपने हम हमारी है हैं हूँ आप आपका कैसे रही रहा रहे था होगी और को में जाना जाता क्या के लिए यह",
        "mr" to "मला माझे आहे आहेत मी तुम्ही आणि मराठी माझा माझी",
        "hi-Latn" to "mera meri mujhe tum aap hai hain nahi kaise kya karna chahiye kal",
        "ne-Latn" to "mero malai timi tapai chha cha chhu xu huncha pani maile",
        "mai-Latn" to "aham ahan achhi chhi hamra hamar bhel")
    val scores=clues.mapValues{(_,words)->words.split(" ").count{s.contains(" $it ")}}.entries.sortedByDescending{it.value}
    val first=scores[0]
    if(first.value>=2&&first.value>scores[1].value)return first.key.substringBefore("-")
    if(first.value==1&&scores[1].value==0&&listOf("अछि","छी","भोलि","मलाई","हूँ","छु","है","आहे").any{s.contains(" $it ")})return first.key
    if(text.any{it.code in 0x3040..0x30ff})return "ja"
    if(text.count{it.isLetter()}<3)return ""
    val counts=mapOf("ta" to 0xb80..0xbff,"te" to 0xc00..0xc7f,"ml" to 0xd00..0xd7f,"kn" to 0xc80..0xcff,"ko" to 0xac00..0xd7af,"gu" to 0xa80..0xaff,"pa" to 0xa00..0xa7f,"th" to 0xe00..0xe7f)
    return counts.entries.firstOrNull{(_,range)->text.count{it.code in range}>=3}?.key.orEmpty()
}
fun langCode(tag:String)=if(tag=="zh-Hans")"zh" else tag
private val fastLanguages="en bn gu hi kn mr ta te ur ja ko zh es fr de pt ar ru it id tr th".split(" ").toSet()
fun fastPair(from:String,to:String)=from!=to&&langCode(from) in fastLanguages&&langCode(to) in fastLanguages
class LanguageEngine {
    private var detector:com.google.mlkit.nl.languageid.LanguageIdentifier?=null
    private var client:com.google.mlkit.nl.translate.Translator?=null
    private var pair=""
    private val recent=object:LinkedHashMap<String,String>(24,.75f,true){
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,String>?)=size>24
    }
    fun clear(){client?.close();client=null;detector?.close();detector=null;recent.clear();pair=""}
    suspend fun identify(q:String):String{
        val clean=q.take(500)
        val hint=scriptGuess(clean)
        if(hint!="")return hint
        if(clean.count{it.isLetter()}<4)return ""
        val d=detector?:LanguageIdentification.getClient().also{detector=it}
        val list=withTimeoutOrNull(2200L){d.identifyPossibleLanguages(clean).completeTask("Choose the source language manually.")}?:return ""
        val best=list.maxByOrNull{it.confidence}?:return ""
        if(best.confidence<(if(clean.any{it.code in 0x900..0x97f}).90f else .68f)||best.languageTag=="und")return ""
        return if(best.languageTag.startsWith("zh"))"zh-Hans" else best.languageTag
    }
    suspend fun translate(m:Model,input:String,src:String,dst:String):String{
        val key="$src/$dst"
        val cacheKey=key+"\n"+input
        if(!m.privateMode)recent[cacheKey]?.let{return it}
        if(pair!=key||client==null){
            client?.close()
            client=com.google.mlkit.nl.translate.Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(langCode(src)).setTargetLanguage(langCode(dst)).build())
            pair=key
        }
        val engine=client!!
        m.busy="Preparing $src → $dst · Checking language files…"
        withTimeout(120000L){engine.downloadModelIfNeeded(DownloadConditions.Builder().build()).completeTask("Could not load language files. Check storage and internet, or install the research pack.")}
        val result=StringBuilder()
        for((i,line) in input.split("\n").withIndex()){
            if(i!=0)result.append('\n')
            for(part in splitText(line)){
                currentCoroutineContext().ensureActive()
                if(part.isBlank()){result.append(part);continue}
                m.busy="Translating offline…"
                val value=withTimeout(18000L){engine.translate(part.trim()).completeTask("Translation failed. Check the selected languages or try a shorter passage.")}
                check(value.isNotBlank()){"Empty translation. Check the source language."}
                result.append(part.takeWhile{it.isWhitespace()}).append(value).append(part.takeLastWhile{it.isWhitespace()})
            }
        }
        val str=result.toString()
        if(!m.privateMode&&input.length<=2000)recent[cacheKey]=str
        return str
    }
}
@Composable fun Credit(){Image(painterResource(R.drawable.translation_credit),"Powered by Google Translate",Modifier.background(Color.White).padding(4.dp).width(158.dp))}
fun bundledScan(tag:String)=tag in listOf("en","fr","es","de","id","pt","it","ja","tr")
suspend fun recognizeImage(b:Bitmap,tag:String):String{
    val reader=if(tag=="ja")TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build()) else TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try{return withTimeout(30000L){reader.process(InputImage.fromBitmap(b,0)).completeTask("Could not recognize this scan. Check orientation and choose a sharper image.").text}}
    finally{reader.close();b.recycle()}
}
