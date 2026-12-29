package app.musicode.core

data class SongFile(val key:String,val path:String,val title:String,val duration:Long)
data class Imported(val keys:List<String>,val skipped:Int)

private fun parts(path:String)=path.replace('\\','/').split('/').filter{it.isNotBlank()&&it!="."}
private fun resolve(base:String,line:String):String? {
    val dirs=if(line.startsWith('/')||':' in line)mutableListOf() else parts(base).toMutableList()
    for(p in parts(line)){
        if(p==".."){
            if(dirs.isEmpty())return null
            dirs.removeAt(dirs.lastIndex)
        }else dirs+=p
    }
    return dirs.joinToString("/")
}
fun relative(base:String,target:String):String{
    val a=parts(base)
    val b=parts(target)
    var n=0
    while(n<minOf(a.size,b.size)&&a[n]==b[n])n++
    val result=(List(a.size-n){".."}+b.drop(n)).joinToString("/")
    return if(result.startsWith("#"))"./$result" else result
}
fun encodeList(base:String,files:List<SongFile>)=buildString{
    appendLine("#EXTM3U")
    for(f in files){
        require('\n' !in f.path && '\r' !in f.path)
        appendLine("#EXTINF:${if(f.duration>0)f.duration/1000 else -1},${f.title.replace('\n',' ').replace('\r',' ')}")
        appendLine(relative(base,f.path))
    }
}
fun importList(base:String,data:String,files:List<SongFile>):Imported{
    val exact=files.groupBy{it.path}
    val folded=files.groupBy{it.path.lowercase()}
    val short=files.groupBy{it.path.substringAfterLast('/').lowercase()}
    val keys=mutableListOf<String>()
    var skipped=0
    for(line in data.removePrefix("\uFEFF").lineSequence()){
        val raw=line.trim().replace('\\','/')
        if(raw.isEmpty()||raw.startsWith('#'))continue
        if("://" in raw){skipped++;continue}
        val resolved=resolve(base,raw)
        val matches=resolved?.let{exact[it]?:folded[it.lowercase()]}
        val result=matches?.singleOrNull()?:if(matches==null){
            val tail=parts(raw).filterNot{it==".."||it.endsWith(':')}.joinToString("/").lowercase()
            val candidates=short[tail.substringAfterLast('/')].orEmpty()
            candidates.singleOrNull{it.path.lowercase().endsWith("/$tail")}?:candidates.singleOrNull()
        }else null
        if(result==null)skipped++ else keys+=result.key
    }
    return Imported(keys,skipped)
}

fun <T> restoredOrder(ids:List<String>,index:Int,library:Map<String,T>):Pair<List<T>,Int>{
    val result=ids.mapNotNull{library[it]}
    val n=ids.take(index.coerceAtLeast(0)).count{library.containsKey(it)}
    return result to n.coerceAtMost((result.size-1).coerceAtLeast(0))
}
