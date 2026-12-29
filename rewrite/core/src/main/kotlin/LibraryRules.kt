package app.musicode.core

private val extensions = setOf("mp3","flac","wav","ogg","opus","m4a","aac","ape","wv","oga","alac","mka","amr","ac3","eac3","adts")
fun audioFile(name:String) = name.substringAfterLast('.', "").lowercase() in extensions
fun childOf(path:String,parent:String):String? {
    val prefix = if(parent.isEmpty()) "" else "$parent/"
    if(!path.startsWith(prefix)) return null
    return path.removePrefix(prefix).substringBefore('/').takeIf { it.isNotEmpty() }
}
fun reusable(oldTime:Long,oldSize:Long,time:Long,size:Long) =
    time > 0 && size > 0 && oldTime == time && oldSize == size

fun <T> inPlaylistOrder(rows:List<T>,keys:List<String>,identity:(T)->String):List<T>{
    if(keys.isEmpty())return emptyList()
    val index=rows.associateBy(identity)
    return keys.mapNotNull(index::get)
}
fun moveTabLeft(order:String,tab:Char):String {
    val i=order.indexOf(tab)
    return if(i<=0)order else order.replaceRange(i-1,i+1,"$tab${order[i-1]}")
}

