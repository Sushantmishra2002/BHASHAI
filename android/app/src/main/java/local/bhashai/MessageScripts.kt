package local.bhashai

// These targets share a language with another picker entry. Keep the script
// until after translation. Missing short vowels can only be approximated.
internal object MessageScripts {
    private val meitei = buildMap {
        val symbols="ক স ল ম প ন চ ত খ ঙ থ ৱ য় হ ঊ ঈ ফ অ গ ঝ র ব জ দ ঘ ধ ভ ক্ ল্ ম্ প্ ন্ ত্ ঙ্ ী ো ি া ে ৌ ু ৈ ং । ꯬ ্"
        symbols.split(" ").forEachIndexed { i,s -> put((0xabc0+i).toChar().toString(),s) }
        for(i in 0..9)put((0xabf0+i).toChar().toString(),(0x9e6+i).toChar().toString())
        "ািুেৈোৌ".zip("আইউএঐওঔ").forEach { (sign,letter)->
            put("ꯑ"+entries.first{it.value==sign.toString()}.key,letter.toString())
        }
    }
    private val arabic = buildMap {
        for(pair in ("بब پप تत ثस جज حह خख़ دद ذज़ رर زज़ سस شश صस ضज़ طत ظज़ عअ غग़ فफ़ قक़ گग لल مम نन هह ہह "+
            "ٹट ڈड ڑड़ چच ٻॿ ڀभ ٿथ ٽट ٺठ ڄॼ ڃञ ڇछ ڌध ڏॾ ڊड ڍढ ڙड़ ڪक کख ڳॻ ڱङ ڻण ڦफ ږज़ "+
            "چھछ جھझ گھघ دھध بھभ پھफ تھथ ٹھठ ڈھढ "+
            "آआ اा ٲॉ أऍ ئय ؤओ یी ےे وो ۄॉ ۆो ۍी ێे ؠ्य ںं ्ْ ِि ُु ٕॅ ٖी ٗू ؟? ،, ۔।").split(" ")){
            val n=if(pair[1]=='ھ')2 else 1
            put(pair.take(n),pair.drop(n))
        }
        put("ڪ","क")
        put("ک","ख")
        put("ھ","ह")
        put("َ","")
    }
    private fun mapping(tag:String):Map<String,String> = when(tag){
        "mni-Beng" -> meitei
        "ks-Deva" -> arabic + mapOf("ک" to "क","کھ" to "ख","ٹ" to "ट","ژ" to "च़","چھ" to "छ","چھُ" to "छु")
        "sd-Deva" -> arabic
        else -> emptyMap()
    }
    private fun convert(text:String,table:Map<String,String>):String{
        if(table.isEmpty())return text
        val max=table.keys.maxOf{it.length}
        return buildString {
            var i=0
            while(i<text.length){
                var n=minOf(max,text.length-i)
                while(n>1&&!table.containsKey(text.substring(i,i+n)))n--
                val key=text.substring(i,i+n)
                append(table[key]?:key)
                i+=n
            }
        }
    }
    fun display(text:String,tag:String):String{
        if(tag!="ks-Deva"&&tag!="sd-Deva")return convert(text,mapping(tag))
        val normalized=text.replace('ي','ی').replace('ك','ڪ').replace("ـ","")
        val words=Regex("[\\u0600-\\u06ff]+")
        return words.replace(normalized){match->
            val word=match.value
            val prefix=when(word.first()){
                'ا'->"अ"
                'ی'->"य"
                'و'->"व"
                else->""
            }
            val rest=word.drop(prefix.length)
            (prefix+convert(rest,mapping(tag))).replace("अा","आ").replace("अी","ई")
                .replace("अि","इ").replace("अु","उ").replace("अो","ओ")
        }
    }
    fun source(text:String,tag:String):String{
        val forward=mapping(tag)
        if(forward.isEmpty())return text
        val reverse=forward.filterValues{it.isNotEmpty()}.entries.associate{it.value to it.key}
        if(tag=="mni-Beng")return convert(text,reverse+mapOf("য়" to "ꯌ","ব়" to "ꯋ"))
        val letters=mapOf("आ" to "آ","अ" to "ا","ई" to "ای","उ" to "اُ","इ" to "اِ",
            "व" to "و","य" to "ی","ह" to "ہ","स" to "س","च" to "چ","ू" to "و","ज़" to "ز","क" to if(tag=="ks-Deva")"ک" else "ڪ")
        return convert(text,reverse+letters)
    }
}
