package app.musicode.player

import android.content.SharedPreferences
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import app.musicode.core.*
import kotlin.math.*

@Composable private fun Dial(label:String,value:Int,range:IntRange,unit:String="",shown:String=value.toString(),change:(Int)->Unit){
    val touch=LocalHapticFeedback.current
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Text(label,Modifier.weight(1f))
        Text("$shown $unit",fontFamily=FontFamily.Monospace,color=mint)
    }
    ThinSlider((value-range.first).toFloat()/(range.last-range.first),{
        val n=(it*(range.last-range.first)).roundToInt()+range.first
        if(n!=value){
            if(n==0)touch.performHapticFeedback(HapticFeedbackType.LongPress)
            change(n)
        }
    })
}

@Composable private fun Band(hz:Int,db:Int,change:(Int)->Unit){
    val color=mint
    val touch=LocalHapticFeedback.current
    val apply by rememberUpdatedState(change)
    val latest by rememberUpdatedState(db)
    val shown by androidx.compose.animation.core.animateFloatAsState(db.toFloat(),androidx.compose.animation.core.tween(85),label="band")
    Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)){
        Text(if(db>0)"+$db" else db.toString(),fontSize=11.sp,color=color,fontFamily=FontFamily.Monospace)
        Canvas(Modifier.fillMaxWidth().height((androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp*.21f).coerceIn(112f,190f).dp).semantics{
            contentDescription="$hz Hz"
            progressBarRangeInfo=ProgressBarRangeInfo(db.toFloat(),-12f..12f,23)
            setProgress{apply(it.roundToInt().coerceIn(-12,12));true}
        }.pointerInput(hz){
            val margin=3.dp.toPx()
            awaitEachGesture{
                val down=awaitFirstDown()
                down.consume()
                fun set(y:Float){
                    val n=(12-24*(y-margin)/(size.height-2*margin)).roundToInt().coerceIn(-12,12)
                    if(n!=latest){
                        if(n==0)touch.performHapticFeedback(HapticFeedbackType.LongPress)
                        apply(n)
                    }
                }
                set(down.position.y)
                do{
                    val point=awaitPointerEvent().changes.firstOrNull{it.id==down.id}?:break
                    point.consume()
                    set(point.position.y)
                }while(point.pressed)
            }
        }){
            val pad=3.dp.toPx()
            val y=pad+(12-shown)*(size.height-2*pad)/24
            val p=Offset(center.x,y)
            drawLine(Color(0xffe9e9ed),Offset(center.x,pad),Offset(center.x,size.height-pad),5.dp.toPx(),StrokeCap.Round)
            drawLine(color,p,Offset(center.x,size.height-pad),5.dp.toPx(),StrokeCap.Round)
            drawCircle(Color.White,10.dp.toPx(),p)
            drawCircle(Color(0xff676775),8.dp.toPx(),p)
        }
        Text(if(hz>=1000)"${hz/1000}k" else "$hz",fontSize=11.sp,fontFamily=FontFamily.Monospace)
    }
}

@Composable fun SoundScreen(prefs:SharedPreferences,ru:Boolean,close:()->Unit){
    fun tr(a:String,b:String)=if(ru)a else b
    var id by remember{mutableStateOf(prefs.getString("output","speaker")!!)}
    var estimated by remember{mutableStateOf(prefs.getBoolean("estimated",true))}
    DisposableEffect(prefs){
        val listener=SharedPreferences.OnSharedPreferenceChangeListener{p,k->
            if(k=="output"||k=="estimated"){
                id=p.getString("output","speaker")!!
                estimated=p.getBoolean("estimated",true)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose{prefs.unregisterOnSharedPreferenceChangeListener(listener)}
    }
    key(id){
        val pref="dsp:$id"
        var s by remember{mutableStateOf(Sound.decode(prefs.getString(pref,null)))}
        var saved by remember{mutableStateOf(prefs.getStringSet("presets:$id",emptySet()).orEmpty())}
        var saving by remember{mutableStateOf(false)}
        var name by remember{mutableStateOf("")}
        var selected by remember{mutableIntStateOf(0)}
        fun set(v:Sound){
            if(v!=s){
                s=v
                prefs.edit().putString(pref,v.encode()).apply()
            }
        }
        val output=when(id){
            "speaker"->tr("Динамик","Speaker")
            "wired"->tr("Проводные наушники","Wired headphones")
            "bt"->"Bluetooth"
            else->id.substringAfter(':')
        }
        if(saving)AlertDialog(onDismissRequest={saving=false},title={Text(tr("Новый пресет","New preset"))},
            text={OutlinedTextField(name,{name=it.take(36)},singleLine=true)},
            confirmButton={TextButton({
                val n=name.trim()
                saved=saved+n
                prefs.edit().putStringSet("presets:$id",saved).putString("preset:${id.length}:$id:$n",s.encode()).apply()
                saving=false;name=""
            },enabled=name.isNotBlank()&&name.trim() !in saved){Text(tr("Сохранить","Save"))}})
        Header(tr("Звук","Sound"),close)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())){
            var more by remember{mutableStateOf(false)}
            Row(Modifier.fillMaxWidth().background(panel,card).border(1.dp,edge,card).clickable{more=!more}.padding(15.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
                Box(Modifier.size(44.dp).background(Color(0x22888888),androidx.compose.foundation.shape.RoundedCornerShape(13.dp)),contentAlignment=Alignment.Center){Glyph(R.drawable.mc_out,null,tint=mint)}
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                    Text(output,fontWeight=FontWeight.SemiBold,maxLines=1)
                    Text(if(estimated)tr("Предполагаемый выход","Estimated output") else when(id.substringBefore(':')){"bt"->"Bluetooth";"usb"->"USB";else->tr("Выход мультимедиа","Media output")},color=dims,fontSize=13.sp,lineHeight=16.sp)
                }
                Tap(R.drawable.mc_down,tr("Профиль","Profile")){more=!more}
            }
            if(more)MenuLine(tr("Сохранить пресет","Save preset"),icon=R.drawable.mc_add){saving=true}
            Subhead(tr("Пресет устройства","Device preset"))
            Row(Modifier.padding(bottom=14.dp).horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)){
                saved.sorted().forEach{n->
                    val v=Sound.decode(prefs.getString("preset:${id.length}:$id:$n",null))
                    Chip(n,v==s){set(v)}
                }
                listOf(tr("Ровный","Flat") to Sound(),tr("Больше баса","More bass") to Sound(pre=-5,bass=5),
                    tr("Голос","Voice") to Sound(pre=-3,bands=listOf(-3,-2,-1,0,1,2,3,2,0,-1))).forEach{(label,v)->
                    Chip(label,v==s){set(v)}
                }
            }
            val curve=remember(s){
                val signal=Signal(s,48000,2)
                List(121){signal.response(20*1000.0.pow(it/120.0)).toFloat()}
            }
            val accent=mint
            Column(Modifier.background(panel,card).border(1.dp,edge,card).padding(15.dp)){
                Row(Modifier.fillMaxWidth().height(40.dp).clickable{set(s.copy(parametric=!s.parametric))},verticalAlignment=Alignment.CenterVertically){
                    Text(tr("Эквалайзер","Equalizer"),Modifier.weight(1f),fontWeight=FontWeight.SemiBold)
                    Text(if(s.parametric)tr("Параметрический","Parametric") else tr("10 полос","10 bands"),color=mint)
                }
                Canvas(Modifier.padding(top=10.dp,bottom=20.dp).fillMaxWidth().height(84.dp)){
                    for(i in 1..4)drawLine(Color.Gray.copy(.35f),Offset(0f,size.height*i/4),Offset(size.width,size.height*i/4))
                    val line=Path()
                    curve.forEachIndexed{i,v->
                        val y=center.y-v.coerceIn(-24f,24f)*size.height/48
                        if(i==0)line.moveTo(0f,y)else line.lineTo(size.width*i/120,y)
                    }
                    drawPath(line,accent,style=Stroke(2.5.dp.toPx()))
                }
                if(!s.parametric){
                    Row{centers.forEachIndexed{i,hz->
                        Box(Modifier.weight(1f)){Band(hz,s.bands[i]){n->set(s.copy(bands=s.bands.toMutableList().also{it[i]=n}))}}
                    }}
                }else{
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                        repeat(5){i->FilterChip(selected==i,{selected=i},{Text((i+1).toString())})}
                    }
                    val peak=s.peaks[selected]
                    fun adjust(v:Peak)=set(s.copy(peaks=s.peaks.toMutableList().also{it[selected]=v}))
                    Dial(tr("Частота","Frequency"),(1000*log10(peak.hz/20.0)/3).roundToInt(),0..1000,"Hz",peak.hz.toString()){
                        adjust(peak.copy(hz=(20*1000.0.pow(it/1000.0)).roundToInt()))
                    }
                    Dial(tr("Усиление","Gain"),peak.db,-12..12,"dB"){adjust(peak.copy(db=it))}
                    Dial("Q",peak.q10,3..100,shown=(peak.q10/10.0).toString()){adjust(peak.copy(q10=it))}
                }
            }

            Spacer(Modifier.height(16.dp))
            Dial(tr("Предусилитель","Preamp"),s.pre,-18..12,"dB"){set(s.copy(pre=it))}
            Dial(tr("Баланс","Balance"),s.balance,-100..100,"%"){set(s.copy(balance=it))}
            Dial(tr("Усиление басов","Bass boost"),s.bass,0..12,"dB"){set(s.copy(bass=it))}
            Row(verticalAlignment=Alignment.CenterVertically){
                Text(tr("Обработка звука","Audio processing"),Modifier.weight(1f))
                Switch(s.enabled,{set(s.copy(enabled=it))})
            }
            MenuLine(tr("Сохранить пресет","Save preset"),icon=R.drawable.mc_add){saving=true}
            if(curve.max()>0.5f)Text(tr("Возможна перегрузка. Уменьши предусиление.","Clipping possible. Lower the preamp."),color=mint,fontSize=13.sp)
            Text(tr("АЧХ рассчитана для 48 кГц. Обработка доступна для PCM 16 бит.","Response at 48 kHz. Processing applies to 16-bit PCM."),color=dims,fontSize=12.sp)
        }
    }
}


@Composable fun ThinSlider(fraction:Float,change:(Float)->Unit,finish:()->Unit={},height:Int=41){
    val done by rememberUpdatedState(finish)
    val shown by androidx.compose.animation.core.animateFloatAsState(fraction,androidx.compose.animation.core.tween(70),label="level")
    val accent=mint
    val apply by rememberUpdatedState(change)
    Canvas(Modifier.fillMaxWidth().height(height.dp).semantics{
        progressBarRangeInfo=ProgressBarRangeInfo(fraction,0f..1f)
        setProgress{apply(it.coerceIn(0f,1f));done();true}
    }.pointerInput(Unit){
        awaitEachGesture{
            val down=awaitFirstDown()
            down.consume()
            apply((down.position.x/size.width).coerceIn(0f,1f))
            do{
                val e=awaitPointerEvent().changes.firstOrNull{it.id==down.id}?:break
                e.consume()
                apply((e.position.x/size.width).coerceIn(0f,1f))
                if(!e.pressed)done()
            }while(e.pressed)
        }
    }){
        val p=Offset(10.dp.toPx()+(size.width-20.dp.toPx())*shown,center.y)
        drawLine(Color(0xffe9e9ed),Offset(3.dp.toPx(),p.y),Offset(size.width-3.dp.toPx(),p.y),5.dp.toPx(),StrokeCap.Round)
        drawLine(accent,Offset(3.dp.toPx(),p.y),p,5.dp.toPx(),StrokeCap.Round)
        drawCircle(Color.White,10.dp.toPx(),p)
        drawCircle(Color(0xff676775),8.dp.toPx(),p)
    }
}
