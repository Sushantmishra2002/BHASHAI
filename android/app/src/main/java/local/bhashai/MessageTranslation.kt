package local.bhashai

internal fun usesMinT(tag:String)=tag=="brx"||tag=="ks-Deva"||tag=="ks-Arab"

private fun baseLanguage(tag:String)=when(tag){
    "ks-Deva"->"ks-Arab"
    "sd-Deva"->"sd-Arab"
    "mni-Beng"->"mni-Mtei"
    else->tag
}

internal typealias TranslateStep = suspend (String,String,String)->String

// The sender's reading preference says nothing about the language they typed.
// Detect it unless this reader explicitly overrides the source for this friend.
internal suspend fun translateMessage(
    text:String, source:String, target:String, google:TranslateStep, mint:TranslateStep
):String{
    if(source==target)return text
    val from=baseLanguage(source)
    val to=baseLanguage(target)
    val input=MessageScripts.source(text,source)
    val result=when{
        from==to->input
        usesMinT(from)||usesMinT(to)->{
            // The dedicated Indic models use English as the bridge to other languages.
            val english=when{
                from=="en"->input
                usesMinT(from)->mint(input,from,"en")
                else->google(input,from,"en")
            }
            when{
                to=="en"->english
                usesMinT(to)->mint(english,"en",to)
                else->google(english,"en",to)
            }
        }
        else->google(input,from,to)
    }
    return MessageScripts.display(result,target)
}

internal fun mintCode(tag:String)=when(tag){
    "ks-Arab"->"ks"
    "brx","en"->tag
    else->error("Unsupported MinT language")
}
