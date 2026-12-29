package app.musicode.player

import android.content.*
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.media3.common.*
import androidx.media3.session.*
import app.musicode.core.childOf
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.*

val rounded=RoundedCornerShape(16.dp)
fun stamp(ms:Long)=if(ms<0)"–:––" else "${ms/60000}:"+((ms/1000)%60).toString().padStart(2,'0')

fun List<RowData>.cueOrder():List<RowData>{
    if(none{"#musicode-cue=" in it.doc})return this
    return sortedWith(compareBy<RowData>{it.doc.substringBeforeLast("#musicode-cue=")}
        .thenBy{it.doc.substringAfterLast("#musicode-cue=","").toLongOrNull()?:0})
}
val RowData.group get()=album+"\u0000"+path
class Main:ComponentActivity(){
    private val vm:LibraryModel by viewModels()
    private var player by mutableStateOf<MediaController?>(null)
    private var close:(()->Unit)?=null
    private fun tr(a:String,b:String)=if(vm.ru)a else b
    private fun message(s:String)=Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        enableEdgeToEdge(SystemBarStyle.dark(0),SystemBarStyle.dark(0))
        setContent {
            Screen()
        }
    }
    override fun onStart(){
        super.onStart();vm.watch()
        var active=true
        val future=MediaController.Builder(this,SessionToken(this,ComponentName(this,Playback::class.java))).buildAsync()
        future.addListener({if(active)runCatching{player=future.get()}.onFailure{message(tr("Плеер недоступен","Player unavailable"))}},ContextCompat.getMainExecutor(this))
        close={active=false;player=null;MediaController.releaseFuture(future)}
    }
    override fun onStop(){vm.unwatch();close?.invoke();close=null;super.onStop()}

    @OptIn(ExperimentalMaterial3Api::class,ExperimentalSharedTransitionApi::class)
    @Composable fun Screen(p:Player?=player,start:String="library",sharedArt:Boolean=true,readDetails:(android.content.Context,RowData)->String=::details){
        val pick=rememberLauncherForActivityResult(object:ActivityResultContracts.OpenDocumentTree(){
            override fun createIntent(context:Context,input:Uri?)=super.createIntent(context,input).putExtra(Intent.EXTRA_LOCAL_ONLY,true)
        }){it?.let(vm::add)}
        var rootsPage by rememberSaveable{mutableStateOf(start=="roots")}
        var widgetsPage by rememberSaveable{mutableStateOf(start=="widgets")}
        var soundOpen by rememberSaveable{mutableStateOf(start=="sound")}
        var settings by rememberSaveable{mutableStateOf(start=="settings")}
        val prefs=remember{getSharedPreferences("musicode",0)}
        var mode by remember{mutableIntStateOf(prefs.getInt("theme03",0))}
        var order by remember{mutableStateOf(prefs.getString("tabs03","0132")!!)}
        var tab by rememberSaveable{mutableIntStateOf(prefs.getInt("lastTab",1).takeIf{it in 0..3&&it.digitToChar() in order}?:order.first().digitToInt())}
        var album by rememberSaveable{mutableStateOf("")}
        var playlist by rememberSaveable{mutableStateOf("")}
        var collections by remember{mutableStateOf(prefs.getStringSet("lists03",emptySet()).orEmpty())}
        var draft by rememberSaveable{mutableStateOf("")}
        var creating by remember{mutableStateOf(false)}
        var editing by remember{mutableStateOf<RowData?>(null)}
        var coverId by rememberSaveable{mutableStateOf("")}
        var waveform by remember{mutableStateOf(prefs.getBoolean("waveform",true))}
        val imagePick=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
            if(uri!=null&&coverId.isNotEmpty())runCatching{
                contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                getSharedPreferences("covers",0).edit().putString(coverId,uri.toString()).apply()
                manualCovers[coverId]=uri.toString()
            }.onFailure{message(tr("Нет доступа к изображению","Image access unavailable"))}
        }
        var menu by remember{mutableStateOf<RowData?>(null)}
        var slot by remember{mutableIntStateOf(prefs.getInt("slot",0))}
        var queueNames by remember{mutableStateOf(prefs.ids("queueNames").ifEmpty{listOf(tr("Основная","Main"))})}
        var nameDialog by remember{mutableStateOf("")}
        var newName by remember{mutableStateOf("")}
        var timerDialog by remember{mutableStateOf(false)}
        var sleep by remember{mutableLongStateOf(prefs.getLong("sleep",0))}
        var opacity by remember{mutableFloatStateOf(prefs.getInt("widgetOpacity",90).toFloat())}
        DisposableEffect(prefs){
            val listener=SharedPreferences.OnSharedPreferenceChangeListener{_,k->if(k=="sleep")sleep=prefs.getLong(k,0)}
            prefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose{prefs.unregisterOnSharedPreferenceChangeListener(listener)}
        }
        var queue by rememberSaveable{mutableStateOf(start=="queue")}
        var cols by remember{mutableIntStateOf(prefs.getInt("cols",2))}
        var change by remember{mutableIntStateOf(0)}
        val haptic=LocalHapticFeedback.current
        fun swipe(){haptic.performHapticFeedback(HapticFeedbackType.LongPress)}

        fun playlistKeys(name:String):List<String>{
            val array=org.json.JSONArray(prefs.getString("sequence03:$name","[]"))
            return List(array.length()){array.getString(it)}
        }
        fun addTo(name:String,s:RowData){
            val ids=playlistKeys(name)+s.key
            prefs.edit().putString("sequence03:$name",org.json.JSONArray(ids).toString()).apply()
            menu=null;change++
        }
        var flat by rememberSaveable{mutableStateOf(false)}
        var path by rememberSaveable{mutableStateOf("")}
        var query by rememberSaveable{mutableStateOf("")}
        var search by rememberSaveable{mutableStateOf(false)}
        var expanded by rememberSaveable{mutableStateOf(start=="player"||start=="queue"||(start=="library"&&prefs.getBoolean("lastPlayer",false)))}
        val smart=mapOf("~new" to tr("Недавно добавленные","Recently added"),"~top" to tr("Часто слушаю","Most played"),"~zero" to tr("Ещё не играли","Never played"))
        LaunchedEffect(tab,expanded){prefs.edit().putInt("lastTab",tab).putBoolean("lastPlayer",expanded).apply()}
        var revision by remember{mutableIntStateOf(0)}
        DisposableEffect(p){
            val listener=object:Player.Listener{
                override fun onEvents(player:Player,events:Player.Events){revision++}

            }
            p?.addListener(listener)
            onDispose{p?.removeListener(listener)}
        }
        val byId=remember(vm.rows){vm.rows.associateBy{it.key}}
        val active=remember(p,revision,byId){byId[p?.currentMediaItem?.mediaId]}
        fun turn(direction:Int):Boolean{
            if(p==null)return false
            if(direction<0&&p.hasNextMediaItem())p.seekToNextMediaItem()
            else if(direction>0&&p.hasPreviousMediaItem())p.seekToPreviousMediaItem()
            else return false
            swipe()
            return true
        }
        val scope=rememberCoroutineScope()
        var pending by remember{mutableStateOf<Job?>(null)}
        fun play(list:List<RowData>,index:Int=0){
            if(p==null){message(tr("Плеер подключается","Connecting"));return}
            pending?.cancel()
            pending=scope.launch{
                val items=withContext(Dispatchers.Default){list.map{it.item()}}
                if(player===p && items.isNotEmpty()){p.setMediaItems(items,index,app.musicode.core.resumePosition(list[index].duration,prefs.getLong("resume:"+list[index].key,0)));p.prepare();p.play()}
            }
        }
        val appContext=applicationContext
        val stats=remember{getSharedPreferences("libraryAdded",0)}
        var statsChange by remember{mutableIntStateOf(0)}
        DisposableEffect(prefs){
            val callback=SharedPreferences.OnSharedPreferenceChangeListener{_,k->if(k?.startsWith("plays:")==true)statsChange++}
            prefs.registerOnSharedPreferenceChangeListener(callback)
            onDispose{prefs.unregisterOnSharedPreferenceChangeListener(callback)}
        }
        fun replaceList(name:String,keys:List<String>){
            collections=collections+name
            prefs.edit().putStringSet("lists03",collections).putString("sequence03:$name",org.json.JSONArray(keys).toString()).apply()
            change++
        }
        var exportName by rememberSaveable{mutableStateOf("")}
        val exporter=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")){uri->
            if(uri!=null)scope.launch{
                val ids=playlistKeys(exportName)
                val rows=vm.rows
                runCatching{withContext(Dispatchers.IO){
                    val entries=app.musicode.core.inPlaylistOrder(rows,ids){it.key}
                    require(entries.size==ids.size)
                    appContext.writeList(uri,entries)
                }}.onSuccess{message(tr("Плейлист сохранён","Playlist saved"))}
                .onFailure{message(tr("Не удалось сохранить. Проверь доступ к трекам.","Export failed. Check available tracks."))}
            }
        }
        val importer=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
            if(uri!=null)scope.launch{
                val rows=vm.rows
                runCatching{withContext(Dispatchers.IO){appContext.readList(uri,rows)}}.onSuccess{result->
                    if(result.keys.isNotEmpty()){
                        val base=uri.lastPathSegment.orEmpty().substringAfterLast('/').substringAfterLast(':').substringBeforeLast('.').ifBlank{"M3U"}
                        var name=base;var suffix=2
                        while(name in collections){name="$base ${suffix++}"}
                        replaceList(name,result.keys)
                        playlist="+$name"
                    }
                    message(tr("Добавлено","Added")+" · "+result.keys.size+"   "+tr("Пропущено","Skipped")+" · "+result.skipped)
                }.onFailure{message(tr("Ошибка чтения плейлиста","Playlist import failed"))}
            }
        }
        fun loadSlot(n:Int,restore:Boolean=false){
            if(p==null)return
            val ids=prefs.ids("queue:$n")
            val (tracks,index)=app.musicode.core.restoredOrder(ids,prefs.getInt("index:$n",0),vm.rows.associateBy{it.key})
            if(tracks.size!=ids.size){
                message(tr("Часть треков недоступна. Проверь папки.","Some tracks are missing. Check folders."))
                return
            }
            val position=if(tracks.getOrNull(index)?.key==prefs.getString("cursor:$n",null))prefs.getLong("position:$n",0) else 0L
            val running=!restore&&p.playWhenReady
            pending?.cancel()
            if(!restore && (p.mediaItemCount>0||prefs.ids("queue:$slot").isEmpty()))prefs.writeQueue(slot,p)
            slot=n
            p.pause()
            if(tracks.isEmpty()){p.clearMediaItems();expanded=false}
            else{
                p.setMediaItems(tracks.map{it.item()},index,position)
                p.prepare()
                if(running)p.play()
            }
            prefs.edit().putInt("slot",n).apply()
        }
        var restored by remember(p){mutableStateOf(false)}
        LaunchedEffect(p,vm.busy,vm.rows){
            if(!restored&&p!=null&&!vm.busy&&vm.rows.isNotEmpty()){
                restored=true
                if(p.mediaItemCount==0&&prefs.ids("queue:$slot").isNotEmpty())loadSlot(slot,true)
            }
        }
        DisposableEffect(p,slot){
            val owner=slot
            val observer=object:Player.Listener{
                override fun onTimelineChanged(timeline:androidx.media3.common.Timeline,reason:Int){
                    if(p!=null&&owner==slot&&reason==Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED&&p.mediaItemCount>0)
                        prefs.writeQueue(owner,p)
                }
            }
            p?.addListener(observer)
            onDispose{p?.removeListener(observer)}
        }
        fun back(){
            when{
                widgetsPage->widgetsPage=false
                rootsPage->rootsPage=false
                soundOpen->soundOpen=false
                settings->settings=false
                expanded->expanded=false
                search->{search=false;query=""}
                album.isNotEmpty()->album=""
                playlist.isNotEmpty()->playlist=""
                else->path=if(flat)"" else path.substringBeforeLast('/',"")
            }
        }
        BackHandler(widgetsPage||rootsPage||soundOpen||settings||expanded||search||path.isNotEmpty()||album!=""||playlist!=""){back()}
        val labels=listOf(tr("Папки","Folders"),tr("Треки","Tracks"),tr("Плейлисты","Playlists"),tr("Альбомы","Albums"))
        fun select(i:Int){tab=i;path="";search=false;query="";album="";playlist=""}
        fun storeTabs(s:String){
            if(s.isEmpty())return
            order=s;prefs.edit().putString("tabs03",s).apply()
            if(tab.digitToChar() !in s)select(s.first().digitToInt())
        }
        val peaks=key(active?.let(::waveId),waveform){
            produceState<FloatArray?>(if(waveform&&active!=null)waves.get(waveId(active))?:FloatArray(72) else null){
                if(active!=null&&waveform){
                    value=try{loadPeaks(appContext,active){value=it}}
                        catch(e:CancellationException){throw e}
                        catch(_:Exception){floatArrayOf()}
                }
            }
        }
        PlayerTheme(mode,active){
        val fault by Failures.latest.collectAsState()
        val compatible by Failures.compatible.collectAsState()
        fault?.let{failure->
            val hint=when{
                failure.access->tr("Файл недоступен. Выбери папку с музыкой заново.","File unavailable. Select the music folder again.")
                failure.code in 4000..4999->tr("Ошибка декодирования звука.","Audio decoding failed.")
                failure.code in 5000..5999->tr("Ошибка вывода звука.","Audio output failed.")
                failure.code in 3000..3999->tr("Не удалось разобрать формат файла.","Cannot parse this file format.")
                failure.code in 2000..2999->tr("Не удалось прочитать файл.","Could not read this file.")
                else->tr("Плеер не смог запустить трек.","Playback failed.")
            }
            AlertDialog(onDismissRequest={Failures.latest.value=null},
                title={Text(tr("Ошибка воспроизведения","Playback error"))},
                text={Column{Text(hint);Text(failure.detail,Modifier.padding(top=10.dp),fontSize=12.sp,fontFamily=FontFamily.Monospace)}},
                confirmButton={TextButton({
                    Failures.latest.value=null
                    if(failure.access)pick.launch(null) else {p?.prepare();p?.play()}
                }){Text(if(failure.access)tr("Выбрать папку","Select folder") else tr("Повторить","Retry"))}},
                dismissButton={TextButton({Failures.latest.value=null}){Text(tr("Закрыть","Close"))}})
        }
        if(nameDialog!="")AlertDialog(onDismissRequest={nameDialog=""},
            title={Text(when(nameDialog){"new"->tr("Новая очередь","New queue");else->tr("Переименовать","Rename")})},
            text={OutlinedTextField(newName,{newName=it.take(64)},singleLine=true)},
            confirmButton={TextButton({
                val n=newName.trim()
                if(nameDialog=="list"){
                    val old=playlist.drop(1)
                    val ids=playlistKeys(old)
                    collections=collections-old
                    replaceList(n,ids)
                    playlist="+$n"
                }else{
                    queueNames=if(nameDialog=="new")queueNames+n else queueNames.mapIndexed{i,v->if(i==slot)n else v}
                    prefs.edit().putString("queueNames",org.json.JSONArray(queueNames).toString()).apply()
                    if(nameDialog=="new")loadSlot(queueNames.lastIndex)
                }
                nameDialog=""
            },enabled=newName.isNotBlank()&&newName.trim() !in (if(nameDialog=="list")collections.toList() else queueNames)){Text(tr("Сохранить","Save"))}})
        if(creating)AlertDialog(onDismissRequest={creating=false},title={Text(tr("Новый плейлист","New playlist"))},
            text={OutlinedTextField(draft,{draft=it},singleLine=true)},
            confirmButton={TextButton({
                val name=draft.trim()
                collections=collections+name
                prefs.edit().putStringSet("lists03",collections).apply()
                menu?.let{addTo(name,it)}
                draft="";creating=false
            },enabled=draft.isNotBlank()&&draft.trim() !in collections){Text(tr("Создать","Create"))}})
        editing?.let{s->TrackEditor(s,vm.ru,{editing=null},{editing=null;vm.refresh()})}
        menu?.let{s->
            if(!creating)ModalBottomSheet(onDismissRequest={menu=null}){
                Column(Modifier.padding(18.dp).verticalScroll(rememberScrollState())){
                    Row(verticalAlignment=Alignment.CenterVertically){Art(s,Modifier.size(48.dp));Metadata(s,Modifier.weight(1f),false);Heart(s)
                        if(s.key==active?.key&&p is MediaController)Tap(R.drawable.mc_close,tr("Остановить и убрать плеер","Stop and dismiss player")){
                            p.sendCustomCommand(closeCommand,Bundle.EMPTY);menu=null;expanded=false
                        }
                    }
                    TextButton({
                        if(p?.currentMediaItem?.mediaId==s.key)p.pause()
                        editing=s;menu=null
                    }){Text(tr("Редактировать теги","Edit tags"))}
                    TextButton({coverId=s.key;menu=null;imagePick.launch(arrayOf("image/*"))}){Text(tr("Выбрать обложку","Choose cover"))}
                    TextButton({p?.addMediaItem(s.item());menu=null},enabled=p!=null){Text(tr("В конец очереди","Add to queue"))}
                    TextButton({creating=true}){Text(tr("+ Новый плейлист","+ New playlist"))}
                    collections.sorted().forEach{n->TextButton({addTo(n,s)}){Text("+  $n")}}
                }
            }
        }
        if(timerDialog){
            var minutes by remember{mutableIntStateOf(30)}
            var remaining by remember{mutableLongStateOf(0)}
            LaunchedEffect(sleep){while(sleep>0){remaining=(sleep-android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0);delay(500)}}
            fun timer(value:Long){prefs.edit().putLong("sleep",value).apply();timerDialog=false}
            AlertDialog(onDismissRequest={timerDialog=false},title={Text(tr("Таймер сна","Sleep timer"))},
                text={Column{
                    Text(when{sleep<0->tr("До конца трека","Until track ends");sleep==0L->tr("Выключен","Off");else->stamp(remaining)},color=mint)
                    Text("$minutes "+tr("мин","min"),Modifier.padding(top=12.dp))
                    Slider(minutes.toFloat(),{minutes=it.roundToInt()},valueRange=1f..120f,steps=118)
                    Text(tr("Плавное затухание за 10 секунд","10-second fade out"),color=dims)
                    TextButton({timer(-1L)},enabled=active!=null){Text(tr("До конца трека","Until track ends"))}
                    if(sleep!=0L)TextButton({timer(0L)}){Text(tr("Отключить","Turn off"))}
                }},confirmButton={TextButton({timer(android.os.SystemClock.elapsedRealtime()+minutes*60000L)},enabled=p!=null){Text(tr("Запустить","Start"))}},
                dismissButton={TextButton({timerDialog=false}){Text(tr("Назад","Back"))}})
        }
        val queueSheet=rememberModalBottomSheetState(skipPartiallyExpanded=true)
        fun hideQueue(){scope.launch{queueSheet.hide();if(!queueSheet.isVisible)queue=false}}
        if(queue&&p!=null)ModalBottomSheet(onDismissRequest={queue=false},sheetState=queueSheet,dragHandle=null,containerColor=panel,contentColor=Color.White,shape=RoundedCornerShape(topStart=26.dp,topEnd=26.dp),scrimColor=Color.Black.copy(.6f)){
            Row(Modifier.padding(start=19.dp,end=19.dp,top=15.dp,bottom=8.dp).height(56.dp),verticalAlignment=Alignment.CenterVertically){
                Text(tr("Очереди","Queues"),Modifier.weight(1f),fontWeight=FontWeight.Bold,fontSize=23.sp,letterSpacing=(-.7).sp)
                Tap(R.drawable.mc_close,tr("Закрыть","Close")){hideQueue()}
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(start=19.dp,end=19.dp,top=0.dp,bottom=14.dp),horizontalArrangement=Arrangement.spacedBy(7.dp)){
                queueNames.forEachIndexed{i,name->Chip(name,slot==i,height=40){if(i!=slot)loadSlot(i) else{newName=queueNames[slot];nameDialog="edit"}}}
                if(queueNames.size<5)Tap(R.drawable.mc_add,tr("Новая очередь","New queue")){newName="";nameDialog="new"}
            }
            if(p.mediaItemCount==0)TextButton({queue=false;select(1)}){Text(tr("Выбрать треки","Choose tracks"))}
            val indexById=byId
            val q=remember(revision,p,indexById){List(p.mediaItemCount){indexById[p.getMediaItemAt(it).mediaId]}}
            var moving by remember(slot){mutableIntStateOf(-1)}
            var landing by remember(slot){mutableIntStateOf(-1)}
            LazyColumn(Modifier.fillMaxWidth().heightIn(max=(LocalConfiguration.current.screenHeightDp*.86f-138).dp).padding(horizontal=19.dp)){
                val occurrences=mutableMapOf<String,Int>()
                val keys=q.map{row->val id=row?.key.orEmpty();val n=occurrences.getOrDefault(id,0);occurrences[id]=n+1;"$id#$n"}
                itemsIndexed(q,key={index,_->keys[index]}){i,s->if(s!=null){
                    var x by remember(s.key,i){mutableFloatStateOf(0f)}
                    var y by remember(s.key,i){mutableFloatStateOf(0f)}
                    fun exclude(){
                        if(i !in 0 until p.mediaItemCount)return
                        p.removeMediaItem(i)
                        prefs.writeQueue(slot,p)
                        if(p.mediaItemCount==0){expanded=false;queue=false}
                    }
                    val shift by animateDpAsState(when{
                        moving<0||landing<0->0.dp
                        i>moving&&i<=landing->(-64).dp
                        i<moving&&i>=landing->64.dp
                        else->0.dp
                    },tween(135),label="make room")
                    val scale by animateFloatAsState(if(moving==i)1.025f else 1f,label="lift")
                    Row(Modifier.animateItem(placementSpec=null).fillMaxWidth().height(64.dp).zIndex(if(y!=0f)1f else 0f)
                        .graphicsLayer{translationX=x;translationY=y+shift.toPx();scaleX=scale;scaleY=scale;alpha=1f-.55f*(kotlin.math.abs(x)/size.width).coerceIn(0f,1f)}
                        .background(panel).pointerInput(slot,i,s.key){
                            detectHorizontalDragGestures(onDragEnd={
                                if(kotlin.math.abs(x)>size.width*.4f){swipe();exclude()}
                                x=0f
                            },onDragCancel={x=0f}){e,d->e.consume();x+=d}
                        }.clickable{p.seekToDefaultPosition(i);p.prepare();p.play();hideQueue()},verticalAlignment=Alignment.CenterVertically){
                    Box(Modifier.padding(end=10.dp).size(22.dp,48.dp).pointerInput(slot,i,s.key,q.size){
                        detectVerticalDragGestures(onDragStart={moving=i;landing=i;swipe()},onDragEnd={
                            moving=-1;landing=-1
                            val dest=(i+(y/64.dp.toPx()).roundToInt()).coerceIn(0,q.lastIndex)
                            if(i!=dest&&i<p.mediaItemCount&&dest<p.mediaItemCount){p.moveMediaItem(i,dest);swipe()}
                            y=0f
                        },onDragCancel={y=0f;moving=-1;landing=-1}){e,d->
                            e.consume();y+=d
                            val dest=(i+(y/64.dp.toPx()).roundToInt()).coerceIn(0,q.lastIndex)
                            if(landing!=dest){landing=dest;swipe()}
                        }
                    },contentAlignment=Alignment.Center){Glyph(R.drawable.mc_drag,tr("Переместить","Move"))}
                    Art(s,Modifier.size(48.dp))
                    AlbumRail(s,Modifier.weight(1f).padding(horizontal=10.dp),i==p.currentMediaItemIndex)
                    Text(stamp(s.duration),fontSize=13.sp,color=dims)
                    Spacer(Modifier.width(10.dp))
                    var options by remember{mutableStateOf(false)}
                    Box{
                        Tap(R.drawable.mc_more,tr("Меню","Menu"),width=25){options=true}
                        DropdownMenu(options,{options=false}){
                            if(i>0)DropdownMenuItem({Text(tr("Выше","Move up"))},{options=false;p.moveMediaItem(i,i-1)})
                            DropdownMenuItem({Text(tr("Убрать из очереди","Remove from queue"))},{options=false;exclude()})
                            DropdownMenuItem({Text(tr("Переименовать очередь","Rename queue"))},{options=false;newName=queueNames[slot];nameDialog="edit"})
                        }
                    }
                }}}
            }
        }
        val page=when{
            widgetsPage->"widgets"
            soundOpen->"sound"
            rootsPage||vm.roots.isEmpty()->"roots"
            settings->"settings"
            expanded&&active!=null&&p!=null->"player"
            else->"library"
        }
        val playerScroll=rememberScrollState()
        val savedPages=androidx.compose.runtime.saveable.rememberSaveableStateHolder()
        val fog by animateDpAsState(if(queue||menu!=null||timerDialog||creating)10.dp else 0.dp,tween(215),label="backdrop")
        SharedTransitionLayout(Modifier.fillMaxSize().blur(fog)){
        AnimatedContent(page,modifier=Modifier.fillMaxSize(),transitionSpec={
            when{
                targetState=="player"&&initialState=="library"->(slideInVertically(tween(330)){it/2}+fadeIn(tween(250))) togetherWith fadeOut(tween(260))
                initialState=="player"&&targetState=="library"->fadeIn(tween(270)) togetherWith (slideOutVertically(tween(310)){it}+fadeOut(tween(250)))
                else->{
                    val direction=if(targetState=="library"||targetState=="player"||initialState=="sound"||initialState=="widgets")-1 else 1
                    (slideInHorizontally(tween(265)){direction*it/4}+fadeIn(tween(210))) togetherWith (slideOutHorizontally(tween(230)){-direction*it/5}+fadeOut(tween(180)))
                }
            }
        },label="page"){screen->
        val visibility=this
        val artTransition=if(!sharedArt)Modifier else Modifier.sharedElement(rememberSharedContentState("cover"),animatedVisibilityScope=visibility,boundsTransform={_,_->tween(320)})
        savedPages.SaveableStateProvider(screen){
        val playbackRevision=revision
        val panelMotion=if(screen=="player")Modifier.followDrag(false,allow={playerScroll.value==0}){expanded=false;swipe();true} else Modifier
        Column(panelMotion.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal=17.dp)){
            if(compatible&&(settings||soundOpen))Text(tr("Режим совместимости · без DSP и Crossfade","Compatibility mode · DSP and crossfade off"),fontSize=12.sp,color=mint)
            if(screen=="widgets"){
                WidgetPreview(active,vm.ru,opacity,{opacity=it},{
                    prefs.edit().putInt("widgetOpacity",opacity.roundToInt()).apply()
                    Widgets.render(applicationContext)
                },{widgetsPage=false},p,p?.isPlaying==true,{if(p?.hasPreviousMediaItem()==true)p.seekToPreviousMediaItem() else p?.seekTo(0)},{if(p?.isPlaying==true)p.pause()else p?.play()},{p?.seekToNextMediaItem()})
                return@Column
            }
            if(screen=="sound"){SoundScreen(prefs,vm.ru){soundOpen=false};return@Column}
            if(screen=="roots"){
                val grants=contentResolver.persistedUriPermissions.filter{it.isReadPermission&&it.uri.pathSegments.firstOrNull()=="tree"}.map{it.uri.toString()}
                if(vm.error||vm.unavailable.isNotEmpty())Text(tr("Проверь доступ к папкам","Check folder permissions"),color=mint)
                LaunchPad(vm.ru,(vm.roots+grants).distinct(),vm.roots,{tree->
                    val on=tree !in vm.roots
                                if(!on){pending?.cancel();p?.stop();p?.clearMediaItems();expanded=false;path=""}
                                vm.update(if(on)vm.roots+tree else vm.roots-tree)
                },{pick.launch(null);rootsPage=false;settings=false},{rootsPage=false;settings=false;expanded=false})
                return@Column
            }
            if(screen=="settings"){
                Header(tr("Настройки","Settings")){settings=false}
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())){
                    Subhead(tr("Оформление","Appearance"))
                    listOf("AMOLED Black","Adaptive Album Tint","Material You").forEachIndexed{i,name->
                        MenuLine(name,icon=if(mode==i)R.drawable.mc_check else null,active=mode==i){
                            mode=i;prefs.edit().putInt("theme03",i).apply()
                        }
                    }
                    MenuLine(tr("Перемотка","Seek bar"),if(waveform)tr("Форма волны","Waveform") else tr("Слайдер","Slider")){
                        waveform=!waveform;prefs.edit().putBoolean("waveform",waveform).apply()
                    }
                    MenuLine(tr("Папки с музыкой","Music folders"),icon=R.drawable.mc_folder){rootsPage=true}
                    MenuLine(tr("Эквалайзер","Equalizer"),icon=R.drawable.mc_eq){soundOpen=true}
                    Subhead(tr("Порядок вкладок","Tab order"))
                    (order+"0132".filter{it !in order}).forEach{c->
                        val n=order.indexOf(c)
                        Row(Modifier.height(40.dp),verticalAlignment=Alignment.CenterVertically){
                            Text(labels[c.digitToInt()],Modifier.weight(1f))
                            if(n<0||order.length>1)Text(if(n<0)tr("Показать","Show")else tr("Скрыть","Hide"),
                                Modifier.clickable{storeTabs(if(n<0)order+c else order.replace(c.toString(),""))}.padding(8.dp),fontSize=13.sp,color=dims)
                            Box(Modifier.size(34.dp,40.dp).clickable(enabled=n>0){storeTabs(app.musicode.core.moveTabLeft(order,c))},contentAlignment=Alignment.Center){
                                if(n>=0)Text("↑",color=if(n>0)Color.White else dims)
                            }
                        }
                    }
                    Subhead(tr("О приложении","About"))
                    Text("musicode · 0.9.1")
                    TextButton({runCatching{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://t.me/musicodeplayer")))}.onFailure{message("https://t.me/musicodeplayer")}}){Text("Telegram  ·  @musicodeplayer")}
                    MenuLine(tr("Язык","Language"),if(vm.ru)"Русский" else "English"){vm.toggleLanguage()}
                    MenuLine(tr("Виджеты","Widgets"),icon=R.drawable.mc_album){widgetsPage=true}
                    MenuLine(tr("Обновить библиотеку","Refresh library"),icon=R.drawable.mc_repeat){vm.refresh();settings=false}
                    MenuLine(tr("Очереди","Queues"),icon=R.drawable.mc_list){queue=true}
                    var seconds by remember{mutableIntStateOf(prefs.getInt("fadeSeconds",0))}
                    var gain by remember{mutableIntStateOf(prefs.getInt("gainMode",0))}
                    Subhead(tr("Воспроизведение","Playback"))
                    Text(if(seconds==0)tr("Без наложения · Gapless","Gapless") else "Crossfade · $seconds "+tr("с","s"),Modifier.padding(top=12.dp),color=mint)
                    Slider(seconds.toFloat(),{seconds=kotlin.math.round(it).toInt()},valueRange=0f..12f,steps=11,
                        onValueChangeFinished={prefs.edit().putInt("fadeSeconds",seconds).apply()})
                    Text("ReplayGain",fontSize=18.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState())){
                        listOf(tr("Выкл.","Off"),tr("Трек","Track"),tr("Альбом","Album")).forEachIndexed{i,label->
                            FilterChip(gain==i,{gain=i;prefs.edit().putInt("gainMode",i).apply()},{Text(label)},Modifier.padding(end=8.dp))
                        }
                    }
                    Text(tr("Позиция записей длиннее 15 минут сохраняется автоматически.","Playback position is saved for tracks longer than 15 minutes."),color=dims,fontSize=13.sp)
                    TextButton({timerDialog=true}){Text(tr("Таймер сна","Sleep timer"))}
                    BackupPanel(vm.ru,{
                        pending?.cancel()
                        p?.pause();p?.clearMediaItems()
                        prefs.edit().putLong("sleep",0).apply()
                    },{
                        vm.likes=prefs.getStringSet("likes02",emptySet()).orEmpty()
                        vm.ru=prefs.getBoolean("ru",vm.ru)
                        settings=false;expanded=false;queue=false;select(1)
                        recreate()
                    })
                }
                Primary(if(active!=null)tr("К плееру","To player") else tr("В библиотеку","Library")){settings=false;expanded=active!=null}
                return@Column
            }
            if(screen=="player"&&active!=null&&p!=null){
                val s=active
                val neighbours=remember(playbackRevision,p,byId){
                    fun neighbour(i:Int)=if(i in 0 until p.mediaItemCount)byId[p.getMediaItemAt(i).mediaId] else null
                    neighbour(p.previousMediaItemIndex) to neighbour(p.nextMediaItemIndex)
                }
                val info by produceState("",s.uri){value=withContext(Dispatchers.IO){readDetails(applicationContext,s)}}
                val height=LocalConfiguration.current.screenHeightDp
                val compact=height<=730
                val maxArt=(height*(if(compact).39f else .46f)).dp
                Row(Modifier.fillMaxWidth().padding(bottom=8.dp).height(if(compact)46.dp else 56.dp),verticalAlignment=Alignment.CenterVertically){
                    Tap(R.drawable.mc_down,tr("Свернуть","Collapse")){expanded=false}
                    Column(Modifier.weight(1f).clickable{queue=true},horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)){
                        Text(s.album,maxLines=1,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.SemiBold)
                        Text(tr("Очередь ${slot+1} из ${queueNames.size}","Queue ${slot+1} of ${queueNames.size}")+" · "+queueNames[slot],color=dims,fontSize=13.sp,lineHeight=16.sp,maxLines=1)
                    }
                    Tap(R.drawable.mc_settings,tr("Настройки","Settings")){settings=true}
                }
                Column(Modifier.weight(1f).verticalScroll(playerScroll),verticalArrangement=Arrangement.SpaceEvenly){
                    var words by remember(s.key){mutableStateOf(false)}
                    val travel=remember{Travel()}
                    Box(Modifier.align(Alignment.CenterHorizontally).widthIn(max=maxArt).fillMaxWidth().aspectRatio(1f)
                        .clipToBounds().followDrag(true,!words,deck=travel,action=::turn).clickable{words=!words}){
                        neighbours.first?.let{Art(it,Modifier.fillMaxSize().then(travel.pan(-1)),896)}
                        neighbours.second?.let{Art(it,Modifier.fillMaxSize().then(travel.pan(1)),896)}
                        Art(s,Modifier.fillMaxSize().then(travel.pan()).then(artTransition),896)
                        androidx.compose.animation.AnimatedVisibility(words,enter=fadeIn(),exit=fadeOut()){Words(s,p,vm.ru){words=false}}
                    }
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Column(Modifier.weight(1f)){
                            Crossfade(s.title,animationSpec=tween(220),label="track name"){title->
                                Text(title,Modifier.basicMarquee(),style=titleFont,fontSize=if(compact)23.sp else 28.sp,maxLines=1)
                            }
                            Text(s.artist.ifBlank{s.album},Modifier.basicMarquee().clickable{select(1);query=s.artist.ifBlank{s.album};search=true;expanded=false}.heightIn(min=40.dp).padding(top=9.dp),fontSize=13.sp,color=dims,maxLines=1)
                        }
                        Heart(s)
                    }
                    Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally){
                        Box(Modifier.heightIn(min=26.dp),contentAlignment=Alignment.Center){if(info.isNotEmpty())Text(info,Modifier.clip(RoundedCornerShape(7.dp)).background(mint.copy(.09f)).padding(horizontal=9.dp,vertical=6.dp),fontSize=12.sp,lineHeight=14.sp,color=mint,fontFamily=FontFamily.Monospace)}
                        Seek(p,s,true,peaks.value)
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal=4.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                        Tap(R.drawable.mc_shuffle,tr("Вразброс","Shuffle"),26,if(p.shuffleModeEnabled)mint else Color.White){p.shuffleModeEnabled=!p.shuffleModeEnabled}
                        SkipButton(p,false,tr("Назад","Previous"))
                        Toggle(p,p.isPlaying,true)
                        SkipButton(p,true,tr("Дальше","Next"))
                        Box(contentAlignment=Alignment.Center){
                            Tap(R.drawable.mc_repeat,tr("Повтор","Repeat"),26,if(p.repeatMode==0)Color.White else mint){p.repeatMode=(p.repeatMode+1)%3}
                            if(p.repeatMode==1)Text("1",color=mint,fontSize=10.sp)
                        }
                    }
                }
                HorizontalDivider(color=edge)
                Row(Modifier.fillMaxWidth().padding(horizontal=7.dp,vertical=if(compact)4.dp else 9.dp),horizontalArrangement=Arrangement.SpaceBetween){
                    Tool(R.drawable.mc_eq,tr("Звук","Sound")){soundOpen=true}
                    Tool(R.drawable.mc_timer,tr("Таймер","Timer"),sleep!=0L){timerDialog=true}
                    Tool(R.drawable.mc_list,tr("Очередь","Queue")){queue=true}
                    Tool(R.drawable.mc_more,tr("Трек","Track")){menu=s}
                }
                return@Column
            }
            if(screen!="library")return@Column
            val libraryMotion=remember{Animatable(1f)}
            var previousTab by remember{mutableIntStateOf(tab)}
            var direction by remember{mutableIntStateOf(1)}
            var entered by remember{mutableStateOf(false)}
            LaunchedEffect(tab,path,album,playlist,search,flat,cols){
                if(!entered){entered=true;return@LaunchedEffect}
                direction=if(tab<previousTab)-1 else 1;previousTab=tab
                libraryMotion.snapTo(.45f);libraryMotion.animateTo(1f,tween(265,easing=LinearOutSlowInEasing))
            }
            Column(Modifier.weight(1f).graphicsLayer{alpha=libraryMotion.value;translationX=direction*size.width*.09f*(1-libraryMotion.value)}){
            Row(Modifier.fillMaxWidth().padding(bottom=8.dp).height(56.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
                if(path.isNotEmpty()||album!=""||playlist!="")Tap(R.drawable.mc_back,"Back"){back()}
                Text(when{album!=""->album.substringBefore('\u0000');playlist!=""->if(playlist=="*")tr("Избранное","Favorites") else smart[playlist]?:playlist.drop(1);path!=""->path.substringAfterLast('/');else->labels[tab]},Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis,style=titleFont)
                Tap(R.drawable.mc_search,tr("Поиск","Search")){val on=!search;select(1);search=on}
                Tap(R.drawable.mc_settings,tr("Настройки","Settings")){settings=true}
            }
            if(vm.busy){
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(tr("Сканирование","Scanning")+" · "+vm.count,color=dims)
            }
            if(vm.error||vm.unavailable.isNotEmpty())TextButton({settings=true}){Text(tr("Проверь доступ к папкам","Check folder access"))}
            if(search)OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),singleLine=true,placeholder={Text(tr("Трек, артист или альбом","Track, artist or album"))},trailingIcon={IconButton({back()}){Icon(Icons.Default.Close,"Close")}})
            if(tab==0&&path.isEmpty())Row(horizontalArrangement=Arrangement.spacedBy(7.dp)){
                Chip(if(flat)tr("Плоский список ▾","Flat list ▾") else tr("Дерево папок ▾","Folder tree ▾")){flat=!flat}
                Chip(tr("Выбрать папки","Choose folders")){rootsPage=true}
            }
            fun playlistRows(id:String):List<RowData>{
                fun count(s:RowData)=prefs.getInt("plays:"+s.key,0)
                return when(id){
                    ""->emptyList()
                    "*"->vm.rows.filter{it.key in vm.likes}
                    "~new"->vm.rows.sortedWith(compareByDescending<RowData>{stats.getLong(it.key,0)}.thenByDescending{it.modified}).take(100)
                    "~top"->vm.rows.filter{count(it)>0}.sortedByDescending{count(it)}.take(100)
                    "~zero"->vm.rows.filter{count(it)==0}
                    else->app.musicode.core.inPlaylistOrder(vm.rows,playlistKeys(id.drop(1))){it.key}
                }
            }
            val list=remember(vm.rows,tab,path,query,vm.likes,album,playlist,change,statsChange){
                if(tab==2)playlistRows(playlist)
                else vm.rows.filter{row->when(tab){
                    0->row.path==path

                    3->row.group==album
                    else->query.isBlank()||row.title.contains(query,true)||row.artist.contains(query,true)||row.album.contains(query,true)
                }}.let{if(tab==0||tab==3)it.cueOrder() else it}
            }
            val folders=remember(vm.rows,path,flat,tab){
                if(tab!=0||flat&&path.isNotEmpty())emptyMap()
                else vm.rows.groupBy{if(flat)it.path else childOf(it.path,path)?:""}.filterKeys{it.isNotEmpty()}.toSortedMap()
            }
            if(tab==3&&album==""){
                val albums=remember(vm.rows){vm.rows.groupBy{it.group}.toSortedMap().values.toList()}
                Chip("$cols "+tr("в ряд","columns")){cols=5-cols;prefs.edit().putInt("cols",cols).apply()};Spacer(Modifier.height(12.dp))
                LazyVerticalGrid(GridCells.Fixed(cols),Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
                    items(albums.size){i->val tracks=albums[i];val s=tracks.first()
                        Column(Modifier.clickable{album=s.group}){
                            Art(s,Modifier.fillMaxWidth().aspectRatio(1f),384)
                            Text(s.album,Modifier.padding(top=6.dp),maxLines=1,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.SemiBold)
                            Text(tr("Треков","Tracks")+" · "+tracks.size,color=dims,fontSize=13.sp)
                        }
                    }
                }
            }else if(tab==2&&playlist==""){
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())){
                    val entries=listOf("*" to tr("Избранное","Favorites"))+smart.toList()+collections.sorted().map{"+$it" to it}
                    entries.forEach{(id,name)->
                        val count=remember(id,vm.rows,statsChange,vm.likes,change){
                            if(id.startsWith("+"))playlistKeys(name).size else playlistRows(id).size
                        }
                        Row(Modifier.fillMaxWidth().height(64.dp).clickable{playlist=id},verticalAlignment=Alignment.CenterVertically){
                            Box(Modifier.padding(end=10.dp).size(44.dp).background(Color(0x22888888),RoundedCornerShape(13.dp)),contentAlignment=Alignment.Center){Glyph(R.drawable.mc_list,null,tint=mint)}
                            Column(Modifier.weight(1f)){
                                Text(name,maxLines=1,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.SemiBold)
                                Text(tr("Треков","Tracks")+" · "+count,color=dims,fontSize=13.sp)
                            }
                            if(count>0)Tap(R.drawable.mc_play,tr("Играть плейлист","Play playlist")){playlistRows(id).takeIf{it.isNotEmpty()}?.let{play(it)}}
                        }
                    }
                    MenuLine(tr("Создать плейлист","New playlist"),icon=R.drawable.mc_add){creating=true}
                    if(!vm.busy)MenuLine(tr("Импорт M3U / M3U8","Import M3U / M3U8")){importer.launch(arrayOf("*/*"))}
                    val plays=remember(vm.rows,statsChange){vm.rows.sumOf{prefs.getInt("plays:"+it.key,0)}}
                    Text(tr("Прослушиваний","Plays")+" · "+plays,Modifier.padding(12.dp),color=dims)
                }
            }else key(tab,path,flat,query,album,playlist){
                val editable=tab==2&&playlist.startsWith("+")
                if(editable){
                    val n=playlist.drop(1)
                    Row(Modifier.horizontalScroll(rememberScrollState())){
                        TextButton({newName=n;nameDialog="list"}){Text(tr("Имя","Rename"))}
                        listOf("m3u","m3u8").forEach{ext->TextButton({exportName=n;exporter.launch(n.replace('/','_')+"."+ext)},enabled=list.isNotEmpty()){Text(tr("Экспорт ","Export ")+ext.uppercase())}}
                    }
                }
                if(tab==1)Row(Modifier.fillMaxWidth().padding(top=8.dp,bottom=10.dp,end=15.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                    Chip(tr("Вразброс","Shuffle"),icon=R.drawable.mc_shuffle){
                        if(list.isNotEmpty()){p?.shuffleModeEnabled=true;play(list,list.indices.random())}
                    }
                    val n=list.size
                    val suffix=if(!vm.ru)"tracks" else when{n%100 in 11..14->"треков";n%10==1->"трек";n%10 in 2..4->"трека";else->"треков"}
                    Text("$n $suffix",color=dims,fontSize=13.sp)
                }
                val scroll=rememberLazyListState()
                val letters=remember(list,tab){if(tab==1&&list.size>10)list.indices.distinctBy{list[it].title.take(1).uppercase()} else emptyList()}
                Row(Modifier.weight(1f)){
                LazyColumn(Modifier.weight(1f),state=scroll){
                    if(list.isEmpty()&&folders.isEmpty()&&!vm.busy)item{Text(tr("Нет треков","No tracks"),Modifier.padding(14.dp),color=dims)}
                    folders.forEach{(name,tracks)->item{
                        Row(Modifier.fillMaxWidth().height(64.dp).clickable{path=if(path.isEmpty())name else "$path/$name"},verticalAlignment=Alignment.CenterVertically){
                            Box(Modifier.padding(end=10.dp).size(44.dp).background(Color(0x22888888),RoundedCornerShape(13.dp)),contentAlignment=Alignment.Center){Glyph(R.drawable.mc_folder,null,tint=mint)}
                            Column(Modifier.weight(1f).padding(horizontal=12.dp)){Text(name,maxLines=1,overflow=TextOverflow.Ellipsis);Text(tr("Треков","Tracks")+" · "+tracks.size,color=dims,fontSize=13.sp)}
                            Tap(R.drawable.mc_play,tr("Играть папку","Play folder")){play(tracks.cueOrder())}
                        }
                    }}
                    itemsIndexed(list,key={i,s->"$i:${s.key}"}){i,s->
                        Row(Modifier.fillMaxWidth().height(64.dp).clickable{play(list,i)},verticalAlignment=Alignment.CenterVertically){
                            Art(s,Modifier.size(48.dp))
                            AlbumRail(s,Modifier.weight(1f).padding(horizontal=10.dp),active?.key==s.key)
                            if(editable){
                                val n=playlist.drop(1)
                                fun editTrack(up:Boolean){
                                    val keys=playlistKeys(n).toMutableList()
                                    val known=vm.rows.map{r->r.key}.toSet()
                                    val indices=keys.indices.filter{keys[it] in known}
                                    if(i !in indices.indices)return
                                    if(up&&i>0)java.util.Collections.swap(keys,indices[i],indices[i-1])
                                    else if(!up)keys.removeAt(indices[i])
                                    replaceList(n,keys)
                                }
                                if(i>0)IconButton({editTrack(true);swipe()},Modifier.width(32.dp)){Text("↑")}
                                IconButton({editTrack(false)},Modifier.width(32.dp)){Icon(Icons.Default.Close,tr("Убрать из плейлиста","Remove from playlist"))}
                            }else if(tab==2&&playlist=="~top")Text("×"+prefs.getInt("plays:"+s.key,0),color=mint)
                            else Text(stamp(if(s.duration==0L)-1 else s.duration),fontSize=13.sp,color=dims)
                            Spacer(Modifier.width(10.dp))
                            Tap(R.drawable.mc_more,tr("Меню","Menu"),width=25){menu=s}
                        }
                    }
                }
                if(letters.isNotEmpty())Column(Modifier.width(10.dp).align(Alignment.CenterVertically).offset(x=10.dp,y=(-20).dp).verticalScroll(rememberScrollState())){
                    letters.forEach{i->Text(list[i].title.take(1).uppercase(),Modifier.fillMaxWidth().clickable{scope.launch{scroll.scrollToItem(i)}},fontSize=10.sp,lineHeight=17.sp,color=mint,textAlign=TextAlign.Center)}
                }
                }
            }
            }
            if(active!=null&&p!=null){
                Column(Modifier.padding(vertical=10.dp).fillMaxWidth().clip(card).background(panel).border(1.dp,edge,card)
                    .followDrag(true,action=::turn).followDrag(false,up=true){swipe();expanded=true;true}.clickable{expanded=true}){
                    Seek(p,active,false)
                    Row(Modifier.padding(horizontal=11.dp).height(64.dp),verticalAlignment=Alignment.CenterVertically){
                        Art(active,Modifier.size(44.dp).then(artTransition))
                        AlbumRail(active,Modifier.weight(1f).padding(horizontal=9.dp))
                        Toggle(p,p.isPlaying,false)
                        Tap(R.drawable.mc_next,tr("Дальше","Next"),26){p.seekToNextMediaItem()}
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top=4.dp,bottom=10.dp),horizontalArrangement=Arrangement.spacedBy(5.dp),verticalAlignment=Alignment.CenterVertically){
                order.forEach{c->
                    val i=c.digitToInt()
                    Column(Modifier.weight(1f).pressMotion{select(i)},horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)){
                        val tint by animateColorAsState(if(i==tab)mint else dims,label="tab")
                        Glyph(listOf(R.drawable.mc_folder,R.drawable.mc_tracks,R.drawable.mc_list,R.drawable.mc_album)[i],null,tint=tint)
                        Text(labels[i],color=tint,maxLines=1,fontSize=12.sp,lineHeight=15.sp)
                    }
                }
                Box(Modifier.weight(1f),contentAlignment=Alignment.Center){
                    Tap(R.drawable.mc_search,tr("Поиск","Search"),tint=dims){val on=!search;select(1);search=on}
                }
            }
        }
    }
    }
    }
    }
    }
    @Composable fun Toggle(p:Player,playing:Boolean,large:Boolean){
        val shape=androidx.compose.foundation.shape.CircleShape
        val mod=if(large)Modifier.size(if(LocalConfiguration.current.screenHeightDp<=730)58.dp else 68.dp).clip(shape).background(mint) else Modifier.size(34.dp,40.dp)
        Box(mod.pressMotion{if(p.isPlaying)p.pause() else {if(p.playbackState==Player.STATE_ENDED)p.seekTo(0);if(p.playbackState==Player.STATE_IDLE)p.prepare();p.play()}},contentAlignment=Alignment.Center){
            Glyph(if(playing)R.drawable.mc_pause else R.drawable.mc_play,if(playing)tr("Пауза","Pause") else tr("Играть","Play"),if(large)33 else 26,if(large)ink else Color.White)
        }
    }
    @Composable fun Heart(s:RowData){
        val liked=s.key in vm.likes
        Tap(if(liked)R.drawable.mc_liked else R.drawable.mc_heart,tr("Избранное","Favorites"),tint=if(liked)mint else Color.White){vm.toggleLike(s.key)}
    }
}
@Composable fun Metadata(s:RowData,m:Modifier,highlight:Boolean){
    Column(m.padding(horizontal=10.dp)){
        Text(s.title,if(highlight)Modifier.basicMarquee() else Modifier,maxLines=1,overflow=TextOverflow.Ellipsis,color=if(highlight)mint else Color.White,fontWeight=FontWeight.SemiBold)
        Text(s.artist.ifBlank{s.album},maxLines=1,overflow=TextOverflow.Ellipsis,color=dims,fontSize=13.sp)
    }
}
@Composable fun Seek(p:Player,s:RowData,full:Boolean,peaks:FloatArray?=null){
    var pos by remember(p,s.key){mutableLongStateOf(p.currentPosition.coerceAtLeast(0))}
    var drag by remember(s.key){mutableStateOf<Float?>(null)}
    val pending=remember(p,s.key){SeekGuard()}
    LaunchedEffect(s.key,p){
        while(true){
            pos=pending.resolve(p.currentPosition.coerceAtLeast(0),android.os.SystemClock.elapsedRealtime())
            delay(if(p.isPlaying||pending.waiting)50L else 200L)
        }
    }
    val len=p.duration.takeIf{it>0}?:s.duration.coerceAtLeast(1)
    val fraction=drag?:(pos.toFloat()/len).coerceIn(0f,1f)
    fun commit(value:Float){
        val next=(value.toDouble()*len).toLong().coerceIn(0L,len)
        pending.request(next,android.os.SystemClock.elapsedRealtime())
        pos=next
        drag=null
        p.seekTo(next)
    }
    if(full){
        if(peaks!=null&&peaks.isNotEmpty())key(s.key){Wave(peaks,fraction,{drag=it},::commit)}
        else Slider(fraction,{drag=it},onValueChangeFinished={drag?.let(::commit)})
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            Text(stamp((fraction*len).toLong()),color=dims,fontSize=13.sp,lineHeight=16.sp)
            Text(stamp(len),color=dims,fontSize=13.sp,lineHeight=16.sp)
        }
    }else Box(Modifier.fillMaxWidth().height(2.dp).background(Color(0x55888888))){Box(Modifier.fillMaxWidth(fraction).height(2.dp).background(mint))}
}

internal class SeekGuard{
    private var target=0L
    private var until=0L
    val waiting get()=until!=0L
    fun request(value:Long,now:Long){target=value;until=now+1500}
    fun resolve(actual:Long,now:Long):Long{
        if(now<until&&kotlin.math.abs(actual-target)>250)return target
        until=0
        return actual
    }
}



