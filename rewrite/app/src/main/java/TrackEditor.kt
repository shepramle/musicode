package app.musicode.player

import android.content.*
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import app.musicode.core.*
import kotlinx.coroutines.*
import java.io.*

private fun Context.stream(uri:Uri)=checkNotNull(contentResolver.openInputStream(uri)).buffered()
private fun same(a:InputStream,b:InputStream):Boolean{
    val x=ByteArray(65536)
    val y=ByteArray(x.size)
    val second=DataInputStream(b)
    while(true){
        val n=a.read(x)
        if(n<0)return b.read()==-1
        second.readFully(y,0,n)
        for(i in 0 until n)if(x[i]!=y[i])return false
    }
}

private fun Context.commitTags(s:RowData,uri:Uri,original:List<String>,changes:Map<Int,String>){
    require(uri.authority==Uri.parse(s.uri).authority && DocumentsContract.getDocumentId(uri)==s.doc)
    require("#musicode-cue=" !in s.doc)
    val dir=File(filesDir,"tag-backups").also{it.mkdirs()}
    require(s.size>0&&dir.usableSpace>s.size+32L*1024*1024)
    val backup=File.createTempFile("original-",".audio",dir)
    val count=stream(uri).use{src->backup.outputStream().use{src.copyTo(it)}}
    check(count==s.size)
    val header=backup.inputStream().buffered().use{tags(it,changes)}
    require(header.fields==original && header.offset<count)
    val edited=tags(header.header.inputStream())
    require(edited.fields==original.mapIndexed{i,v->changes[i]?:v})
    fun expected():InputStream{
        val audio=backup.inputStream()
        audio.channel.position(header.offset.toLong())
        return SequenceInputStream(header.header.inputStream(),audio)
    }
    fun write(data:InputStream){
        data.use{src->checkNotNull(contentResolver.openOutputStream(uri,"rwt")).use{dst->src.copyTo(dst)}}
    }
    check(stream(uri).use{a->backup.inputStream().use{b->same(a,b)}})
    try{
        write(expected())
        check(stream(uri).use{a->expected().use{b->same(a,b)}})
    }catch(e:Exception){
        if(!runCatching{stream(uri).use{a->backup.inputStream().use{b->same(a,b)}}}.getOrDefault(false)){
            write(backup.inputStream())
            check(stream(uri).use{a->backup.inputStream().use{b->same(a,b)}})
        }
        throw e
    }
}

@Composable fun TrackEditor(s:RowData,ru:Boolean,close:()->Unit,saved:()->Unit){
    val ctx=LocalContext.current.applicationContext
    fun tr(a:String,b:String)=if(ru)a else b
    val scope=rememberCoroutineScope()
    val names=if(ru)listOf("Название","Исполнитель","Альбом","Год","Жанр","№ трека") else listOf("Title","Artist","Album","Year","Genre","Track number")
    var base by remember{mutableStateOf<List<String>?>(null)}
    var fields by remember{mutableStateOf(emptyList<String>())}
    var message by remember{mutableStateOf("")}
    var confirm by remember{mutableStateOf(false)}
    var writing by remember{mutableStateOf(false)}
    LaunchedEffect(s.key){
        val initial=withContext(Dispatchers.IO){
            runCatching{
                require("#musicode-cue=" !in s.doc)
                ctx.stream(Uri.parse(s.uri)).use{tags(it).fields}
            }.getOrNull()
        }
        if(initial==null)message=tr("Этот формат или заголовок пока недоступен для записи.","Unsupported format or header.")
        else{base=initial;fields=initial}
    }
    val changes=fields.indices.filter{base?.get(it)!=fields[it]}.associateWith{fields[it]}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null&&base!=null&&changes.isNotEmpty()){
            writing=true
            scope.launch{
                val result=withContext(NonCancellable+Dispatchers.IO){runCatching{ctx.commitTags(s,uri,base!!,changes)}}
                writing=false
                if(result.isSuccess){
                    Toast.makeText(ctx,tr("Теги сохранены","Tags saved"),Toast.LENGTH_SHORT).show()
                    saved()
                }else message=tr("Запись не подтверждена. Проверь выбранный файл, свободное место и доступ.","Save not verified. Check the file, storage and permissions.")
            }
        }
    }
    AlertDialog(onDismissRequest={if(!writing)close()},properties=DialogProperties(dismissOnClickOutside=false),
        title={Text(tr("Теги","Tags"))},text={
            Column(Modifier.verticalScroll(rememberScrollState())){
                Text(s.doc.substringAfterLast('/'))
                if(message.isNotBlank())Text(message,color=MaterialTheme.colorScheme.error)
                if(writing)LinearProgressIndicator()
                if(confirm){
                    changes.forEach{(i,v)->Text(names[i]+" · "+base!![i]+" → "+v,Modifier.padding(vertical=6.dp))}
                    Text(tr("Плеер запишет теги прямо в файл и сохранит оригинал в данных приложения. Для разрешения записи выбери этот же файл.","The original will be backed up in app storage. Select the same file to authorize writing the tags."))
                }else fields.forEachIndexed{i,v->
                    OutlinedTextField(v,{n->if(n.length<=512)fields=fields.toMutableList().also{it[i]=n}},
                        label={Text(names[i])},singleLine=true,enabled=!writing)
                }
            }
        },confirmButton={TextButton({
            if(confirm)picker.launch(arrayOf("audio/*","application/octet-stream")) else confirm=true
        },enabled=changes.isNotEmpty()&&!writing){Text(if(confirm)tr("Записать","Write") else tr("Проверить","Review"))}},
        dismissButton={TextButton({if(confirm)confirm=false else close()},enabled=!writing){Text(tr("Назад","Back"))}})
}
