package app.musicode.player

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract as Docs
import android.provider.DocumentsContract.Document as D
import android.provider.MediaStore
import androidx.room.Room
import app.musicode.core.*
import kotlinx.coroutines.*

typealias RowData = Catalog.Entry
val RowData.key get() = Uri.parse(uri).authority + ":" + doc
fun rootName(tree:String):String {
    val id=Docs.getTreeDocumentId(Uri.parse(tree))
    val volume=id.substringBefore(':')
    val folder=id.substringAfter(':').substringAfterLast('/')
    return if(volume=="primary" || volume==folder)folder else "$volume · $folder"
}

class Scanner(private val context:Context){
    private val resolver=context.contentResolver
    companion object {
        @Volatile private var shared:Catalog?=null
    }
    private val db by lazy {shared?:synchronized(Scanner::class.java){
        shared?:Room.databaseBuilder(context.applicationContext,Catalog::class.java,"catalog02.db").build().also{shared=it}
    }}
    fun cached(tree:String) = db.index().read(tree)
    private val columns=arrayOf(D.COLUMN_DOCUMENT_ID,D.COLUMN_DISPLAY_NAME,D.COLUMN_MIME_TYPE,D.COLUMN_LAST_MODIFIED,D.COLUMN_SIZE)
    private data class File(val id:String,val name:String,val time:Long,val bytes:Long)
    suspend fun scan(tree:String,old:List<RowData>,progress:(Int)->Unit):List<RowData>{
        val links=context.getSharedPreferences("lyricFiles",0).edit()
        val root=Uri.parse(tree)
        val previous=old.associateBy{it.doc}
        val rows=mutableListOf<RowData>()
        val seen=hashSetOf<String>()
        val todo=ArrayDeque<Pair<String,String>>()
        todo.add(Docs.getTreeDocumentId(root) to rootName(tree))
        fun uri(id:String)=Docs.buildDocumentUriUsingTree(root,id).toString()
        while(todo.isNotEmpty()){
            currentCoroutineContext().ensureActive()
            val (parent,path)=todo.removeFirst()
            if(!seen.add(parent))continue
            val children=Docs.buildChildDocumentsUriUsingTree(root,parent)
            val files=mutableListOf<File>()
            val texts=mutableMapOf<String,String>()
            val sheets=mutableListOf<String>()
            var cover:String?=null
            checkNotNull(resolver.query(children,columns,null,null,null)).use { c->
                check(!c.extras.getBoolean(Docs.EXTRA_LOADING,false))
                while(c.moveToNext()){
                    val id=c.getString(0)
                    val name=c.getString(1)?:continue
                    when{
                        c.getString(2)==D.MIME_TYPE_DIR -> todo.add(id to "$path/$name")
                        name.equals("cover.jpg",true) -> cover=uri(id)
                        name.equals("folder.jpg",true)&&cover==null -> cover=uri(id)
                        name.endsWith(".lrc",true)->texts[name.dropLast(4).lowercase()]=uri(id)
                        name.endsWith(".cue",true)->sheets+=id
                        audioFile(name)->files.add(File(id,name,c.getLong(3),c.getLong(4)))
                    }
                }
            }
            val cues=sheets.flatMap{id->
                runCatching{
                    val buf=ByteArray(1024*1024)
                    val count=resolver.openInputStream(Uri.parse(uri(id)))?.buffered()?.use{stream->
                        var used=0
                        while(used<buf.size){
                            val n=stream.read(buf,used,buf.size-used)
                            if(n<=0)break
                            used+=n
                        }
                        used
                    }?:0
                    val utf=String(buf,0,count,Charsets.UTF_8)
                    cueTracks(if('\uFFFD' in utf)String(buf,0,count,charset("windows-1251")) else utf)
                }.getOrDefault(emptyList())
            }.groupBy{it.file.lowercase()}
            for(f in files){
                currentCoroutineContext().ensureActive()
                links.putString(uri(f.id),texts[f.name.substringBeforeLast('.').lowercase()])
                val cached=previous[f.id]
                val row=RowData().also {
                    it.tree=tree; it.doc=f.id; it.uri=uri(f.id); it.path=path; it.cover=cover
                    it.modified=f.time; it.size=f.bytes
                    it.title=f.name.substringBeforeLast('.'); it.album=path.substringAfterLast('/')
                }
                if(cached!=null && reusable(cached.modified,cached.size,f.time,f.bytes)){
                    row.title=cached.title;row.album=cached.album;row.artist=cached.artist;row.duration=cached.duration
                }else readTags(row)
                val chapters=cues[f.name.lowercase()].orEmpty()
                if(chapters.isEmpty() || chapters.zipWithNext().any{it.first.start>=it.second.start} ||
                    (row.duration>0 && chapters.last().start>=row.duration))rows.add(row)
                else chapters.forEachIndexed{i,chapter->
                    val end=chapters.getOrNull(i+1)?.start?:row.duration
                    rows+=RowData().also{
                        it.doc=f.id+"#musicode-cue="+chapter.start
                        it.uri=row.uri;it.tree=row.tree;it.path=row.path;it.cover=row.cover
                        it.modified=row.modified;it.size=row.size
                        it.title=chapter.title.ifBlank{row.title}
                        it.artist=chapter.artist.ifBlank{row.artist}
                        it.album=chapter.album.ifBlank{row.album}
                        it.duration=(end-chapter.start).coerceAtLeast(0)
                    }
                }
                if(rows.size%25==0)progress(rows.size)
            }
        }
        links.apply()
        val dates=context.getSharedPreferences("libraryAdded",0)
        val edit=dates.edit()
        val now=System.currentTimeMillis()
        rows.forEach{if(!dates.contains(it.key))edit.putLong(it.key,now)}
        edit.apply()
        db.index().publish(tree,rows)
        return rows
    }
    private fun readTags(row:RowData){
        val m=MediaMetadataRetriever()
        try {
            m.setDataSource(context,Uri.parse(row.uri))
            fun tag(k:Int)=m.extractMetadata(k)?.takeIf{it.isNotBlank()}
            row.title=tag(MediaMetadataRetriever.METADATA_KEY_TITLE)?:row.title
            row.album=tag(MediaMetadataRetriever.METADATA_KEY_ALBUM)?:row.album
            row.artist=tag(MediaMetadataRetriever.METADATA_KEY_ARTIST)?:""
            row.duration=tag(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?:0
        }catch(e:SecurityException){throw e}
        catch(_:Exception){ /* Keep the filename when metadata cannot be decoded. */ }
        finally{runCatching{m.release()}}
    }
    fun migrateFavorites(rows:List<RowData>,legacy:Set<String>):Set<String>{
        if(android.os.Build.VERSION.SDK_INT<29 || legacy.isEmpty())return emptySet()
        val ids=legacy.mapNotNull {Uri.parse(it).lastPathSegment}.toSet()
        return rows.filter {row->
            runCatching {
                val media=MediaStore.getMediaUri(context,Uri.parse(row.uri))
                media!=null && media.lastPathSegment in ids && (media.path.orEmpty().contains("/audio/") || media.path.orEmpty().contains("/file/"))
            }.getOrDefault(false)
        }.map{it.key}.toSet()
    }
}









