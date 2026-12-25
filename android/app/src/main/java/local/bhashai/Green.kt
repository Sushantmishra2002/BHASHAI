package local.bhashai
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlin.math.*

val forest=Color(0xff075b20)
val lime=Color(0xffc5fb48)
val darkInk=Color(0xff102011)
val actionBrush=Brush.linearGradient(listOf(Color(0xff459700),Color(0xff146f05),forest))
@Composable fun Logo(d:Dp=34.dp){Image(painterResource(R.drawable.brand),"BHSHAI",Modifier.size(d).clip(RoundedCornerShape(26)))}
@Composable fun Globe(mod:Modifier){
    Canvas(mod){
        val r=size.minDimension*.47f
        val c=center
        drawCircle(Brush.radialGradient(listOf(Color.White,Color(0xffc1f743),Color(0xff6acc14),Color(0xff097527),Color(0xff54cc00)),Offset(r*.48f,r*.42f),r*1.85f),r)
        drawCircle(Color.White.copy(.72f),r,style=Stroke(1.dp.toPx()))
        for(i in 1..4){
            val dx=r*sin(i*.37).toFloat()
            drawOval(Color.White.copy(.24f),Offset(c.x-dx,c.y-r),Size(dx*2,r*2),style=Stroke(.48.dp.toPx()))
            val dy=r*(i-2.5f)*.41f;val half=sqrt(r*r-dy*dy)
            drawLine(Color.White.copy(.24f),Offset(c.x-half,c.y+dy),Offset(c.x+half,c.y+dy),.5.dp.toPx())
        }
        fun land(x:Float,y:Float,a:Float,b:Float,w:Float,h:Float)=((x-a)/w).pow(2)+((y-b)/h).pow(2)<1
        for(i in -27..27)for(j in -27..27){
            val x=i/28f;val y=j/28f
            val dx=x+.04f*sin(18*y);val dy=y+.055f*cos(23*x)
            if(x*x+y*y<.94f&&(land(dx,dy,-.33f,-.02f,.36f,.28f)||land(dx,dy,-.22f,.24f,.18f,.4f)||land(dx,dy,.25f,-.46f,.68f,.27f)||land(dx,dy,.22f,-.16f,.13f,.29f)||land(dx,dy,.66f,.44f,.19f,.12f)||land(dx,dy,.52f,-.25f,.18f,.3f)))
                drawCircle(Color(0xffebffab).copy(.82f),r*.0145f,Offset(c.x+x*r,c.y+y*r))
        }
    }
}
@Composable fun Waves(mod:Modifier){
    Canvas(mod){
        val w=size.width;val h=size.height
        repeat(50){i->drawCircle(Color.White.copy(.74f),(.7f+i%3*.55f).dp.toPx(),Offset(w*((i*1237)%101)/101,h*((i*473)%107)/107))}
        for(i in 0..19){
            val p=Path().apply{
                moveTo(0f,h*.84f+i*3.dp.toPx())
                cubicTo(w*.4f,h*.48f+i*4.dp.toPx(),w*.65f,h*1.2f-i*2.dp.toPx(),w,h*.57f+i*2.dp.toPx())
            }
            drawPath(p,Color.White.copy(.42f),style=Stroke(.75.dp.toPx()))
        }
    }
}
@Composable fun Mist(dark:Boolean){
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(if(dark)listOf(Color(0xff172d1b),Color(0xff07100a),Color(0xff162a12))
        else listOf(Color(0xffecffd3),Color(0xffe3ffc5),Color(0xfffbfff4),Color(0xffe5ffc4))))){
        Globe(Modifier.align(Alignment.TopEnd).offset(65.dp,(-24).dp).size(195.dp).alpha(if(dark).21f else .42f))
        Globe(Modifier.align(Alignment.BottomEnd).offset(78.dp,40.dp).size(235.dp).alpha(.16f))
        Waves(Modifier.matchParentSize().alpha(if(dark).16f else .85f))
    }
}
@Composable fun GardenBanner(content:@Composable BoxScope.()->Unit){
    val motion=remember{Animatable(0f)}
    LaunchedEffect(Unit){motion.animateTo(6f,tween(1300));motion.animateTo(0f,tween(1400))}
    Box(Modifier.fillMaxWidth().shadow(5.dp,RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp))
        .background(Brush.linearGradient(listOf(Color(0xfff4ffd4),Color(0xffd0ff62),Color(0xff71d110),Color(0xff035f20))))
        .border(1.dp,Color.White.copy(.83f),RoundedCornerShape(22.dp))){
        Globe(Modifier.align(Alignment.CenterEnd).offset(x=12.dp).size(148.dp).graphicsLayer{translationY=motion.value.dp.toPx()})
        Waves(Modifier.matchParentSize())
        content()
    }
}
@Composable fun SettingDot(go:()->Unit){
    IconButton(go,Modifier.size(42.dp).shadow(4.dp,CircleShape).background(actionBrush,CircleShape).border(1.dp,Color.White,CircleShape)){
        Icon(Icons.Default.Settings,"Settings",tint=Color.White,modifier=Modifier.size(21.dp))
    }
}
@Composable fun GreenButton(label:String,enabled:Boolean=true,onClick:()->Unit){
    Box(Modifier.fillMaxWidth().heightIn(min=51.dp).clip(RoundedCornerShape(17.dp)).background(if(enabled)actionBrush else Brush.horizontalGradient(listOf(Color(0xff607861),Color(0xff708871))))
        .clickable(enabled=enabled,onClick=onClick).padding(12.dp),contentAlignment=Alignment.Center){Text(label,color=Color.White,fontWeight=FontWeight.Bold)}
}
val tabIcons=listOf(R.drawable.ic_home,R.drawable.ic_chat,R.drawable.ic_translate,R.drawable.ic_history,R.drawable.ic_user,R.drawable.microphone,R.drawable.ic_friends)
@Composable fun Model.Dock(index:Int,go:(Int)->Unit){
    Surface(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=6.dp),shape=RoundedCornerShape(27.dp),color=MaterialTheme.colorScheme.surface.copy(.96f),shadowElevation=8.dp){
        Row(Modifier.padding(5.dp)){
            listOf(0,1,2,5,6,3,4).forEach{i->
                val t=tabs[i]
                val selected=i==index
                val f by animateFloatAsState(if(selected)1f else 0f,tween(200),label="Tab")
                val tint=if(selected)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                Column(Modifier.weight(1f).clip(RoundedCornerShape(23.dp)).background(Color(0xff92ed27).copy(.25f*f))
                    .selectable(selected,onClick={go(i)},role=androidx.compose.ui.semantics.Role.Tab).padding(vertical=7.dp),horizontalAlignment=Alignment.CenterHorizontally){
                    Icon(painterResource(tabIcons[i]),null,Modifier.size(21.dp).scale(1+.08f*f),tint=tint)
                    Text(tr(t),fontSize=9.sp,lineHeight=15.sp,fontWeight=if(selected)FontWeight.Bold else FontWeight.Medium,color=tint,maxLines=1,overflow=TextOverflow.Ellipsis)
                }
            }
        }
    }
}
@Composable fun Model.Header(title:String,sub:String,go:(Int)->Unit,bell:Boolean=false){
    Row(verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f)){Text(title,fontWeight=FontWeight.Bold,fontSize=25.sp,lineHeight=31.sp,letterSpacing=(-.8).sp);Note(sub)}
        if(bell)NotificationBell()
        SettingDot{go(4)}
    }
}
@Composable fun Model.Home(go:(Int)->Unit){
    Header(tr("Hello")+", "+profile.str("name").ifBlank{"Student"}+" 👋","BHSHAI Connect  ·  @"+handle,go,bell=true)
    GardenBanner{
        Column(Modifier.padding(17.dp).fillMaxWidth(.65f),verticalArrangement=Arrangement.spacedBy(7.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){Logo(22.dp);Text("  BHSHAI",fontWeight=FontWeight.Bold,color=forest,fontSize=13.sp)}
            Text("Understand\nAny Language",fontSize=23.sp,lineHeight=25.sp,fontWeight=FontWeight.ExtraBold,color=darkInk,letterSpacing=(-.8).sp)
            Text("Talk, translate and learn in your preferred language.",color=darkInk,fontSize=13.sp,lineHeight=17.sp)
            Button({go(1)},colors=ButtonDefaults.buttonColors(containerColor=forest,contentColor=Color.White)){Text("Start Chatting   →",fontWeight=FontWeight.SemiBold)}
        }
        Column(Modifier.align(Alignment.CenterEnd).padding(end=9.dp,top=44.dp).background(Color(0xff034e1a).copy(.66f),RoundedCornerShape(15.dp)).padding(9.dp),horizontalAlignment=Alignment.End){
            listOf("नमस्ते","வணக்கம்","こんにちは","Hello").forEach{Text(it,color=Color.White,fontSize=12.sp,lineHeight=17.sp)}
        }
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(9.dp)){
        listOf("search" to "Add friends","inbox" to "Messages").forEach{(section,label)->
            Surface({friendsTab=section;go(6)},Modifier.weight(1f),enabled=busy.isEmpty(),shape=RoundedCornerShape(17.dp),
                color=if(section=="search")forest else MaterialTheme.colorScheme.surface,shadowElevation=2.dp){
                Row(Modifier.padding(horizontal=6.dp,vertical=15.dp),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
                    val tint=if(section=="search")Color.White else MaterialTheme.colorScheme.onSurface
                    Icon(painterResource(if(section=="search")R.drawable.ic_friends else R.drawable.ic_chat),null,Modifier.size(20.dp),tint=tint)
                    Text("  "+label,color=tint,fontSize=14.sp,fontWeight=FontWeight.Bold)
                }
            }
        }
    }
    Text("What can I help with?",fontWeight=FontWeight.Bold,fontSize=17.sp)
    val features=listOf("AI Chat","Career Guide","Study Support","Translate","Voice","Personal Guide")
    val captions=listOf("Ask anything","Explore paths","Learn better","Text & files","Speak & listen","Daily advice")
    val icons=listOf(R.drawable.ic_chat,R.drawable.ic_case,R.drawable.ic_book,R.drawable.ic_translate,R.drawable.microphone,R.drawable.ic_heart)
    val tones=listOf(forest,Color(0xff1974ba),Color(0xff268c23),Color(0xffb77908),Color(0xffbe3381),Color(0xff00847f))
    for(row in 0..1)Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        for(col in 0..2){
            val i=row*3+col
            Surface({when(i){
                0->go(1)
                1->{newChat();mode="Career planning";go(1)}
                2->{newChat();mode="Study help";go(1)}
                3->{go(2)}
                4->go(5)
                else->{newChat();mode="Personal guide";go(1)}
            }},Modifier.weight(1f),enabled=busy=="",shape=RoundedCornerShape(17.dp),color=MaterialTheme.colorScheme.surface.copy(.94f),shadowElevation=2.dp){
                Column(Modifier.padding(vertical=12.dp,horizontal=2.dp),horizontalAlignment=Alignment.CenterHorizontally){
                    Box(Modifier.size(36.dp).background(tones[i].copy(.11f),RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center){
                        Icon(painterResource(icons[i]),features[i],Modifier.size(21.dp),tint=tones[i])
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(tr(features[i]),fontWeight=FontWeight.SemiBold,fontSize=12.sp,lineHeight=16.sp,textAlign=TextAlign.Center)
                    Text(captions[i],fontSize=10.sp,lineHeight=15.sp,color=MaterialTheme.colorScheme.onSurfaceVariant,textAlign=TextAlign.Center)
                }
            }
        }
    }
    Stats()
    Row(verticalAlignment=Alignment.CenterVertically){Text("Recent activity",Modifier.weight(1f),fontSize=18.sp,fontWeight=FontWeight.Bold);TextButton({go(3)}){Text("See all")}}
    if(items.isEmpty())Note("Your conversations and translations will appear here.")
    val recent=items.take(4)+listOfNotNull(items.find{it.str("kind")=="chat"},items.find{it.str("kind")=="text"},items.find{it.str("kind")=="text"&&it.optBoolean("favorite")})
    recent.distinctBy{it.str("id")}.forEach{r->Surface({reopen(r,go)},Modifier.fillMaxWidth(),shape=RoundedCornerShape(15.dp)){Column(Modifier.padding(13.dp)){Text(r.str("title"),maxLines=1);Note(r.str("kind")+" · "+r.str("language"))}}}
    Strip{Act("Plan my career"){page="plan"};Act("Find colleges"){page="colleges"};Act("Language packs"){page="packs"}}
}
@Composable fun Model.Stats(used:Int=languages.size){
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface.copy(.88f),RoundedCornerShape(18.dp)).padding(vertical=10.dp)){
        listOf(used to "Languages", items.count{it.str("kind")=="chat"} to "Chats",items.count{it.optBoolean("favorite")} to "Saved").forEach{(n,s)->
            Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){Text("$n",fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.primary);Text(s,fontSize=11.sp)}
        }
    }
}
