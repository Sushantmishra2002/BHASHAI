package local.bhashai

import android.graphics.*
import android.util.Xml
import com.googlecode.tesseract.android.TessBaseAPI
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.rendering.PDFRenderer
import kotlinx.coroutines.*
import org.json.*
import org.xmlpull.v1.XmlPullParser
import java.io.*
import java.nio.ByteBuffer
import java.util.zip.*

fun makeDocx(text:String):ByteArray{
    val buf=ByteArrayOutputStream()
    ZipOutputStream(buf).use{zip->
        fun entry(name:String,content:String){
            zip.putNextEntry(ZipEntry(name));zip.write(content.toByteArray());zip.closeEntry()
        }
        entry("[Content_Types].xml","""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""")
        entry("_rels/.rels","""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>""")
        val paragraphs=text.lines().joinToString(""){line->
            val safe=line.filter{it.code>=32||it=='\t'}.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
            val rtl=if(java.text.Bidi.requiresBidi(line.toCharArray(),0,line.length))"<w:pPr><w:bidi/></w:pPr>" else ""
            """<w:p>$rtl<w:r><w:t xml:space="preserve">$safe</w:t></w:r></w:p>"""
        }
        entry("word/document.xml","""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$paragraphs</w:body></w:document>""")
    }
    return buf.toByteArray()
}
fun readDocx(bytes:ByteArray):String{
    var doc:String?=null
    val names=mutableSetOf<String>()
    ZipInputStream(bytes.inputStream()).use{zip->
        val buf=ByteArray(16384);var total=0
        while(true){
            val name=zip.nextEntry?.name?:break
            require(names.add(name)&&names.size<=600&&!name.startsWith("/")&&!name.contains("..")&&!name.contains("\\")&&!name.contains("vbaProject",true)&&!name.contains("embeddings/",true)){"Unsafe DOCX archive."}
            val target=if(name=="word/document.xml")ByteArrayOutputStream() else null
            while(true){
                val n=zip.read(buf);if(n<0)break
                total+=n
                require(total<=33554432&&(target?.size()?:0)<=6000000){"Expanded DOCX exceeds limit."}
                target?.write(buf,0,n)
            }
            if(target!=null)doc=target.toString("UTF-8")
        }
    }
    require("[Content_Types].xml" in names&&doc!=null){"Choose a valid DOCX document."}
    val xml=doc!!
    require(!xml.contains("<!DOCTYPE",true)&&!xml.contains("<!ENTITY",true)){"Unsupported document structure."}
    val p=Xml.newPullParser()
    p.setInput(xml.reader())
    val text=StringBuilder()
    while(p.next()!=XmlPullParser.END_DOCUMENT){
        if(p.eventType==XmlPullParser.START_TAG)when(p.name){
            "t"->text.append(p.nextText())
            "br"->text.append('\n')
            "tab"->text.append('\t')
        }
        if(p.eventType==XmlPullParser.END_TAG&&p.name=="p")text.append('\n')
        require(text.length<=80001){"Use a shorter document."}
    }
    return text.toString().removeSuffix("\n")
}
suspend fun Model.readScan(bmp:Bitmap,tag:String):String{
    if(bundledScan(tag))return recognizeImage(bmp,tag)
    try{
        val code=languages.first{it.tag==tag}.ocr
        require(ocrFile(code).isFile){"Install the matching OCR pack in Profile → Language packs first."}
        val engine=TessBaseAPI()
        return try{
            check(engine.init(File(app.filesDir,"ocr").absolutePath,code)){"OCR setup failed. Reinstall the language pack."}
            engine.setImage(bmp)
            engine.utF8Text.orEmpty().trim()
        }finally{engine.end()}
    }finally{bmp.recycle()}
}
suspend fun Model.extract(bytes:ByteArray,tag:String,vision:MutableList<String>?=null):List<JSONObject> = withContext(Dispatchers.IO){
    val result=mutableListOf<JSONObject>()
    var total=0
    fun add(text:String,scan:Boolean=false){
        total+=text.length;require(total<=80000){"Limit of 80,000 characters exceeded."}
        result+=obj("text" to text,"output" to "","review" to (scan||text.contains('\uFFFD')||text.isBlank()))
    }
    try{
        val header=String(bytes,0,minOf(bytes.size,8),Charsets.ISO_8859_1)
        when{
            header.startsWith("%PDF-")->{
                PDFBoxResourceLoader.init(app)
                PDDocument.load(bytes).use{pdf->
                    require(!pdf.isEncrypted&&pdf.numberOfPages in 1..30){"Use an unlocked PDF of up to 30 pages."}
                    val stripper=PDFTextStripper().apply{sortByPosition=true}
                    val renderer=PDFRenderer(pdf)
                    for(i in 0 until pdf.numberOfPages){
                        ensureActive();busy="Reading attachment…"
                        stripper.startPage=i+1;stripper.endPage=i+1
                        val text=stripper.getText(pdf).trim()
                        val hasImage=vision!=null&&pdf.getPage(i).resources?.let{r->r.xObjectNames.any{r.isImageXObject(it)}}==true
                        if(text.any{it.isLetterOrDigit()}&&!hasImage)add(text) else{
                            val box=pdf.getPage(i).cropBox
                            val longest=maxOf(box.width,box.height)
                            require(longest in 1f..12000f){"Unsupported page dimensions."}
                            val bitmap=renderer.renderImage(i,minOf(2.5f,1600f/longest))
                            if(vision!=null){
                                add(visionPart(bitmap,vision,text),true)
                            }else add(readScan(bitmap,tag),true)
                        }
                    }
                }
            }
            header.startsWith("\u00d0\u00cf\u0011\u00e0")->add(ClassicWord.read(bytes))
            header.startsWith("PK")->add(readDocx(bytes))
            header.startsWith("\u00ff\u00d8\u00ff")||header.startsWith("\u0089PNG")||header.startsWith("RIFF")&&bytes.size>12&&String(bytes,8,4)=="WEBP"->{
                val opt=BitmapFactory.Options().apply{inJustDecodeBounds=true;inSampleSize=1}
                BitmapFactory.decodeByteArray(bytes,0,bytes.size,opt)
                require(opt.outWidth>0&&opt.outHeight>0){"Invalid image."}
                while(maxOf(opt.outWidth,opt.outHeight)/opt.inSampleSize>2600)opt.inSampleSize*=2
                opt.inJustDecodeBounds=false
                val bmp=BitmapFactory.decodeByteArray(bytes,0,bytes.size,opt)?:error("Image cannot be read.")
                if(vision!=null)add(visionPart(bmp,vision,""),true) else add(readScan(bmp,tag),true)
            }
            else->{
                require(bytes.size<=320000&&0.toByte() !in bytes){"Choose a text file, image, PDF or DOCX."}
                val text=Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
                require(text.none{it.code<32&&it !in "\r\n\t"}){"Unsupported file type."}
                add(text)
            }
        }
    }catch(e:IOException){error("Unreadable, damaged or locked document. Try an unlocked file.")}
    require(result.any{it.str("text").isNotBlank()}){"No text found. Try a sharper image and check the source language."}
    result
}

private fun visionPart(bitmap:Bitmap,images:MutableList<String>,text:String):String{
    try{
        val longest=maxOf(bitmap.width,bitmap.height)
        val scaled=if(longest>1600)Bitmap.createScaledBitmap(bitmap,bitmap.width*1600/longest,bitmap.height*1600/longest,true) else bitmap
        val bytes=ByteArrayOutputStream()
        try{check(scaled.compress(Bitmap.CompressFormat.JPEG,86,bytes)){"Could not read this photo."}}
        finally{if(scaled!==bitmap)scaled.recycle()}
        val data=java.util.Base64.getEncoder().encodeToString(bytes.toByteArray())
        require(images.sumOf{it.length}+data.length<10000000){"This scan is too large to send. Split it into smaller files."}
        images.add(data)
        return "[Image "+images.size+"]"+if(text.isEmpty())"" else "\n"+text
    }finally{bitmap.recycle()}
}
suspend fun Model.attachFiles(files:List<Pair<String,ByteArray>>){
    require(files.size in 1..6&&files.sumOf{it.second.size}<=12582912){"Select up to six files totaling 12 MiB."}
    val pictures=mutableListOf<String>()
    val parts=mutableListOf<String>()
    for((name,data) in files){
        val extracted=extract(data,if(source=="auto")"en" else source,if(live)pictures else null)
        for((idx,row) in extracted.withIndex()){
            val prefix=if(files.size==1)"" else name.take(100)+" · page "+(idx+1)+"\n"
            parts.add(prefix+row.str("text"))
        }
        require(parts.size<=30&&parts.sumOf{it.length}<=80000){"Attachments exceed 30 pages or 80,000 characters. Split the files."}
    }
    attachmentName=files.joinToString(", "){it.first}.take(120)
    pages=parts;images=pictures;missingImage=false;useDocument=true;docOut=pages.map{""}
    current=0;docId=fresh();mode="General";openFiles=false
    if(!privateMode&&pictures.isEmpty())storeEntry("document",attachmentName,docId,target,
        obj("source" to source,"pages" to JSONArray(parts.map{obj("text" to it,"output" to "")})))
}
