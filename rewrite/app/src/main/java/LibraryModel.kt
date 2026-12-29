package app.musicode.player

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.*
import kotlinx.coroutines.*
import java.util.Locale

class LibraryModel(val app:Application):AndroidViewModel(app){
    private val config=app.getSharedPreferences("musicode",0)
    private val scanner=Scanner(app)
    var ru by mutableStateOf(config.getBoolean("ru",Locale.getDefault().language=="ru"))
    var roots by mutableStateOf(config.getStringSet("trees",emptySet()).orEmpty().toSet())
    var likes by mutableStateOf(config.getStringSet("likes02",emptySet()).orEmpty().toSet())
    var rows by mutableStateOf(listOf<RowData>())
    var busy by mutableStateOf(false)
    var count by mutableIntStateOf(0)
    var unavailable by mutableStateOf(listOf<String>())
    var error by mutableStateOf(false)
    private var job:Job?=null

    private var watching=false
    private var changed:Job?=null
    private var stoppedAt:Long?=null
    private val observer=object:android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())){
        override fun onChange(selfChange:Boolean){if(watching)scheduleUpdate()}
    }
    private fun scheduleUpdate(){
        if(roots.isEmpty())return
        changed?.cancel()
        changed=viewModelScope.launch{
            delay(1800)
            job?.join()
            if(watching&&roots.isNotEmpty())refresh(true)
        }
    }
    fun watch(){
        if(watching)return
        watching=true
        val audio=android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        for(uri in listOf(audio)+roots.map{Uri.parse(it)}){
            runCatching{app.contentResolver.registerContentObserver(uri,true,observer)}
        }
        stoppedAt?.let{if(android.os.SystemClock.elapsedRealtime()-it>15000)scheduleUpdate()}
        stoppedAt=null
    }
    fun unwatch(){
        watching=false
        stoppedAt=android.os.SystemClock.elapsedRealtime()
        changed?.cancel()
        runCatching{app.contentResolver.unregisterContentObserver(observer)}
    }
    override fun onCleared(){unwatch();super.onCleared()}
    init { refresh() }
    fun toggleLanguage(){
        ru=!ru
        config.edit().putBoolean("ru",ru).apply()
    }
    fun toggleLike(id:String){
        likes=if(id in likes)likes-id else likes+id
        config.edit().putStringSet("likes02",likes).apply()
    }
    fun add(uri:Uri){
        try {
            app.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
            update(roots+uri.toString())
        }catch(_:Exception){error=true}
    }
    fun update(values:Set<String>){
        roots=values
        if(watching){unwatch();watch()}
        config.edit().putStringSet("trees",values).apply()
        refresh()
    }
    fun refresh(quiet:Boolean=false){
        val prev=job
        prev?.cancel()
        val snapshot=roots.sorted()
        job=viewModelScope.launch {
            if(!quiet){busy=true;count=0;error=false;unavailable=emptyList()}
            val missing=mutableListOf<String>()
            try {
                prev?.join()
                val index=linkedMapOf<String,List<RowData>>()
                suspend fun publish(){
                    rows=withContext(Dispatchers.Default){
                        index.values.flatten().distinctBy{it.key}.sortedBy{it.title.lowercase()}
                    }
                }
                for(root in snapshot)index[root]=withContext(Dispatchers.IO){scanner.cached(root)}
                if(!quiet)publish()
                var total=0
                for(root in snapshot){
                    try {
                        index[root]=withContext(Dispatchers.IO){
                            scanner.scan(root,index.getValue(root)){ n->if(!quiet)count=total+n }
                        }
                        total+=index.getValue(root).size
                        if(!quiet)count=total
                    }catch(e:CancellationException){throw e}
                    catch(_:Exception){missing.add(root);if(!quiet)index[root]=emptyList()}
                }
                unavailable=missing
                publish()
                val old=config.getStringSet("likes",emptySet()).orEmpty()
                if(old.isNotEmpty()&&rows.isNotEmpty()){
                    val found=withContext(Dispatchers.IO){scanner.migrateFavorites(rows,old)}
                    val migrated=config.getStringSet("migrated",emptySet()).orEmpty()
                    likes=likes+(found-migrated)
                    config.edit().putStringSet("migrated",migrated+found).apply()
                    config.edit().putStringSet("likes02",likes).apply()
                }
            }catch(e:CancellationException){throw e}
            catch(_:Exception){error=true}
            finally{if(isActive)busy=false}
        }
    }
}
