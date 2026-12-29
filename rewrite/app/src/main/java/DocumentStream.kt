@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.musicode.player

import android.content.ContentResolver
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import app.musicode.core.seekForward
import java.io.*
import kotlinx.coroutines.flow.MutableStateFlow

// Some SAF providers expose a stream but cannot supply a typed, seekable descriptor.
class DocumentStream(private val resolver:ContentResolver):BaseDataSource(false){
    private var source:InputStream?=null
    private var address:Uri?=null
    private var remaining=C.LENGTH_UNSET.toLong()
    override fun getUri()=address
    override fun open(dataSpec:DataSpec):Long{
        transferInitializing(dataSpec)
        val uri=dataSpec.uri
        if(uri.scheme!=ContentResolver.SCHEME_CONTENT)throw FileNotFoundException("Local documents only")
        val stream=resolver.openInputStream(uri)?.buffered(65536)?:throw FileNotFoundException()
        try{
            stream.seekForward(dataSpec.position)
        }catch(e:Exception){
            stream.close()
            throw e
        }
        remaining=dataSpec.length
        if(remaining<0){
            val size=runCatching{
                resolver.query(uri,arrayOf(android.provider.OpenableColumns.SIZE),null,null,null)?.use{
                    if(it.moveToFirst()&&!it.isNull(0))it.getLong(0) else null
                }
            }.getOrNull()
            if(size!=null&&size>dataSpec.position)remaining=size-dataSpec.position
        }
        source=stream
        address=uri
        transferStarted(dataSpec)
        return remaining
    }
    override fun read(buffer:ByteArray,offset:Int,length:Int):Int{
        if(length==0)return 0
        if(remaining==0L)return C.RESULT_END_OF_INPUT
        val requested=if(remaining<0)length else minOf(length.toLong(),remaining).toInt()
        val n=checkNotNull(source).read(buffer,offset,requested)
        if(n>0){
            if(remaining>=0)remaining-=n
            bytesTransferred(n)
        }
        return n
    }
    override fun close(){
        val old=source?:return
        source=null
        address=null
        try{old.close()}finally{transferEnded()}
    }
}

data class PlaybackFault(val code:Int,val detail:String,val access:Boolean)
object Failures {
    val compatible=MutableStateFlow(false)
    val latest=MutableStateFlow<PlaybackFault?>(null)
    fun describe(error:PlaybackException):PlaybackFault{
        val causes=generateSequence<Throwable>(error){it.cause}.take(9).toList()
        val reason=causes.last()
        val access=causes.any{it is FileNotFoundException || it is SecurityException}||
            error.errorCode==PlaybackException.ERROR_CODE_IO_NO_PERMISSION||
            error.errorCode==PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND
        val site=reason.stackTrace.firstOrNull{it.className.startsWith("app.musicode.")}?:reason.stackTrace.firstOrNull()
        val summary="${error.errorCode} · ${error.errorCodeName}\n${reason.javaClass.simpleName}\n${site?.let{it.className.substringAfterLast(".")+"."+it.methodName+":"+it.lineNumber}.orEmpty()}"
        return PlaybackFault(error.errorCode,summary,access)
    }
}

