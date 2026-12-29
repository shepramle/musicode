package app.musicode.player

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.*

@Composable fun ColumnScope.WidgetPreview(s:RowData?,ru:Boolean,opacity:Float,change:(Float)->Unit,commit:()->Unit,back:()->Unit,player:androidx.media3.common.Player?,playing:Boolean,prev:()->Unit,toggle:()->Unit,next:()->Unit){
    Header(if(ru)"Виджеты" else "Widgets",back)
    Column(Modifier.fillMaxWidth().weight(1f).background(Brush.linearGradient(listOf(Color(0xff306365),Color(0xff342737))),RoundedCornerShape(22.dp)).verticalScroll(rememberScrollState()).padding(12.dp)){
        for(size in listOf(1,2,4)){
            Text("4 × $size")
            Column(Modifier.padding(vertical=12.dp).fillMaxWidth().background(Color(0xff111111).copy(alpha=opacity/100),RoundedCornerShape(22.dp)).padding(if(size==1)6.dp else 14.dp)){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(if(size==1)0.dp else 12.dp)){
                    val mod=if(size==4)Modifier.fillMaxWidth().height(170.dp) else if(size==1)Modifier.size(34.dp) else Modifier.fillMaxWidth(.25f).aspectRatio(1f)
                    if(s!=null)Art(s,mod,384)else Image(painterResource(R.drawable.mc_art_0),null,mod.clip(rounded),contentScale=ContentScale.Crop)
                    if(size!=4){
                        if(size==1&&s!=null)Column(Modifier.weight(1f).padding(horizontal=4.dp)){
                            Text(s.title,Modifier.basicMarquee(),fontSize=13.sp,maxLines=1,fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold)
                            Text(s.artist,fontSize=11.sp,color=dims,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }else if(s!=null)AlbumRail(s,Modifier.weight(1f))else Text("musicode",Modifier.weight(1f))
                    }
                    if(size==1)WidgetButtons(player,playing,prev,toggle,next,30)
                }
                if(size==4)Text(s?.title?:"musicode",Modifier.padding(top=6.dp),maxLines=1)
                if(size!=1)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                    WidgetButtons(player,playing,prev,toggle,next)
                }
            }
        }
    }
    Text(if(ru)"Прозрачность" else "Transparency",Modifier.padding(top=14.dp),fontSize=17.sp,fontWeight=androidx.compose.ui.text.font.FontWeight.Bold,lineHeight=21.sp)
    ThinSlider((100-opacity)/100,{change(100-it*100)},commit,23)
}




@Composable private fun WidgetButtons(p:androidx.media3.common.Player?,playing:Boolean,prev:()->Unit,toggle:()->Unit,next:()->Unit,width:Int=34){
    val mode=p?.repeatMode?:0
    Tap(R.drawable.mc_shuffle,"Shuffle",width=width,tint=if(p?.shuffleModeEnabled==true)mint else Color.White){if(p!=null)p.shuffleModeEnabled=!p.shuffleModeEnabled}
    Tap(R.drawable.mc_prev,"Previous",width=width,action=prev)
    Tap(if(playing)R.drawable.mc_pause else R.drawable.mc_play,"Play",width=width,action=toggle)
    Tap(R.drawable.mc_next,"Next",width=width,action=next)
    Tap(if(mode==1)R.drawable.mc_repeat_one else R.drawable.mc_repeat,"Repeat",width=width,tint=if(mode!=0)mint else Color.White){p?.repeatMode=(mode+1)%3}
}
