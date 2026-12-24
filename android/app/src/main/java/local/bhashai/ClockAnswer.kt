package local.bhashai

import java.time.Clock
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private val places=mapOf(
    "india" to "Asia/Kolkata","ist" to "Asia/Kolkata","chennai" to "Asia/Kolkata",
    "mumbai" to "Asia/Kolkata","new delhi" to "Asia/Kolkata","coimbatore" to "Asia/Kolkata",
    "nepal" to "Asia/Kathmandu","janakpur" to "Asia/Kathmandu","japan" to "Asia/Tokyo",
    "uk" to "Europe/London","united kingdom" to "Europe/London","uae" to "Asia/Dubai",
    "china" to "Asia/Shanghai","south korea" to "Asia/Seoul","utc" to "UTC","gmt" to "GMT"
)
private val cityZones by lazy {
    ZoneId.getAvailableZoneIds().filter{it.contains('/')&&!it.startsWith("Etc/")}
        .groupBy{it.substringAfterLast('/').replace('_',' ').lowercase()}
        .filterValues{it.size==1}.mapValues{it.value.single()}
}
private val clockWords="what whats is was it the a of date day time month year weekday week and today todays now right currently current local here please tell show me give can you could my this tomorrow yesterday will be on s".split(' ').toSet()

// Only answer self-contained calendar questions. A question like "what is the exam date today?"
// still goes to the ordinary chat and source lookup path.
fun clockAnswer(question:String,language:String="en",clock:Clock=Clock.systemDefaultZone()):String? {
    if(question.length>150)return null
    var q=question.lowercase().replace('’','\'').replace("'","").replace("tomorrows","tomorrow").replace("yesterdays","yesterday").trim()
        .trimEnd('?','!','.', '。','？','।').trim().replace(Regex("""\s+""")," ")
    var zone=clock.zone
    var explicitZone=false
    q=q.replace(Regex("""\s+(?:right now|now|please)$"""),"")
    val tail=Regex("""\s+(?:in|at|for)\s+([a-z _/]+?)(?: today)?$""").find(q)
    if(tail!=null){
        val place=tail.groupValues[1]
        val name=places[place]?:cityZones[place]?:return null
        zone=ZoneId.of(name)
        explicitZone=true
        q=q.take(tail.range.first)
    }
    val words=q.split(" ")
    val localDate=Regex("""(?:आज(?:को| की| का)? |आज )?(?:मिति|तारीख|तारिख|दिन|डेट)(?: आज)?(?: क्या| कुन| के| कति)?(?: हो| है| छ)?|आज (?:क्या|कुन|कति) (?:तारीख|दिन|गते)(?: है| हो)?|aaj (?:ki |ka |kya |kun )?(?:date|din|tarikh|tareekh)(?: kya)?(?: hai| ho)?|今日(?:は|の)?(?:日付|何月何日|何日|何曜日)(?:は|ですか)?|இன்று என்ன தேதி|இன்றைய தேதி""").matches(q)
    val localTime=Regex("""(?:अभी |अहिले )?(?:कितने बजे हैं|कति बज्यो|समय क्या है)|今何時(?:ですか)?|இப்போது மணி என்ன""").matches(q)
    val english=words.all{it in clockWords} && (words.any{it in listOf("date","time","weekday","year","month","day")} || q in listOf("what is today","whats today","what is tomorrow","whats tomorrow"))
    if(!english&&!localDate&&!localTime)return null
    val whenNow=ZonedDateTime.now(clock.withZone(zone))
    val local=when{
        "tomorrow" in words->whenNow.plusDays(1)
        "yesterday" in words->whenNow.minusDays(1)
        else->whenNow
    }
    val locale=Locale.forLanguageTag(language)
    val wantTime="time" in words||localTime
    val wantDate=!wantTime||words.any{it in listOf("date","day","weekday","year","month")}
    val date=local.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale))
    val time=local.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
    val output=listOfNotNull(if(wantDate)date else null,if(wantTime)time else null).joinToString(" · ")
    return output+if(explicitZone||wantTime)" ("+zone.id.replace('_',' ')+")" else ""
}

