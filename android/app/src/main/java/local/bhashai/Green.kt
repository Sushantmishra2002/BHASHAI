package local.bhashai

import androidx.compose.foundation.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*

val accent=Color(0xff4054DF)
val actionBrush=Brush.linearGradient(listOf(Color(0xff4968ef),Color(0xff493bdd)))
@Composable fun Logo(d:Dp=34.dp){
    Image(painterResource(R.drawable.brand),"BHSHAI",Modifier.size(d))
}
@Composable fun Wordmark(){
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)){
        Logo(35.dp)
        Text("BHSHAI",fontWeight=FontWeight.ExtraBold,fontSize=21.sp,letterSpacing=(-.7).sp)
    }
}
@Composable fun Horizon(content:@Composable BoxScope.()->Unit){
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xffe6eeff))){
        Image(painterResource(R.drawable.horizon),null,Modifier.matchParentSize(),contentScale=ContentScale.FillBounds)
        content()
    }
}
@Composable fun PrimaryAction(label:String,enabled:Boolean=true,onClick:()->Unit){
    Button(onClick,Modifier.fillMaxWidth().heightIn(min=52.dp),enabled=enabled,shape=RoundedCornerShape(15.dp),
        colors=ButtonDefaults.buttonColors(containerColor=accent,contentColor=Color.White,
            disabledContainerColor=MaterialTheme.colorScheme.primary.copy(.18f),
            disabledContentColor=MaterialTheme.colorScheme.onSurfaceVariant)){
        Text(label,fontWeight=FontWeight.SemiBold,fontSize=16.sp,textAlign=TextAlign.Center)
    }
}
val tabIcons=listOf(R.drawable.ic_home,R.drawable.ic_chat,R.drawable.ic_translate,R.drawable.ic_history,R.drawable.ic_user,R.drawable.microphone,R.drawable.ic_friends)
@Composable fun Model.Dock(index:Int,go:(Int)->Unit){
    val colors=MaterialTheme.colorScheme
    Surface(color=colors.surface){
        Column{
            HorizontalDivider(color=colors.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(horizontal=4.dp)){
                listOf(0,1,2,6,4).forEach{i->
                    val selected=i==index||i==2&&index==5||i==0&&index==3
                    val tint=if(selected)colors.primary else colors.onSurfaceVariant
                    Column(Modifier.weight(1f).selectable(selected,onClick={go(i)},role=androidx.compose.ui.semantics.Role.Tab)
                        .padding(bottom=8.dp),horizontalAlignment=Alignment.CenterHorizontally){
                        Box(Modifier.width(30.dp).height(3.dp).background(if(selected)tint else Color.Transparent,RoundedCornerShape(2.dp)))
                        Spacer(Modifier.height(8.dp))
                        Icon(painterResource(tabIcons[i]),null,Modifier.size(23.dp),tint=tint)
                        Spacer(Modifier.height(4.dp))
                        Text(if(i==1&&ui=="en")"AI Chat" else tr(tabs[i]),fontSize=11.sp,lineHeight=15.sp,
                            fontWeight=if(selected)FontWeight.Bold else FontWeight.Medium,color=tint,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
@Composable fun SectionTitle(label:String){
    Text(label,fontSize=19.sp,letterSpacing=(-.45).sp,fontWeight=FontWeight.Bold)
}
@Composable fun Model.Header(title:String,sub:String,go:(Int)->Unit){
    Row(verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f)){
            Text(title,fontWeight=FontWeight.Bold,fontSize=28.sp,lineHeight=34.sp,letterSpacing=(-.8).sp)
            if(sub.isNotBlank())Note(sub)
        }
        IconButton({go(4);profilePanel=1}){Icon(Icons.Default.Settings,"Settings",tint=MaterialTheme.colorScheme.onSurfaceVariant)}
    }
}
@Composable fun Model.TranslateHeader(voice:Boolean,go:(Int)->Unit){
    Header(tr("Translate"),"",go)
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant,RoundedCornerShape(16.dp)).padding(4.dp)){
        for(i in listOf(2,5)){
            val selected=voice==(i==5)
            val color=if(selected)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            Row(Modifier.weight(1f).clip(RoundedCornerShape(13.dp)).background(if(selected)MaterialTheme.colorScheme.surface else Color.Transparent)
                .clickable{go(i)}.heightIn(min=43.dp),horizontalArrangement=Arrangement.spacedBy(7.dp,Alignment.CenterHorizontally),verticalAlignment=Alignment.CenterVertically){
                Icon(painterResource(tabIcons[i]),null,Modifier.size(19.dp),tint=color)
                Text(tr(if(i==2)"Text" else "Voice"),color=color,fontWeight=FontWeight.SemiBold)
            }
        }
    }
}
@Composable fun IconTile(icon:Int,shade:Int=0,size:Dp=42.dp){
    val dark=MaterialTheme.colorScheme.surface.luminance()<.5f
    val ink=(if(dark)listOf(0xff9eb9ff,0xffc8a6ff,0xffff9cae,0xffffbf82) else listOf(0xff3659e5,0xff7945dc,0xffd63b6e,0xffb65718))[shade%4]
    val color=Color(ink)
    Box(Modifier.size(size).background(color.copy(if(dark).18f else .1f),RoundedCornerShape(34)),contentAlignment=Alignment.Center){
        Icon(painterResource(icon),null,Modifier.size(size*.50f),tint=color)
    }
}
@Composable fun Entry(icon:Int,label:String,shade:Int=0,detail:String="",open:()->Unit){
    Row(Modifier.fillMaxWidth().clickable(onClick=open).padding(horizontal=14.dp,vertical=12.dp),
        horizontalArrangement=Arrangement.spacedBy(13.dp),verticalAlignment=Alignment.CenterVertically){
        IconTile(icon,shade,38.dp)
        Column(Modifier.weight(1f)){
            Text(label,fontWeight=FontWeight.SemiBold,fontSize=15.sp,lineHeight=21.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
            if(detail.isNotEmpty())Text(detail,fontSize=13.sp,lineHeight=19.sp,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
        Icon(Icons.Default.KeyboardArrowRight,null,tint=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.size(19.dp))
    }
}
@Composable fun Group(content:@Composable ColumnScope.()->Unit){
    Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(19.dp),border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){
        Column(content=content)
    }
}
@Composable fun Rule(){HorizontalDivider(Modifier.padding(start=65.dp),color=MaterialTheme.colorScheme.outlineVariant)}
@Composable fun Model.MyAvatar(d:Dp,open:()->Unit){
    Box(Modifier.size(d).clip(CircleShape).background(actionBrush).clickable(onClick=open),contentAlignment=Alignment.Center){
        photo?.let{Image(it.asImageBitmap(),"Profile photo",Modifier.fillMaxSize(),contentScale=ContentScale.Crop)}
            ?:Text(profile.str("name").ifBlank{handle}.take(1).uppercase().ifBlank{"B"},fontSize=(d.value*.42f).sp,color=Color.White,fontWeight=FontWeight.Bold)
    }
}
@Composable fun Model.Home(go:(Int)->Unit){
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Wordmark()
        Spacer(Modifier.weight(1f))
        NotificationBell()
        MyAvatar(38.dp){go(4)}
    }
    Horizon{
        Column(Modifier.padding(horizontal=21.dp,vertical=22.dp),verticalArrangement=Arrangement.spacedBy(15.dp)){
            Text("What’s on\nyour mind?",fontSize=27.sp,lineHeight=31.sp,fontWeight=FontWeight.ExtraBold,color=Color(0xff14254a),letterSpacing=(-.85).sp)
            Button({go(1)},shape=CircleShape,colors=ButtonDefaults.buttonColors(containerColor=accent,contentColor=Color.White),
                contentPadding=PaddingValues(horizontal=17.dp,vertical=10.dp)){
                Text("Ask AI",fontWeight=FontWeight.Bold,fontSize=15.sp)
                Spacer(Modifier.width(9.dp))
                Icon(Icons.Default.ArrowForward,null,Modifier.size(17.dp))
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(vertical=5.dp)){
        listOf("Messages","Add friends","Voice","History").forEachIndexed{i,label->
            Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(enabled=busy.isEmpty()){
                when(i){
                    0->{friendsTab="inbox";go(6)}
                    1->{friendsTab="search";go(6)}
                    2->go(5)
                    else->go(3)
                }
            }.padding(vertical=4.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(7.dp)){
                IconTile(listOf(R.drawable.ic_chat,R.drawable.ic_friends,R.drawable.microphone,R.drawable.ic_history)[i],i,50.dp)
                Text(tr(label),fontWeight=FontWeight.Medium,fontSize=12.sp,lineHeight=16.sp,textAlign=TextAlign.Center)
            }
        }
    }
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        SectionTitle("Recent activity")
        Spacer(Modifier.weight(1f))
        TextButton({go(3)}){Text("See all")}
    }
    Group{
        if(items.isEmpty()){
            Row(Modifier.padding(18.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
                IconTile(R.drawable.ic_history)
                Column{Text("No activity yet",fontWeight=FontWeight.SemiBold);Note("Your AI chats and translations will appear here.")}
            }
        }
        items.take(3).forEachIndexed{i,r->
            if(i>0)Rule()
            val kind=r.str("kind")
            val icon=when(kind){"chat"->R.drawable.ic_chat;"voice"->R.drawable.microphone;else->R.drawable.ic_translate}
            Entry(icon,r.str("title").ifBlank{kind},if(kind=="chat")0 else 1,
                listOf(kind.replaceFirstChar{it.uppercase()},r.str("language")).filter{it.isNotEmpty()}.joinToString(" · ")){reopen(r,go)}
        }
    }
    SectionTitle("Explore")
    Group{
        listOf("Study help","Career planning","Personal guide").forEachIndexed{i,label->
            if(i>0)Rule()
            Entry(listOf(R.drawable.ic_book,R.drawable.ic_case,R.drawable.ic_heart)[i],tr(label),i){
                if(busy.isEmpty()){newChat();mode=label;go(1)}
            }
        }
    }
    SectionTitle("More tools")
    Group{
        Entry(R.drawable.ic_case,tr("Plan my career"),3){page="plan"}
        Rule()
        Entry(R.drawable.ic_book,tr("Find colleges"),1){page="colleges"}
        Rule()
        Entry(R.drawable.ic_translate,tr("Language packs")){page="packs"}
    }
}
@Composable fun Model.Stats(used:Int=languages.size){
    Row(Modifier.fillMaxWidth().padding(vertical=6.dp)){
        listOf(used to "Languages",items.count{it.str("kind")=="chat"} to "Chats",items.count{it.optBoolean("favorite")} to "Saved").forEach{(n,s)->
            Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){
                Text("$n",fontWeight=FontWeight.Bold,fontSize=19.sp)
                Text(s,fontSize=12.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
