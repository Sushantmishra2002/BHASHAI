package local.bhashai

import java.time.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class RealtimeTest {
    private val now=Instant.parse("2026-12-24T18:20:00Z")
    private val clock=Clock.fixed(now,ZoneId.of("Asia/Kolkata"))
    @Test fun localCalendar() {
        for(q in listOf("what is the date today","What is today's date?","what's the current date?","what day is it today?","Tell me the date", "today date","what day of the week is it?", "what day is it?", "what’s today’s date?", "date and time today")){
            val reply=clockAnswer(q,"en",clock)
            assertTrue(q,reply!=null && reply.contains("Thursday") && reply.contains("December") && reply.contains("24") && reply.contains("2026"))
            assertFalse(needsProof(q))
        }
        assertTrue(clockAnswer("What time is it now?","en",clock)!!.contains("11:50"))
        assertTrue(clockAnswer("What is yesterday’s date?","en",clock)!!.contains("23"))
        assertTrue(clockAnswer("What is tomorrow's date?","en",clock)!!.contains("25"))
        assertTrue(clockAnswer("What is today's date in Nepal?","en",clock)!!.contains("25"))
        assertTrue(clockAnswer("What time is it in Japan?","en",clock)!!.contains("Asia/Tokyo"))
        assertNotNull(clockAnswer("आज की तारीख क्या है?","hi",clock))
        assertNotNull(clockAnswer("आजको मिति के हो?","ne",clock))
        assertNotNull(clockAnswer("今日は何日ですか？","ja",clock))
    }
    @Test fun separateIntents(){
        for(q in listOf("What is today's petrol price?", "When is the exam date?", "What time is the match today?", "What is the date of India's independence?","What is the time in an unknown city?","I have a date today"))assertNull(q,clockAnswer(q))
        for(q in listOf("Explain electric current","How can I learn Japanese today?","Give me examples of te form","Translate 'today' into Hindi","I live in Coimbatore"))assertFalse(q,needsProof(q))
        for(q in listOf("Who is the current president of Nepal?", "Who won yesterday?", "Today's news","今日のニュース"))assertTrue(q,needsProof(q))
    }
    @Test fun cityWeather(){
        assertEquals("coimbatore",weatherCity("What is the weather in Coimbatore today?"))
        assertEquals("new york",weatherCity("Current temperature in New York?"))
        assertNull(weatherCity("weather tomorrow in Tokyo"))
        val place=obj("name" to "Coimbatore","country" to "India")
        val data=obj("timezone" to "Asia/Kolkata","current" to obj("time" to "2026-12-24T23:45","weather_code" to 0,"temperature_2m" to 24.5,"apparent_temperature" to 25.0,"relative_humidity_2m" to 66,"wind_speed_10m" to 5.5))
        val answer=weatherResult(place,data,now)
        assertTrue(answer.first.text.contains("24.5 °C"))
        assertTrue(answer.first.text.contains("Coimbatore"))
        assertEquals("https://open-meteo.com/",answer.second.single().url)
        assertThrows(IllegalArgumentException::class.java){weatherResult(place,data,now.plusSeconds(10800))}
    }
    @Test fun validateCitations(){
        assertTrue(cited("Result [1] and [2]",2))
        assertFalse(cited("Result [3]",2))
        assertFalse(cited("Result [1] but also [8]",2))
        assertFalse(cited("Unsupported",2))
    }
}
