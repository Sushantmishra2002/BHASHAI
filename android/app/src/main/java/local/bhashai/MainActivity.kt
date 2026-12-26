package local.bhashai

import android.app.*
import androidx.compose.ui.input.pointer.pointerInput
import android.content.*
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import kotlinx.coroutines.delay
import org.json.*

class MainActivity:ComponentActivity(){
    private val model:Model by viewModels()
    private var launch by mutableIntStateOf(0)
    private var left=false
    override fun onNewIntent(intent:Intent){
        super.onNewIntent(intent)
        setIntent(intent)
        if(intent.action==OPEN_CALL){left=false;launch=-1}
    }
    override fun onUserLeaveHint(){super.onUserLeaveHint();left=model.calls.active==null}
    override fun onRestart(){
        super.onRestart()
        if(left&&model.calls.active==null)launch=launch.coerceAtLeast(0)+1
        left=false
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState);enableEdgeToEdge()
        if(intent?.action==OPEN_CALL||savedInstanceState!=null)launch=-1
        setContent{model.Root(launch)}
    }
    override fun onStart(){super.onStart();CallAlerts.visible=true;CallAlerts.clear(this)}
    override fun onStop(){CallAlerts.visible=false;model.pause();super.onStop()}
}
val tabs=listOf("Home","Chat","Translate","History","Profile","Voice","Friends")
val symbols=listOf(Icons.Default.Home,Icons.Default.Email,Icons.Default.Refresh,Icons.Default.PlayArrow,Icons.Default.Person)
@Composable fun Title(text:String){Text(text,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)}
@Composable fun Note(text:String){Text(text,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)}
@Composable fun Panel(content:@Composable ColumnScope.()->Unit){
    Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(22.dp),color=MaterialTheme.colorScheme.surface,tonalElevation=0.dp,border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp),content=content)
    }
}
@Composable fun Strip(content:@Composable RowScope.()->Unit){
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically,content=content)
}
@Composable fun Model.Act(label:String,filled:Boolean=false,enabled:Boolean=true,onClick:()->Unit){
    if(filled)PrimaryAction(tr(label),enabled&&busy=="",onClick)
    else TextButton(onClick,Modifier.heightIn(min=44.dp),enabled=enabled && busy=="",contentPadding=PaddingValues(horizontal=10.dp)){Text(tr(label))}
}
@Composable fun Model.Field(label:String,value:String,hidden:Boolean=false,lines:Int=1,onValue:(String)->Unit){
    var show by remember{mutableStateOf(false)}
    OutlinedTextField(value,onValue,Modifier.fillMaxWidth(),label={Text(tr(label))},singleLine=lines==1,minLines=lines,maxLines=if(lines==1)1 else 10,
        shape=RoundedCornerShape(16.dp),visualTransformation=if(hidden&&!show)PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=if(hidden)KeyboardType.Password else KeyboardType.Text),
        trailingIcon=if(hidden){{TextButton({show=!show}){Text(if(show)"Hide" else "Show")}}}else null)
}
@Composable fun Model.Choose(label:String,tag:String,auto:Boolean=false,mod:Modifier=Modifier.fillMaxWidth(),pick:(String)->Unit){
    var open by remember{mutableStateOf(false)}
    val current=languages.find{it.tag==tag}
    OutlinedButton({open=true},mod.heightIn(min=58.dp),enabled=busy.isEmpty(),colors=ButtonDefaults.outlinedButtonColors(containerColor=MaterialTheme.colorScheme.surface.copy(.93f)),border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant),shape=RoundedCornerShape(16.dp),contentPadding=PaddingValues(10.dp)){
        Column(horizontalAlignment=Alignment.CenterHorizontally){
            Note(tr(label))
            Text(current?.native?:tr("Detect language"),fontWeight=FontWeight.Bold)
        }
    }
    if(open)Dialog({open=false}){
        var query by remember{mutableStateOf("")}
        var stars by remember(prefs){mutableStateOf(prefs.str("stars").split(",").filter{it!=""}.toSet())}
        Panel{
            Field("Find language",query){query=it}
            if(auto)Act("Detect language"){pick("auto");open=false}
            LazyColumn(Modifier.heightIn(max=410.dp)){
                items(languages.filter{("${it.name} ${it.native} ${it.tag} ${it.code}").contains(query,true)}.sortedByDescending{if(it.tag in stars)2 else if(it.tag in prefs.str("recent").split(","))1 else 0}){l->
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Column(Modifier.weight(1f).clickable{
                            prefs=JSONObject(prefs.toString()).put("recent",(listOf(l.tag)+prefs.str("recent").split(",")).distinct().take(4).joinToString(","))
                            pick(l.tag);open=false
                        }.padding(vertical=10.dp)){
                            Text(l.native,fontWeight=FontWeight.Bold);Note(l.name)
                        }
                        if(id!="")IconButton({
                            stars=if(l.tag in stars)stars-l.tag else stars+l.tag
                            prefs=JSONObject(prefs.toString()).put("stars",stars.joinToString(","))
                        }){Icon(Icons.Default.Star,tr("Favorite"),tint=if(l.tag in stars)MaterialTheme.colorScheme.primary else Color.Gray)}
                    }
                }
            }
            if(id!="")Note("Save language choices in Profile.")
        }
    }
}
@Composable fun Model.Banner(){
    Wordmark()
    Horizon{
        Text("Speak freely.\nStay close.",Modifier.padding(horizontal=22.dp,vertical=40.dp),
            fontSize=27.sp,lineHeight=32.sp,fontWeight=FontWeight.ExtraBold,color=Color(0xff16274e),letterSpacing=(-.8).sp)
    }
}
@Composable fun Preloader(){
    Image(painterResource(R.drawable.intro),"BHASHA AI",
        Modifier.fillMaxSize().background(Color(0xff172940))
            .pointerInput(Unit){awaitPointerEventScope{while(true)awaitPointerEvent().changes.forEach{it.consume()}}},
        contentScale=androidx.compose.ui.layout.ContentScale.Fit)
}
@Composable fun Body(content:@Composable ColumnScope.()->Unit){
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp),content=content)
}
@Composable fun Model.Root(launch:Int=0){
    val call=calls.active
    var opening by remember(launch){mutableStateOf(launch>=0&&call==null)}
    DisposableEffect(launch,call){
        val handler=android.os.Handler(android.os.Looper.getMainLooper())
        val done=Runnable{opening=false}
        if(opening&&call==null)handler.postDelayed(done,5000L)
        else opening=false
        onDispose{handler.removeCallbacks(done)}
    }
    val state by stage.collectAsState()
    val dark=when(prefs.str("theme")){"Dark"->true;"Light"->false;else->isSystemInDarkTheme()}
    val palette=if(dark)darkColorScheme(
        primary=Color(0xffadbaff),onPrimary=Color(0xff12215e),secondary=Color(0xffc2aeff),
        primaryContainer=Color(0xff25355d),onPrimaryContainer=Color(0xffdee5ff),
        secondaryContainer=Color(0xff313654),onSecondaryContainer=Color(0xffe7e9ff),
        background=Color(0xff0f1320),surface=Color(0xff191f30),surfaceVariant=Color(0xff262d41),
        onSurface=Color(0xfff1f4ff),onBackground=Color(0xfff1f4ff),onSurfaceVariant=Color(0xffb6bfd5),
        outlineVariant=Color(0xff303a52),outline=Color(0xff8792aa))
    else lightColorScheme(
        primary=accent,onPrimary=Color.White,secondary=Color(0xff7044c7),
        primaryContainer=Color(0xffe9edff),onPrimaryContainer=Color(0xff20388d),
        secondaryContainer=Color(0xffeeeaff),onSecondaryContainer=Color(0xff382872),
        background=Color(0xfff7f8fc),surface=Color.White,surfaceVariant=Color(0xffe9edf6),
        onSurface=Color(0xff15203a),onBackground=Color(0xff15203a),onSurfaceVariant=Color(0xff5d6982),
        outlineVariant=Color(0xffe3e7f0),outline=Color(0xff8e9ab1))
    val density=LocalDensity.current
    CompositionLocalProvider(LocalLayoutDirection provides if(ui in listOf("ar","ur","ks-Arab","sd-Arab"))LayoutDirection.Rtl else LayoutDirection.Ltr,
        LocalDensity provides Density(density.density,density.fontScale*(prefs.str("font").toFloatOrNull()?:1f))){
        MaterialTheme(colorScheme=palette){
            Surface(Modifier.fillMaxSize(),color=palette.background){
                Box(Modifier.fillMaxSize()){
                Column(Modifier.align(Alignment.TopCenter).widthIn(max=680.dp).fillMaxWidth().safeDrawingPadding().imePadding()){
                    if(busy!=""&&!(chatVisible&&pending!="")){
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically){
                            Text(tr(busy),Modifier.weight(1f));TextButton({stop()}){Text(tr("Cancel"))}
                        }
                    }
                    if(notice!="")Surface(color=palette.secondaryContainer){
                        Row(Modifier.padding(horizontal=12.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
                            Text(tr(notice),Modifier.weight(1f));TextButton({notice=""}){Text("OK")}
                        }
                    }
                    if(state=="main")key(id){Shell()} else Body{
                        when(state){
                            "splash"->Unit
                            "intro"->Auth()
                            "auth"->Auth()
                        }
                    }
                }
                if(call==null){
                    if(opening)Preloader()
                    else if(state=="splash")CircularProgressIndicator(Modifier.align(Alignment.Center))
                }
                if(state=="main"&&!guest&&link!=null)CallOverlay()
                }
            }
            consent?.let{run->
                AlertDialog(onDismissRequest={consent=null},title={Text("Use free online tools?")},text={
                    Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                        Text("Chat sends your question, recent messages and attached content to Kilo or OVHcloud. Online voice sends your recording to Kilo. Their free providers may log data and use it to improve models.")
                        Text("Translation sends text to Google. Live searches send your question to Tavily through Supabase, or to Google News and Wikipedia. City weather uses Open-Meteo. Avoid sensitive material.")
                        Text("Private mode stops history saves. It does not disable online requests. Change this choice in Profile → Privacy and security.")
                    }
                },confirmButton={TextButton({consent=null;chooseNetwork("yes");run()}){Text("Allow online")}},
                dismissButton={TextButton({consent=null;chooseNetwork("local");notice="Online tools off. You can change this in Profile."}){Text("Keep offline")}})
            }

        }
    }
}
@Composable fun Model.Shell(){
    var index by rememberSaveable{mutableIntStateOf(0)}
    val screens=rememberSaveableStateHolder()
    val go:(Int)->Unit={i->
        if(!recording&&busy.isEmpty()){
            if(index==5&&i!=5){voiceFrom=source;source=textFrom;detected=""}
            if(index!=5&&i==5){textFrom=source;source=voiceFrom;detected=""}
            if(i!=1){dictate=false;openFiles=false}
            if(i!=6){peer=null;friendsTab="inbox"}
            page="main";if(index!=i||i==4)profilePanel=-1;index=i
        }
    }
    BackHandler(page!="main"||index!=0){
        if(page!="main")page="main" else if(!recording&&busy=="")go(0)
    }
    if(page!="main")Row(Modifier.fillMaxWidth().padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically){
        if(page!="main")IconButton({page="main"}){Icon(Icons.Default.ArrowBack,tr("Back"))}

        Text(" BHSHAI",Modifier.weight(1f),fontWeight=FontWeight.Black,color=MaterialTheme.colorScheme.primary,fontSize=18.sp)
        if(page!="history")TextButton({page="history"}){Text(tr("History"))}
        if(photo!=null)Image(photo!!.asImageBitmap(),tr("Profile"),Modifier.size(36.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable{go(4)})
    }
    if(!online&&!guest&&busy.isEmpty())Row(Modifier.padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically){
        Text(tr("Cloud offline · Your saved work is available"),Modifier.weight(1f));Act("Retry"){work{refresh(true)}}
    }
    if(privateMode)Note("   "+tr("Private mode"))
    Scaffold(containerColor=Color.Transparent,contentWindowInsets=WindowInsets(0),bottomBar={
        if(WindowInsets.ime.getBottom(LocalDensity.current)==0 && !(index==6&&peer!=null&&page=="main"))Dock(index,go)
    }){insets->
        Box(Modifier.padding(insets)){
            if(page=="main"){
                screens.SaveableStateProvider(index){
                    val alpha=remember{androidx.compose.animation.core.Animatable(.96f)}
                    LaunchedEffect(Unit){alpha.animateTo(1f,androidx.compose.animation.core.tween(180))}
                    Box(Modifier.fillMaxSize().graphicsLayer{this.alpha=alpha.value}){
                    when(index){
                        0->Body{Home(go)}
                        1->Chat(go)
                        2->Body{Translator(go)}
                        3->Body{History(go)}
                        4->Body{Profile(go)}
                        6->Friends()
                        5->Body{TranslateHeader(true,go);Voice(go)}
                    }
                    }
                }
            }else key(page){Body{when(page){
                "history"->History(go)
                "notifications"->Notifications(go)
                "plan"->Plan(go)
                "colleges"->Colleges()
                "packs"->Packs()
            }}}
        }
    }
}
