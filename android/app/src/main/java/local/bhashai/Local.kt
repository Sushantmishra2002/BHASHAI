package local.bhashai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import java.io.IOException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

val Context.settings by preferencesDataStore("settings")
@Entity
data class Snapshot(@PrimaryKey val owner:String,val sealedData:String)
@Dao interface Shelf {
    @Query("SELECT * FROM Snapshot WHERE owner=:id") suspend fun read(id:String):Snapshot?
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun put(item:Snapshot)
    @Query("DELETE FROM Snapshot") suspend fun wipe()
}
@Database(entities=[Snapshot::class],version=1,exportSchema=false)
abstract class Vault:RoomDatabase(){abstract fun shelf():Shelf}

object Key {
    private val key by lazy {
        val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        store.getKey("BHASHAI",null) as? SecretKey ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("BHASHAI",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build())
            generateKey()
        }
    }
    fun wrap(data:String):String {
        val c=Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE,key)
        return Base64.encodeToString(c.iv+c.doFinal(data.toByteArray()),Base64.NO_WRAP)
    }
    fun open(s:String):String {
        val data=Base64.decode(s,Base64.NO_WRAP)
        val c=Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,data,0,12))
        return String(c.doFinal(data,12,data.size-12),Charsets.UTF_8)
    }
}
fun obj(vararg fields:Pair<String,Any?>)=JSONObject().apply{fields.forEach{put(it.first,it.second)}}
fun JSONArray.rows()=List(length()){getJSONObject(it)}
fun JSONObject.str(k:String)=if(isNull(k)) "" else optString(k)
class Failure(val status:Int,msg:String):IOException(msg)
val HOST=BuildConfig.API_BASE
open class Link {
    var token=""
    private val client=OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).connectTimeout(12,TimeUnit.SECONDS).readTimeout(45,TimeUnit.SECONDS).build()
    fun stop(){client.dispatcher.cancelAll()}
    open fun bytes(path:String,method:String="GET",json:JSONObject?=null):ByteArray {
        require(path.isNotEmpty()&&!path.contains("..")&&!path.startsWith("/"))
        val body=if(json!=null||method in listOf("POST","PUT"))(json?:obj()).toString().toRequestBody("application/json".toMediaType()) else null
        val request=Request.Builder().url(HOST+"/v1/"+path).method(method,body).header("User-Agent","BHSHAI/3.6.0 (Android)").apply{
            if(token.isNotEmpty())header("Authorization","Bearer $token")
        }.build()
        client.newCall(request).apply{if(path.startsWith("calls/"))timeout().timeout(10,TimeUnit.SECONDS)}.execute().use{r->
            val b=r.body?:throw IOException()
            if(r.isRedirect||b.contentType()?.subtype=="html" || (!r.isSuccessful&&b.contentType()?.subtype!="json"))
                throw Failure(403,"The account service is temporarily unavailable. Please try again.")
            if(!r.isSuccessful)throw Failure(r.code,runCatching{JSONObject(b.string()).getString("detail")}.getOrDefault("Service error "+r.code))
            return b.bytes()
        }
    }
}
