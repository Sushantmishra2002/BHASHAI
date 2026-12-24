package local.bhashai

import android.graphics.*
import android.util.Base64
import org.json.*
import java.io.ByteArrayOutputStream

fun shrinkPhoto(raw:ByteArray):String {
    val options=BitmapFactory.Options().apply{inJustDecodeBounds=true;inSampleSize=1}
    BitmapFactory.decodeByteArray(raw,0,raw.size,options)
    require(options.outWidth>0&&options.outHeight>0){"Choose an image."}
    options.inJustDecodeBounds=false
    while(maxOf(options.outWidth,options.outHeight)/options.inSampleSize>1200)options.inSampleSize*=2
    val b=BitmapFactory.decodeByteArray(raw,0,raw.size,options)?:error("Invalid image.")
    val n=minOf(b.width,b.height)
    val scaled=Bitmap.createScaledBitmap(Bitmap.createBitmap(b,(b.width-n)/2,(b.height-n)/2,n,n),384,384,true)
    val out=ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG,85,out)
    return Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP)
}

fun Model.deviceCall(path:String,method:String,b:JSONObject):JSONObject{
    val base=path.substringBefore("?")
    val key=base.substringAfter("/")
    val query=android.net.Uri.parse("https://local.invalid/"+path)
    val flag=query.getQueryParameter("value")=="true"
    when(base.substringBefore("/")){
        "photo"->avatar=b.str("photo")
        "profile"->if(method=="PUT")profile=b
        "preferences"->prefs=b
        "history"->when(method){
            "DELETE"->items=if(base=="history")emptyList() else items.filter{it.str("id")!=key}
            "PUT"->items=items.map{if(it.str("id")==key)JSONObject(it.toString()).put("title",b.str("text")) else it}
        }
        "favorites"->items=items.map{if(it.str("id")==key)JSONObject(it.toString()).put("favorite",flag) else it}
        "shortlist"->prefs=JSONObject(prefs.toString()).put("saved-"+key,flag.toString())
        "colleges"->{
            val programs=listOf("B.E. Computer Science and Engineering","Computer Science and Engineering (AI & ML)").mapIndexed{i,course->
                obj("id" to "sece-$i","course" to course,"name" to "Sri Eshwar College of Engineering","location" to "Coimbatore, Tamil Nadu",
                    "url" to "https://sece.ac.in/programmes/","checked" to "2026-12-18","saved" to (prefs.str("saved-sece-$i")=="true"))
            }.filter{r->query.getQueryParameter("budget").isNullOrBlank() && listOf("q","course","location","exam","type").all{
                r.str(if(it=="q")"name" else it).contains(query.getQueryParameter(it).orEmpty(),true)
            }}
            return obj("items" to JSONArray(programs))
        }
        "entries","plans"->{
            val rid=b.str("request_id").ifBlank{fresh()}
            val prior=items.find{it.str("request_id")==rid}
            val entry=obj("id" to (prior?.str("id")?:fresh()),"request_id" to rid,"language" to b.str("target"),
                "updated" to System.currentTimeMillis(),"favorite" to (prior?.optBoolean("favorite")?:false),
                "title" to (prior?.str("title")?:b.str("title")),"kind" to if(base=="plans")"plan" else b.str("kind"),
                "data" to if(base=="plans")b else b.getJSONObject("data"))
            items=listOf(entry)+items.filter{it.str("request_id")!=rid}
        }
        else->error("This action needs a hosted account.")
    }
    return obj()
}

// Device exports never change credentials or settings. Skip duplicate request IDs.
fun phoneHistory(bytes:ByteArray,existing:List<JSONObject>):List<JSONObject>{
    val known=existing.map{it.str("request_id")}.toMutableSet()
    val entries=JSONObject(String(bytes,Charsets.UTF_8)).getJSONArray("items")
    require(entries.length()<=10000){"Select an export with at most 10,000 items."}
    return entries.rows().filter{r->
        val key=r.str("request_id")
        val data=r.getJSONObject("data")
        r.getLong("updated")
        val valid=when(r.str("kind")){
            "chat"->{
                val turns=data.getJSONArray("turns").rows()
                turns.isNotEmpty()&&turns.size%2==0&&turns.all{m->m.str("content").isNotEmpty()&&
                    (m.optJSONArray("citations")?.rows()?.all{it.has("text")}?:true)}
            }
            "document"->data.getJSONArray("pages").rows().isNotEmpty()
            "plan"->data.getInt("days") in listOf(30,90)&&data.getJSONArray("tasks").rows().isNotEmpty()
            "comparison"->data.getJSONArray("schools").rows().isNotEmpty()
            "voice","text"->data.has("text")
            else->false
        }
        valid&&key.isNotBlank()&&known.add(key)
    }.map{it.put("id",fresh())}
}
