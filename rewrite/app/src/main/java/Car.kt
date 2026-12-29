@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.musicode.player

import android.content.Context
import android.os.Process
import androidx.media3.common.*
import androidx.media3.session.*
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession.ControllerInfo
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.*
import java.util.concurrent.Executors

internal val shuffleCommand=SessionCommand("app.musicode.shuffle",android.os.Bundle.EMPTY)
internal val repeatCommand=SessionCommand("app.musicode.repeat",android.os.Bundle.EMPTY)
internal val closeCommand=SessionCommand("app.musicode.close",android.os.Bundle.EMPTY)

class Car(private val ctx:Context,private val dismiss:()->Unit):MediaLibrarySession.Callback{
    private val io=MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())
    private val prefs=ctx.getSharedPreferences("musicode",0)
    private val scanner=Scanner(ctx)
    fun close(){io.shutdown()}
    private fun tr(a:String,b:String)=if(prefs.getBoolean("ru",java.util.Locale.getDefault().language=="ru"))a else b
    fun controls(p:Player):List<CommandButton>{
        val repeat=when(p.repeatMode){
            1->CommandButton.ICON_REPEAT_ONE
            2->CommandButton.ICON_REPEAT_ALL
            else->CommandButton.ICON_REPEAT_OFF
        }
        return listOf(
            CommandButton.Builder(if(p.shuffleModeEnabled)CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
                .setDisplayName(tr("Перемешать","Shuffle")).setSessionCommand(shuffleCommand)
                .setSlots(CommandButton.SLOT_BACK_SECONDARY,CommandButton.SLOT_OVERFLOW).build(),
            CommandButton.Builder(repeat).setDisplayName(tr("Повтор","Repeat")).setSessionCommand(repeatCommand)
                .setSlots(CommandButton.SLOT_FORWARD_SECONDARY,CommandButton.SLOT_OVERFLOW).build(),
            CommandButton.Builder(CommandButton.ICON_UNDEFINED).setCustomIconResId(R.drawable.mc_close)
                .setDisplayName(tr("Закрыть плеер","Close player")).setSessionCommand(closeCommand)
                .setSlots(CommandButton.SLOT_OVERFLOW).build())
    }
    override fun onConnect(session:MediaSession,controller:ControllerInfo):MediaSession.ConnectionResult{
        val commands=MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
            .add(shuffleCommand).add(repeatCommand).add(closeCommand).build()
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session).setAvailableSessionCommands(commands).build()
    }
    override fun onCustomCommand(session:MediaSession,controller:ControllerInfo,customCommand:SessionCommand,args:android.os.Bundle):ListenableFuture<SessionResult>{
        val p=session.player
        when(customCommand){
            shuffleCommand->p.shuffleModeEnabled=!p.shuffleModeEnabled
            repeatCommand->p.repeatMode=(p.repeatMode+1)%3
            closeCommand->dismiss()
            else->return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
        }
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }
    private fun songs()=prefs.getStringSet("trees",emptySet()).orEmpty().flatMap{scanner.cached(it)}.distinctBy{it.key}
    private fun folder(id:String,title:String)=MediaItem.Builder().setMediaId(id)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(false)
        .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).build()).build()
    private fun menus()=listOf(folder("folders",tr("Папки","Folders")),folder("lists",tr("Плейлисты","Playlists")),
        folder("queues",tr("Очереди","Queues")),folder("tracks",tr("Треки","Tracks")))
    private fun children(id:String):List<MediaItem>{
        when(id){
            "root"->return menus()
            "lists"->return listOf(folder("likes",tr("Избранное","Favorites")))+prefs.getStringSet("lists03",emptySet()).orEmpty().sorted().map{folder("list:$it",it)}
            "queues"->return prefs.ids("queueNames").ifEmpty{listOf(tr("Основная","Main"))}.mapIndexed{i,n->folder("q:$i",n)}
        }
        val all=songs()
        if(id=="folders")return all.map{it.path}.distinct().sorted().map{folder("dir:$it",it)}
        val index=all.associateBy{it.key}
        val rows=when{
            id=="tracks"->all.sortedBy{it.title.lowercase()}
            id=="likes"->prefs.getStringSet("likes02",emptySet()).orEmpty().mapNotNull(index::get)
            id.startsWith("list:")->prefs.ids("sequence03:"+id.drop(5)).mapNotNull(index::get)
            id.startsWith("q:")->prefs.ids("queue:"+id.drop(2)).mapNotNull(index::get)
            id.startsWith("dir:")->all.filter{it.path==id.drop(4)}.cueOrder()
            else->emptyList()
        }
        return rows.map{it.item()}
    }
    override fun onGetLibraryRoot(session:MediaLibrarySession,browser:ControllerInfo,params:LibraryParams?)=
        Futures.immediateFuture(LibraryResult.ofItem(folder("root","musicode"),params))
    override fun onGetChildren(session:MediaLibrarySession,browser:ControllerInfo,parentId:String,page:Int,pageSize:Int,params:LibraryParams?):ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
        io.submit<LibraryResult<ImmutableList<MediaItem>>>{
            val list=children(parentId)
            val start=(page.toLong()*pageSize).coerceIn(0,list.size.toLong()).toInt()
            LibraryResult.ofItemList(list.subList(start,minOf(list.size.toLong(),start.toLong()+pageSize).toInt()),params)
        }
    override fun onGetItem(session:MediaLibrarySession,browser:ControllerInfo,mediaId:String):ListenableFuture<LibraryResult<MediaItem>> =
        io.submit<LibraryResult<MediaItem>>{
            val item=menus().find{it.mediaId==mediaId}?:songs().find{it.key==mediaId}?.item()
            if(item==null)LibraryResult.ofError(SessionError.ERROR_BAD_VALUE) else LibraryResult.ofItem(item,null)
        }
    override fun onAddMediaItems(session:MediaSession,controller:ControllerInfo,mediaItems:List<MediaItem>):ListenableFuture<List<MediaItem>>{
        if(controller.uid==Process.myUid()&&mediaItems.all{it.localConfiguration!=null})return Futures.immediateFuture(mediaItems)
        return io.submit<List<MediaItem>>{
            val index=songs().associateBy{it.key}
            mediaItems.mapNotNull{index[it.mediaId]?.item()}
        }
    }
}
