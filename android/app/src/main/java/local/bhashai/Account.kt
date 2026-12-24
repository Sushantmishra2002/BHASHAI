package local.bhashai

import androidx.compose.runtime.*
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.delay
import org.json.JSONObject

fun validSession(data:JSONObject)=data.str("id").matches(Regex("[0-9a-f-]{36}"))&&
    data.str("token").matches(Regex("[0-9a-f]{64}"))&&data.str("username").isNotBlank()&&"@" in data.str("email")
fun validHandle(s:String)=s.matches(Regex("[a-zA-Z0-9_][a-zA-Z0-9_.-]{2,31}"))&&!s.contains("..")

@Composable fun Model.Auth(){
    val action=authAction
    key(action){
        var user by remember{mutableStateOf("")}
        var pass by remember{mutableStateOf("")}
        var email by remember{mutableStateOf("")}
        var code by remember{mutableStateOf("")}
        var challenge by remember{mutableStateOf("")}
        var ticket by remember{mutableStateOf("")}
        var seconds by remember{mutableIntStateOf(0)}
        val login=action=="login"
        val creating=action=="register"
        val waiting=challenge.isNotBlank()
        val verified=ticket.isNotBlank()
        fun change(next:String){if(busy==""){notice="";authAction=next}}
        fun back(){if(verified||waiting){ticket="";challenge="";code="";pass="";notice=""}else change("login")}
        BackHandler(!login){if(busy.isEmpty())back()}
        LaunchedEffect(seconds){if(seconds>0){delay(1000);seconds--}}
        fun request(){
            val addr=email.trim().lowercase()
            work("Sending verification code…"){
                link=Link()
                val r=call("send-code","POST",obj("email" to addr,"purpose" to action))
                email=addr;code="";challenge=r.getString("challenge");seconds=60
            }
        }
        if(!waiting&&!verified&&(login||creating)){
            Banner()
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                listOf("login" to "Log in","register" to "Sign up").forEach{(name,label)->
                    val selected=action==name
                    Button({change(name)},Modifier.weight(1f).heightIn(min=50.dp),enabled=busy.isEmpty(),
                        shape=RoundedCornerShape(16.dp),
                        colors=ButtonDefaults.buttonColors(containerColor=if(selected)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                            contentColor=if(selected)MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary)){
                        Text(label,fontWeight=FontWeight.Bold)
                    }
                }
            }
        }
        Panel{
            Title(when{login->"Welcome back";verified&&creating->"Choose your username";verified->"Set a new password";waiting->"Check your email";creating->"Create an account";else->"Reset password"})
            if(!login&&!verified){
                if(!waiting){
                    Note(if(creating)"Verify your email to get started. Already registered? Sign in instead." else "Enter the email you registered with.")
                    OutlinedTextField(email,{email=it.take(254)},Modifier.fillMaxWidth(),enabled=busy=="",label={Text("Email address")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email),singleLine=true,shape=RoundedCornerShape(16.dp))
                    Note("Droom Dazlean Solutions delivers the email and receives your address and code.")
                    Act(if(seconds>0)"Send again in "+seconds+"s" else "Send code",true,seconds==0&&android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()){request()}
                }else{
                    Note("Check "+email+" and your spam folder. The code expires in 10 minutes.")
                    OutlinedTextField(code,{code=it.filter{c->c in '0'..'9'}.take(6)},Modifier.fillMaxWidth(),label={Text("6-digit code")},enabled=busy=="",singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),shape=RoundedCornerShape(16.dp))
                    Act("Verify email",true,code.length==6){
                        val submitted=code
                        work("Verifying…"){
                            val r=call("verify-code","POST",obj("purpose" to action,"email" to email,"challenge" to challenge,"code" to submitted))
                            ticket=r.getString("ticket");code=""
                        }
                    }
                    Strip{
                        Act("Change email"){back()}
                        Act(if(seconds>0)"Resend in "+seconds+"s" else "Resend code",enabled=seconds==0){request()}
                    }
                    Note(if(creating)"Codes are sent only to new email addresses." else "Only registered addresses will receive a code.")
                }
            }else{
                if(verified)Note("Verified · "+email)
                if(login||creating)Field(if(login)"Email or username" else "Username",user){user=it.trim().take(254)}
                if(creating)Note("Use 3–32 letters, numbers, dots, hyphens or underscores. Friends can find this username.")
                Field(if(login)"Password" else "New password",pass,true){pass=it.take(128)}
                if(!login)Note("Use at least 8 characters.")
                Act(if(login)"Log in" else if(creating)"Create account" else "Save password",true,pass.length>=8&&when{login->user.isNotBlank();creating->validHandle(user);else->true}){
                    val chosen=user;val secret=pass
                    work("Signing in…"){authenticate(action,chosen,secret,email,ticket)}
                }
                if(login)Act("Forgot password?"){change("recover")}
                else Act("Verify a different email"){back()}
            }
        }
        if(login)TextButton({change("register")},Modifier.fillMaxWidth()){Text("New here? Create an account",fontWeight=FontWeight.Bold)}
        else Act("Back to login"){change("login")}
        if(!waiting&&!verified)Choose("App language",ui){setLanguage(it)}
        Note("You’ll stay signed in on this device. Sign out from Profile on a shared phone.")
    }
}
