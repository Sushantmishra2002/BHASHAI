package local.bhashai

import android.app.Application
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.webrtc.*

/** A single, audio-only Unified Plan connection. Signaling carries complete SDP including ICE. */
class AudioPeer(private val app:Application,private val changed:(PeerConnection.PeerConnectionState)->Unit) {
    companion object {
        @Volatile private var initialized=false
        @Synchronized private fun initialize(app:Application){
            if(initialized)return
            PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(app)
                .setEnableInternalTracer(false).createInitializationOptions())
            initialized=true
        }
    }
    private var factory:PeerConnectionFactory?=null
    private var peer:PeerConnection?=null
    private var source:AudioSource?=null
    private var track:AudioTrack?=null
    private val gathered=CompletableDeferred<Unit>()
    private val listener=object:PeerConnection.Observer{
        override fun onConnectionChange(state:PeerConnection.PeerConnectionState){changed(state)}
        override fun onIceGatheringChange(state:PeerConnection.IceGatheringState){
            if(state==PeerConnection.IceGatheringState.COMPLETE)gathered.complete(Unit)
        }
        override fun onSignalingChange(state:PeerConnection.SignalingState){}
        override fun onIceConnectionChange(state:PeerConnection.IceConnectionState){}
        override fun onIceConnectionReceivingChange(receiving:Boolean){}
        override fun onIceCandidate(candidate:IceCandidate){}
        override fun onIceCandidatesRemoved(candidates:Array<out IceCandidate>){}
        override fun onAddStream(stream:MediaStream){}
        override fun onRemoveStream(stream:MediaStream){}
        override fun onDataChannel(data:DataChannel){}
        override fun onRenegotiationNeeded(){}
    }
    fun open(){
        initialize(app)
        val f=PeerConnectionFactory.builder().createPeerConnectionFactory()
        factory=f
        val servers=listOf("stun:stun.l.google.com:19302","stun:stun.cloudflare.com:3478")
            .map{PeerConnection.IceServer.builder(it).createIceServer()}
        val config=PeerConnection.RTCConfiguration(servers).apply{
            sdpSemantics=PeerConnection.SdpSemantics.UNIFIED_PLAN
        }
        val pc=checkNotNull(f.createPeerConnection(config,listener))
        peer=pc
        val audio=f.createAudioSource(MediaConstraints())
        source=audio
        val mic=f.createAudioTrack("bhshai-voice",audio)
        track=mic
        pc.addTrack(mic,listOf("voice"))
    }
    private class Description:SdpObserver{
        val done=CompletableDeferred<SessionDescription?>()
        override fun onCreateSuccess(s:SessionDescription){done.complete(s)}
        override fun onSetSuccess(){done.complete(null)}
        override fun onCreateFailure(error:String){done.completeExceptionally(IllegalStateException("Cannot start audio"))}
        override fun onSetFailure(error:String){done.completeExceptionally(IllegalStateException("Cannot connect audio"))}
    }
    private suspend fun describe(block:(SdpObserver)->Unit)=withTimeout(7000){
        val result=Description();block(result);result.done.await()
    }
    suspend fun local(offer:Boolean):String {
        val pc=checkNotNull(peer)
        val desc=checkNotNull(describe{if(offer)pc.createOffer(it,MediaConstraints()) else pc.createAnswer(it,MediaConstraints())})
        describe{pc.setLocalDescription(it,desc)}
        // Use a finite wait so unreachable STUN servers don't stall LAN calls.
        withTimeoutOrNull(4800){gathered.await()}
        check(peer===pc)
        val s=pc.localDescription.description
        check(s.contains("a=candidate:"))
        return s
    }
    suspend fun remote(text:String,offer:Boolean){
        val type=if(offer)SessionDescription.Type.OFFER else SessionDescription.Type.ANSWER
        describe{checkNotNull(peer).setRemoteDescription(it,SessionDescription(type,text))}
    }
    fun mute(value:Boolean){track?.setEnabled(!value)}
    fun dispose(){
        peer?.dispose();peer=null
        track?.dispose();track=null
        source?.dispose();source=null
        factory?.dispose();factory=null
    }
}
