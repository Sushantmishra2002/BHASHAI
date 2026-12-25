package local.bhashai

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.pm.PackageManager
import android.os.*
import android.webkit.*
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import org.json.JSONObject

/** System WebView handles WebRTC in its renderer. No remote document or script is loaded. */
class AudioPeer(private val app:Application,private val changed:(String)->Unit) {
    private val main=Handler(Looper.getMainLooper())
    private val ready=CompletableDeferred<Unit>()
    private val local=CompletableDeferred<String>()
    private val remote=CompletableDeferred<Unit>()
    var view by mutableStateOf<WebView?>(null)
        private set
    private var started=false
    private val origin="https://appassets.androidplatform.net"
    inner class Bridge {
        @JavascriptInterface fun event(kind:String,value:String){
            main.post {
                if(view!=null)when(kind){
                    "ready"->ready.complete(Unit)
                    "local"->local.complete(value)
                    "remote"->remote.complete(Unit)
                    "connected","disconnected","failed","closed"->changed(kind)
                }
            }
        }
    }
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun open(){
        val w=WebView(app)
        w.settings.apply{
            allowFileAccess=false;allowContentAccess=false
            javaScriptEnabled=true;mediaPlaybackRequiresUserGesture=false
            blockNetworkLoads=true
        }
        w.webViewClient=object:WebViewClient(){
            override fun shouldOverrideUrlLoading(v:WebView,r:WebResourceRequest)=true
            override fun onRenderProcessGone(v:WebView,d:RenderProcessGoneDetail):Boolean{
                if(view===v){view=null;changed("failed");main.post{runCatching{destroy(v)}}}
                return true
            }
        }
        w.webChromeClient=object:WebChromeClient(){
            override fun onPermissionRequest(r:PermissionRequest){
                val mic=PermissionRequest.RESOURCE_AUDIO_CAPTURE
                if(view===w&&r.origin.toString().trimEnd('/')==origin&&r.resources.toList()==listOf(mic)
                    &&app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)
                    r.grant(arrayOf(mic)) else r.deny()
            }
        }
        w.addJavascriptInterface(Bridge(),"Voice")
        val html=app.assets.open("voice.html").bufferedReader().use{it.readText()}
        w.addOnAttachStateChangeListener(object:android.view.View.OnAttachStateChangeListener{
            override fun onViewAttachedToWindow(v:android.view.View){
                if(!started&&view===w){started=true;w.loadDataWithBaseURL(origin+"/voice/",html,"text/html","UTF-8",null)}
            }
            override fun onViewDetachedFromWindow(v:android.view.View){}
        })
        view=w
        withTimeout(12000){ready.await()}
    }
    suspend fun local(offer:Boolean):String{
        checkNotNull(view).evaluateJavascript("describe($offer)",null)
        return withTimeout(12000){local.await()}.also{check(it.contains("a=candidate:"))}
    }
    suspend fun remote(text:String,offer:Boolean){
        checkNotNull(view).evaluateJavascript("receive("+JSONObject.quote(text)+",$offer)",null)
        withTimeout(7000){remote.await()}
    }
    fun mute(value:Boolean){view?.evaluateJavascript("mute($value)",null)}
    private fun destroy(w:WebView){
        (w.parent as? android.view.ViewGroup)?.removeView(w)
        w.destroy()
    }
    fun dispose(){
        val w=view?:return
        view=null
        w.removeJavascriptInterface("Voice")
        runCatching{w.evaluateJavascript("if(typeof closeAudio==='function')closeAudio()",null)}
        main.postDelayed({runCatching{destroy(w)}},150)
    }
}
