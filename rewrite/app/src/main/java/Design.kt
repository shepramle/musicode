package app.musicode.player

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

val edge=Color(0xff222222)
val ink=Color(0xff08110f)
val card=RoundedCornerShape(17.dp)
val pill=RoundedCornerShape(28.dp)
val titleFont=androidx.compose.ui.text.TextStyle(fontSize=28.sp,lineHeight=34.sp,letterSpacing=(-1).sp,fontWeight=FontWeight.Bold)
@Composable fun Glyph(id:Int,desc:String?,size:Int=22,tint:Color=LocalContentColor.current){
    val color by androidx.compose.animation.animateColorAsState(tint,label="glyph")
    androidx.compose.animation.Crossfade(id,label="symbol"){Icon(painterResource(it),desc,Modifier.size(size.dp),tint=color)}
}
@Composable fun Tap(id:Int,label:String,size:Int=22,tint:Color=LocalContentColor.current,width:Int=34,action:()->Unit){
    Box(Modifier.size(width.dp,40.dp).clip(rounded).pressMotion(action),contentAlignment=Alignment.Center){Glyph(id,label,size,tint)}
}
@Composable fun Tool(icon:Int,label:String,on:Boolean=false,action:()->Unit){
    val color=if(on)mint else Color.White
    Column(Modifier.widthIn(min=53.dp).heightIn(min=40.dp).pressMotion(action),verticalArrangement=Arrangement.spacedBy(5.dp),horizontalAlignment=Alignment.CenterHorizontally){
        Glyph(icon,null,tint=color)
        Text(label,fontSize=11.sp,lineHeight=14.sp,color=color)
    }
}
@Composable fun Chip(label:String,selected:Boolean=false,icon:Int?=null,height:Int=35,action:()->Unit){
    val textColor by androidx.compose.animation.animateColorAsState(if(selected)ink else Color.White,label="text")
    val bg by androidx.compose.animation.animateColorAsState(if(selected)mint else panel,label="chip")
    Row(Modifier.heightIn(min=height.dp).clip(pill).background(bg)
        .border(1.dp,if(selected)mint else edge,pill).pressMotion(action).padding(horizontal=13.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)){
        icon?.let{Glyph(it,null,tint=textColor)}
        Text(label,color=textColor,fontSize=14.sp,fontWeight=if(selected)FontWeight.SemiBold else FontWeight.Normal)
    }
}
@Composable fun Primary(label:String,action:()->Unit){
    Box(Modifier.padding(vertical=6.dp).fillMaxWidth().heightIn(min=48.dp).clip(pill).background(mint).pressMotion(action),contentAlignment=Alignment.Center){
        Text(label,color=ink,fontSize=14.sp,fontWeight=FontWeight.SemiBold)
    }
}
@Composable fun Header(label:String,back:()->Unit){
    Row(Modifier.padding(bottom=8.dp).fillMaxWidth().height(56.dp),horizontalArrangement=Arrangement.spacedBy(5.dp),verticalAlignment=Alignment.CenterVertically){
        Tap(R.drawable.mc_back,"Back",action=back)
        Text(label,fontSize=23.sp,letterSpacing=(-.7).sp,fontWeight=FontWeight.Bold)
    }
}
@Composable fun Subhead(label:String){
    Text(label,Modifier.padding(top=16.dp,bottom=10.dp),fontWeight=FontWeight.Bold,fontSize=17.sp,lineHeight=21.sp)
}
@Composable fun MenuLine(title:String,right:String?=null,icon:Int?=null,active:Boolean=false,action:()->Unit){
    Row(Modifier.fillMaxWidth().heightIn(min=52.dp).pressMotion(action).padding(horizontal=4.dp),verticalAlignment=Alignment.CenterVertically){
        Text(title,Modifier.weight(1f),color=if(active)mint else Color.White)
        right?.let{Text(it,color=mint)}
        icon?.let{Glyph(it,null,tint=if(active)mint else Color.White)}
    }
}
@Composable fun AlbumRail(s:RowData,modifier:Modifier,highlight:Boolean=false){
    Column(modifier,verticalArrangement=Arrangement.spacedBy(4.dp)){
        Text(s.title,Modifier.basicMarquee(),fontSize=15.sp,lineHeight=18.sp,maxLines=1,fontWeight=FontWeight.SemiBold,color=if(highlight)mint else Color.White)
        Text(s.artist.ifBlank{s.album},maxLines=1,overflow=TextOverflow.Ellipsis,color=dims,fontSize=13.sp,lineHeight=16.sp)
    }
}
@Composable fun LaunchPad(ru:Boolean,roots:List<String>,checked:Set<String>,toggle:(String)->Unit,choose:()->Unit,open:()->Unit){
    Column(Modifier.fillMaxSize()){
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())){
            Column(Modifier.padding(start=4.dp,end=4.dp,top=36.dp,bottom=24.dp)){
                Glyph(R.drawable.mc_folder,null,66,mint)
                Spacer(Modifier.height(30.dp))
                Text(if(ru)"Твоя музыка" else "Your music",fontSize=34.sp,fontWeight=FontWeight.Bold,letterSpacing=(-1).sp,lineHeight=42.sp)
                Spacer(Modifier.height(16.dp))
                Text(if(ru)"Выбери папки для musicode. Остальные записи останутся за пределами библиотеки." else "Choose folders for musicode. Only their tracks will appear in the library.",color=dims,fontSize=13.sp,lineHeight=20.sp)
            }
            roots.forEach{tree->MenuLine(rootName(tree),icon=if(tree in checked)R.drawable.mc_check else R.drawable.mc_add,active=tree in checked){toggle(tree)}}
            if(checked.isNotEmpty())MenuLine(if(ru)"Выбрать папку" else "Choose folder",icon=R.drawable.mc_add,active=true,action=choose)
        }
        Primary(if(checked.isEmpty()){if(ru)"Выбрать папку" else "Choose folder"}else if(ru)"Открыть библиотеку" else "Open library",if(checked.isEmpty())choose else open)
    }
}
