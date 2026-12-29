package app.musicode.player

import android.content.*
import android.os.*
import android.net.Uri
import android.widget.Toast
import androidx.activity.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.media3.common.*
import androidx.media3.session.*
import coil.compose.AsyncImage
import kotlinx.coroutines.*
import java.util.Locale

class Main: ComponentActivity() {
    private var controller by mutableStateOf<MediaController?>(null)
    private var refresh by mutableIntStateOf(0)
    private val permission = if(Build.VERSION.SDK_INT>=33) "android.permission.READ_MEDIA_AUDIO" else "android.permission.READ_EXTERNAL_STORAGE"
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        setContent { App() }
    }
    private var disconnect: (() -> Unit)? = null
    override fun onStart() {
        super.onStart()
        refresh++
        val future = MediaController.Builder(this,SessionToken(this,ComponentName(this,Playback::class.java))).buildAsync()
        var active = true
        future.addListener({
            if(active) controller = runCatching { future.get() }.getOrNull()
        },ContextCompat.getMainExecutor(this))
        disconnect = { active=false; controller=null; MediaController.releaseFuture(future) }
    }
    override fun onStop() {
        disconnect?.invoke()
        disconnect=null
        super.onStop()
    }

    @Composable fun App() {
        val prefs=remember { getSharedPreferences("musicode",0) }
        var theme by remember { mutableIntStateOf(prefs.getInt("theme",0)) }
        var ru by remember { mutableStateOf(prefs.getBoolean("ru",Locale.getDefault().language=="ru")) }
        fun tr(a:String,b:String)=if(ru)a else b
        var likes by remember { mutableStateOf(prefs.getStringSet("likes",emptySet()).orEmpty()) }
        var page by rememberSaveable { mutableStateOf("home") }
        var origin by rememberSaveable { mutableStateOf("home") }
        var search by rememberSaveable { mutableStateOf("") }
        var sort by rememberSaveable { mutableIntStateOf(0) }
        var onlyLiked by rememberSaveable { mutableStateOf(false) }
        var songs by remember { mutableStateOf(listOf<Song>()) }
        var allowed by remember { mutableStateOf(false) }
        var loading by remember { mutableStateOf(true) }
        var failed by remember { mutableStateOf(false) }
        val ask=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){refresh++}
        LaunchedEffect(refresh) {
            allowed=checkSelfPermission(permission)==0
            loading=allowed
            if(allowed) {
                failed=false
                songs=withContext(Dispatchers.IO) {
                    try { library() } catch(e:Exception){failed=true;emptyList()}
                }
            } else songs=emptyList()
            loading=false
        }
        val sorted=remember(songs,sort,onlyLiked,likes,search) {
            songs.filter { (!onlyLiked||it.id in likes) &&
                listOf(it.title,it.album,it.artist).any { s->s.contains(search.trim(),true) } }
                .sortedBy { when(sort){1->it.artist;2->it.album;else->it.title}.lowercase() }
        }
        val p=controller
        var revision by remember { mutableIntStateOf(0) }
        DisposableEffect(p,ru) {
            val listener=object:Player.Listener {
                override fun onEvents(player:Player,events:Player.Events){ revision++ }
                override fun onPlayerError(error:PlaybackException) {
                    Toast.makeText(this@Main,tr("Не удалось открыть трек","Cannot play this track"),Toast.LENGTH_SHORT).show()
                }
            }
            p?.addListener(listener)
            onDispose {p?.removeListener(listener)}
        }
        val queue=remember(p,revision,songs) {
            val map=songs.associateBy { it.id }
            List(p?.mediaItemCount?:0){i->map[p!!.getMediaItemAt(i).mediaId]}
        }
        val current=queue.getOrNull(p?.currentMediaItemIndex?:-1)
        val playing=p?.isPlaying==true
        fun toggle() {
            p?:return
            if(p.isPlaying)p.pause() else {
                if(p.playbackState==Player.STATE_ENDED)p.seekTo(0)
                if(p.playbackState==Player.STATE_IDLE)p.prepare()
                p.play()
            }
        }
        fun back(){page=if(page=="settings"||page=="queue")origin else "home"}
        BackHandler(page!="home"){back()}
        val accent=when(theme){0->Color(0xffae381b);1->Color(0xffffbc97);else->Color(0xffcefa82)}
        val colors=if(theme==0)lightColorScheme(primary=accent,background=Color(0xfffaf9f6),surface=Color(0xfffaf9f6))
            else darkColorScheme(primary=accent,background=if(theme==1)Color(0xff121221) else Color(0xff171917))
        MaterialTheme(colorScheme=colors) {
            SideEffect {
                androidx.core.view.WindowCompat.getInsetsController(window,window.decorView).apply {
                    isAppearanceLightStatusBars=theme==0
                    isAppearanceLightNavigationBars=theme==0
                }
            }
            Surface(Modifier.fillMaxSize(),color=colors.background) {
                if(page=="player" && theme==1) Sunset(current)
                Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal=16.dp)) {
                    Row(Modifier.fillMaxWidth().height(60.dp),verticalAlignment=Alignment.CenterVertically) {
                        if(page!="home") Key(Icons.Default.KeyboardArrowDown,tr("Назад","Back")){back()}
                        else Icon(painterResource(R.drawable.logo),null,Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)),tint=Color.Unspecified)
                        Text(when(page){"settings"->tr("Настройки","Settings");"queue"->tr("Очередь","Queue");else->"musicode"},
                            Modifier.weight(1f).padding(start=10.dp),fontWeight=FontWeight.Bold,fontSize=23.sp)
                        if(page=="home") Key(Icons.Default.Refresh,tr("Обновить","Refresh")){refresh++}
                        if(page!="settings"&&page!="queue")Key(Icons.Default.Settings,tr("Настройки","Settings")){origin=page;page="settings"}
                    }
                    AnimatedContent(page,modifier=Modifier.weight(1f),label="screen"){screen->
                        when(screen) {
                            "settings"->Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                                Heading(tr("Тема","Theme"))
                                listOf(tr("Свет","Light"),tr("Закат","Sunset"),tr("Винил","Vinyl")).forEachIndexed {i,name->
                                    Row(Modifier.fillMaxWidth().clickable { theme=i;prefs.edit().putInt("theme",i).apply() }.padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically){
                                        Box(Modifier.size(58.dp).clip(RoundedCornerShape(14.dp)).background(listOf(Color.White,Color(0xffaa4c49),Color.Black)[i]),contentAlignment=Alignment.Center){
                                            Cover(current,Modifier.size(if(i==1)58.dp else 42.dp).clip(if(i==2)CircleShape else RoundedCornerShape(8.dp)))
                                        }
                                        Text(name,Modifier.weight(1f).padding(start=16.dp))
                                        RadioButton(theme==i,null)
                                    }
                                }
                                Heading(tr("Язык","Language"))
                                Row { listOf("Русский","English").forEachIndexed {i,s->
                                    FilterChip(ru==(i==0),{ru=i==0;prefs.edit().putBoolean("ru",ru).apply()},{Text(s)},Modifier.padding(end=10.dp))
                                }}
                                Heading(tr("О приложении","About"))
                                Row(verticalAlignment=Alignment.CenterVertically){
                                    Cover(null,Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)))
                                    Text("musicode   v0.1",Modifier.padding(12.dp))
                                }
                                TextButton(onClick={
                                    try { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://t.me/musicodeplayer"))) }
                                    catch(e:ActivityNotFoundException){Toast.makeText(this@Main,"https://t.me/musicodeplayer",Toast.LENGTH_LONG).show()}
                                }){
                                    Icon(painterResource(R.drawable.telegram),null,tint=Color.Unspecified)
                                    Text(tr("Канал разработчика","Developer channel")+"\n@musicodeplayer",Modifier.padding(start=10.dp))
                                }
                            }
                            "player"->if(current!=null && p!=null) Now(current,p,theme,ru,playing,revision,current.id in likes,{
                                likes=if(current.id in likes) likes-current.id else likes+current.id
                                prefs.edit().putStringSet("likes",likes).apply()
                            },{toggle()},{origin="player";page="queue"})
                            else ->Column(Modifier.fillMaxSize()) {
                                val home=screen=="home"
                                if(home && allowed){
                                    OutlinedTextField(search,{search=it},Modifier.fillMaxWidth(),singleLine=true,shape=RoundedCornerShape(20.dp),
                                        leadingIcon={Icon(Icons.Default.Search,null)},placeholder={Text(tr("Поиск в медиатеке","Search library"))},
                                        trailingIcon={if(search.isNotEmpty())Key(Icons.Default.Close,tr("Очистить","Clear")){search=""}})
                                    Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically){
                                        Key(Icons.Default.Favorite,tr("Избранное","Favorites"),if(onlyLiked)accent else Color.Gray){onlyLiked=!onlyLiked}
                                        listOf(tr("Треки","Tracks"),tr("Артист","Artist"),tr("Альбом","Album")).forEachIndexed {i,name->
                                            FilterChip(sort==i,{sort=i},{Text(name)},Modifier.padding(end=6.dp))
                                        }
                                    }
                                }
                                val rows=if(home)sorted else queue
                                if(!allowed) {
                                    Heading(tr("Музыка на устройстве","On this device"))
                                    Text(tr("Разреши доступ к аудио, чтобы увидеть свои треки.","Allow audio access to see your tracks."))
                                    Button({ask.launch(permission)}){Text(tr("Разрешить доступ","Allow access"))}
                                    TextButton({startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:$packageName")))}){Text(tr("Настройки доступа","App permissions"))}
                                } else if(rows.isEmpty()) Heading(when {
                                    loading->tr("Ищем музыку…","Scanning…")
                                    failed->tr("Ошибка чтения. Обнови список.","Scan failed. Refresh to retry.")
                                    else->tr("Треки не найдены","No tracks found")
                                }) else LazyColumn(Modifier.weight(1f)){
                                    itemsIndexed(rows){i,s-> if(s!=null) Track(s,s.id==current?.id,s.id in likes,sort==2&&home){
                                        if(p!=null){
                                            if(home)p.setMediaItems(sorted.map{it.item()},i,0L) else p.seekToDefaultPosition(i)
                                            p.prepare();p.play();page="player"
                                        } else Toast.makeText(this@Main,tr("Плеер ещё не готов","Player unavailable"),Toast.LENGTH_SHORT).show()
                                    }}
                                }
                            }
                        }
                    }
                    if(current!=null&&page!="player"){
                        Surface(shape=RoundedCornerShape(22.dp),color=accent.copy(alpha=.13f),modifier=Modifier.padding(vertical=6.dp)){
                            Row(verticalAlignment=Alignment.CenterVertically){
                                Box(Modifier.weight(1f)){Track(current,false,false,false){page="player"}}
                                Play(playing,ru){toggle()}
                                Skip(true,ru){p?.seekToNextMediaItem()}
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable fun Heading(s:String)=Text(s,Modifier.padding(vertical=14.dp),fontWeight=FontWeight.Bold,fontSize=20.sp)
@Composable fun Key(icon:ImageVector,name:String,color:Color=LocalContentColor.current,onClick:()->Unit){
    IconButton(onClick){Icon(icon,name,tint=color)}
}
@Composable fun Track(song:Song,selected:Boolean,liked:Boolean,album:Boolean,click:()->Unit){
    Row(Modifier.fillMaxWidth().clickable(onClick=click).padding(7.dp),verticalAlignment=Alignment.CenterVertically){
        Cover(song,Modifier.size(50.dp).clip(RoundedCornerShape(12.dp)))
        Column(Modifier.weight(1f).padding(horizontal=10.dp)){
            Text(song.title,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis,color=if(selected)MaterialTheme.colorScheme.primary else LocalContentColor.current)
            Text(if(album)song.album else song.artist,fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.alpha(.7f))
        }
        if(liked)Icon(Icons.Default.Favorite,null,tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(18.dp))
    }
}
