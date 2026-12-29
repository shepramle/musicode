package app.musicode.player

import android.content.*
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import app.musicode.core.Sound
import kotlinx.coroutines.*
import org.json.*

private const val LIMIT=24*1024*1024
private val ranges=mapOf("theme03" to 0..2,"cols" to 2..3,"slot" to 0..4,
    "gainMode" to 0..2,"fadeSeconds" to 0..12,"widgetOpacity" to 0..100)

private fun Context.snapshot():JSONObject{
    val values=JSONObject()
    val all=getSharedPreferences("musicode",0).all
    for((k,v) in all){
        if(k in setOf("trees","sleep","output","estimated","likes","migrated"))continue
        values.put(k,if(v is Set<*>)JSONArray(v.toList())else v)
    }
    val defaults=mapOf("ru" to (java.util.Locale.getDefault().language=="ru"),"theme03" to 0,
        "tabs03" to "0132","cols" to 2,"widgetOpacity" to 90,"waveform" to false,
        "gainMode" to 0,"fadeSeconds" to 0,"likes02" to JSONArray(),"lists03" to JSONArray())
    for((k,v) in defaults)if(!values.has(k))values.put(k,v)
    if(!values.has("queueNames"))values.put("queueNames","[\"1\"]")
    if(!values.has("slot"))values.put("slot",0)
    for(i in 0 until JSONArray(values.getString("queueNames")).length()){
        if(!values.has("queue:$i"))values.put("queue:$i","[]")
    }
    val dates=JSONObject()
    getSharedPreferences("libraryAdded",0).all.forEach{(k,v)->dates.put(k,v)}
    return JSONObject().put("format","musicode/1").put("data",values).put("added",dates)
}
private fun strings(a:JSONArray):List<String>{
    require(a.length()<=100000)
    return List(a.length()){a.get(it) as String}
}
private fun Context.validate(data:JSONObject):Pair<SharedPreferences.Editor,SharedPreferences.Editor>{
    require(data.getString("format")=="musicode/1")
    val obj=data.getJSONObject("data")
    val edit=getSharedPreferences("musicode",0).edit()
    val queues=strings(JSONArray(obj.getString("queueNames")))
    require(queues.size in 1..5&&obj.getInt("slot") in queues.indices)
    for(k in obj.keys()){
        val v=obj.get(k)
        when{
            k in ranges||k.startsWith("plays:")||k.startsWith("index:")->{
                require(v is Int && v in (ranges[k]?:0..Int.MAX_VALUE))
                edit.putInt(k,v)
            }
            k=="ru"||k=="waveform"->edit.putBoolean(k,v as Boolean)
            k=="tabs03"->{
                require(v is String&&v.isNotEmpty()&&v.length<=4&&v.toSet().size==v.length&&v.all{it in "0123"})
                edit.putString(k,v)
            }
            k=="lists03"||k=="likes02"||k.startsWith("presets:")->edit.putStringSet(k,strings(v as JSONArray).toSet())
            k=="queueNames"||k.startsWith("sequence03:")||k.startsWith("queue:")->{
                strings(JSONArray(v as String))
                edit.putString(k,v)
            }
            k.startsWith("cursor:")->edit.putString(k,v as String)
            k.startsWith("position:")||k.startsWith("resume:")->{
                require(v is Long||v is Int)
                edit.putLong(k,(v as Number).toLong().also{require(it>=0)})
            }
            k.startsWith("dsp:")||k.startsWith("preset:")->{
                require(v is String&&v.length<=512&&Sound.decode(v).encode()==v)
                edit.putString(k,v)
            }
            else->error("Unknown field")
        }
    }
    require(obj.has("tabs03")&&obj.has("lists03")&&obj.has("likes02"))
    val dates=data.getJSONObject("added")
    val added=getSharedPreferences("libraryAdded",0).edit()
    for(k in dates.keys())added.putLong(k,dates.getLong(k))
    return edit to added
}
private fun Context.readBackup(file:Uri):JSONObject{
    val bytes=java.io.ByteArrayOutputStream()
    checkNotNull(contentResolver.openInputStream(file)).use{stream->
        val b=ByteArray(16384)
        while(true){
            val n=stream.read(b)
            if(n<0)break
            require(bytes.size()+n<=LIMIT)
            bytes.write(b,0,n)
        }
    }
    return JSONObject(bytes.toString("UTF-8")).also{validate(it)}
}

@Composable fun BackupPanel(ru:Boolean,prepare:()->Unit,after:()->Unit){
    val app=LocalContext.current.applicationContext
    val scope=rememberCoroutineScope()
    var busy by remember{mutableStateOf(false)}
    var data by remember{mutableStateOf<JSONObject?>(null)}
    fun tr(a:String,b:String)=if(ru)a else b
    fun report(s:String)=Toast.makeText(app,s,Toast.LENGTH_LONG).show()
    fun perform(job:suspend ()->Unit){
        busy=true
        scope.launch{
            try{job()}catch(e:Exception){report(tr("Ошибка копирования. Проверь файл и доступ.","Backup error. Check file and permissions."))}
            finally{busy=false}
        }
    }
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->
        if(uri!=null)perform{
            withContext(Dispatchers.IO){
                val bytes=app.snapshot().toString().toByteArray()
                require(bytes.size<=LIMIT)
                app.validate(JSONObject(String(bytes,Charsets.UTF_8)))
                checkNotNull(app.contentResolver.openOutputStream(uri,"wt")).use{it.write(bytes)}
                app.readBackup(uri)
            }
            report(tr("Копия сохранена и проверена","Backup saved and verified"))
        }
    }
    val load=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)perform{data=withContext(Dispatchers.IO){app.readBackup(uri)}}
    }
    Text(tr("Резервная копия","Backup"),fontSize=20.sp)
    Text(tr("Настройки, звук, статистика, плейлисты и очереди. Музыку и доступ к папкам нужно перенести отдельно.",
        "Settings, sound, statistics, playlists and queues. Transfer music and grant folder access separately."),fontSize=13.sp,color=dims)
    Row{
        TextButton({save.launch("musicode-backup.json")},enabled=!busy){Text(tr("Сохранить","Export"))}
        TextButton({load.launch(arrayOf("application/json","text/plain","application/octet-stream"))},enabled=!busy){Text(tr("Восстановить","Restore"))}
    }
    if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
    data?.let{backup->
        val obj=backup.getJSONObject("data")
        AlertDialog(onDismissRequest={data=null},title={Text(tr("Восстановить копию?","Restore backup?"))},
            text={Text(tr("Значения из файла заменят совпадающие настройки и списки. Воспроизведение остановится.",
                "Matching settings and lists will be overwritten. Playback will stop.")+"\n"+
                tr("Плейлистов","Playlists")+" · "+(obj.optJSONArray("lists03")?.length()?:0))},
            confirmButton={TextButton({
                data=null
                perform{
                    prepare()
                    withContext(NonCancellable+Dispatchers.IO){
                        val (edit,dates)=app.validate(backup)
                        check(dates.commit()&&edit.commit())
                    }
                    Widgets.render(app)
                    report(tr("Копия восстановлена","Backup restored"))
                    after()
                }
            }){Text(tr("Восстановить","Restore"))}},
            dismissButton={TextButton({data=null}){Text(tr("Отмена","Cancel"))}})
    }
}


