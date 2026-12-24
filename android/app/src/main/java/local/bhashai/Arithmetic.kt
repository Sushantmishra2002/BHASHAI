package local.bhashai
import java.math.BigDecimal
import java.math.MathContext

fun arithmetic(question:String):String?{
    val expr=question.trim().replace(Regex("(?i)^(?:calculate|compute|what is|what's)\\s+"),"")
        .trimEnd('?','=',' ').replace('×','*').replace('÷','/').replace('−','-')
    if(expr.length !in 3..160||expr.none{it in "+-*/"}||!expr.all{it in "0123456789 +-*/()."})return null
    val tokens=Regex("[0-9]+(?:\\.[0-9]+)?|[()+*/-]").findAll(expr).map{it.value}.toList()
    if(tokens.joinToString("")!=expr.replace(" ",""))return null
    var pos=0
    fun parse(min:Int):BigDecimal {
        val token=tokens.getOrNull(pos++)?:error("operand")
        var value=when(token){
            "("->parse(0).also{require(tokens.getOrNull(pos++)==")")}
            "-"->parse(3).negate()
            "+"->parse(3)
            else->BigDecimal(token)
        }
        while(pos<tokens.size){
            val op=tokens[pos]
            val prec=when(op){"*","/"->2;"+","-"->1;else->break}
            if(prec<min)break
            pos++
            val b=parse(prec+1)
            value=when(op){"+"->value+b;"-"->value-b;"*"->value*b;else->value.divide(b,MathContext.DECIMAL128)}
        }
        return value
    }
    return try{
        val result=parse(0).stripTrailingZeros()
        if(pos!=tokens.size)null else "$expr = "+result.toPlainString()
    }catch(e:ArithmeticException){"Division by zero is undefined."}
    catch(e:IllegalArgumentException){null}
    catch(e:IllegalStateException){null}
}
