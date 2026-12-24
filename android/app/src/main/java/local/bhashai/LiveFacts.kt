package local.bhashai

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

fun weatherCity(q:String):String? {
    val text=q.lowercase().trim().trimEnd('?','!','.')
    if(!Regex("""\b(weather|temperature|how (?:hot|cold) is it)\b""").containsMatchIn(text))return null
    if(Regex("""\b(forecast|tomorrow|yesterday|next|last|week|month|will|was|compare)\b""").containsMatchIn(text))return null
    val clean=text.replace(Regex("""\b(?:right now|currently|today|now|current|please|outside)\b""")," ").replace(Regex("""\s+""")," ").trim()
    val city=Regex("""(?:weather|temperature|how (?:hot|cold) is it)(?: like)?(?: in| at| for| of)? (.+)$""").find(clean)?.groupValues?.get(1)
        ?:Regex("""^([\p{L}\p{M} .'-]+) (?:weather|temperature)$""").matchEntire(clean)?.groupValues?.get(1)
        ?:return null
    if(city in listOf("me","my city","here","near me","what is the","how is the","the","is it","like","my location")||!city.matches(Regex("""[\p{L}\p{M} .'-]{2,65}""")))return null
    return city.trim()
}

fun weatherResult(place:JSONObject,weather:JSONObject,now:Instant=Instant.now()):Pair<ResultText,List<Evidence>>{
    val town=listOf(place.str("name"),place.str("admin1"),place.str("country")).filter{it.isNotBlank()}.distinct().joinToString(", ")
    val data=weather.getJSONObject("current")
    val reported=LocalDateTime.parse(data.getString("time")).atZone(ZoneId.of(weather.getString("timezone")))
    require(Duration.between(reported.toInstant(),now).abs().toMinutes()<=120){"The weather report is out of date. Try again later."}
    val condition=when(data.getInt("weather_code")){
        0->"Clear";1->"Mostly clear";2->"Partly cloudy";3->"Overcast";45,48->"Fog"
        in 51..57->"Drizzle";in 61..67->"Rain";in 71..77,85,86->"Snow";in 80..82->"Rain showers";in 95..99->"Thunderstorms"
        else->"Current conditions"
    }
    val stamp=reported.format(DateTimeFormatter.ofPattern("d MMM, h:mm a z",Locale.ENGLISH))
    val text="**$town**\n\n$condition · "+data.getDouble("temperature_2m")+" °C (feels like "+data.getDouble("apparent_temperature")+" °C)\n\nHumidity "+data.getInt("relative_humidity_2m")+"% · Wind "+data.getDouble("wind_speed_10m")+" km/h\n\n$stamp [1]"
    val source=Evidence("Weather data by Open-Meteo","https://open-meteo.com/","Model estimate for $town · $stamp")
    return ResultText(text,"Open-Meteo") to listOf(source)
}
suspend fun Online.weather(city:String):Pair<ResultText,List<Evidence>>?{
    val geo="https://geocoding-api.open-meteo.com/v1/search".toHttpUrl().newBuilder()
        .addQueryParameter("name",city).addQueryParameter("count","1").addQueryParameter("format","json").addQueryParameter("language","en").build()
    val place=JSONObject(lookup(geo)).optJSONArray("results")?.optJSONObject(0)?:return null
    val url="https://api.open-meteo.com/v1/forecast".toHttpUrl().newBuilder()
        .addQueryParameter("latitude",place.getDouble("latitude").toString()).addQueryParameter("longitude",place.getDouble("longitude").toString())
        .addQueryParameter("current","temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m").addQueryParameter("timezone","auto").build()
    return weatherResult(place,JSONObject(lookup(url)))
}

fun cited(text:String,size:Int):Boolean {
    val indices=Regex("""\[(\d+)]""").findAll(text).map{it.groupValues[1].toIntOrNull()?:0}.toList()
    return indices.isNotEmpty()&&indices.all{it in 1..size}
}
fun evidenceSummary(evidence:List<Evidence>):String {
    val headlines=evidence.withIndex().filter{it.value.url.startsWith("https://news.google.com/")}
    val passages=evidence.withIndex().filterNot{it.value.url.startsWith("https://news.google.com/")}
    return buildString{
        append("Here’s what the sources say:\n\n")
        for((i,ref) in (passages.take(1)+headlines.take(3)).ifEmpty{evidence.withIndex().take(2)}){
            val item=if(ref.url.startsWith("https://news.google.com/"))ref.title else ref.excerpt.take(380).let{if(it.length<380)it else it.substringBeforeLast(' ')+"…"}
            append("• "+item+" ["+(i+1)+"]\n\n")
        }
    }.trim()
}

