package app.musicode.core

enum class Theme { AMOLED, ALBUM_TINT, MATERIAL_YOU }
enum class Tab { FOLDERS, TRACKS, ALBUMS, PLAYLISTS }
enum class Language { RU, EN }
data class Preferences(
    val theme: Theme = Theme.AMOLED,
    val tabs: List<Tab> = Tab.entries,
    val waveform: Boolean = false,
    val crossfadeMs: Int = 0
) {
    init {
        require(tabs.isNotEmpty() && tabs.distinct() == tabs)
        require(crossfadeMs in 0..12000)
    }
}
data class Source(val treeUri: String, val documentId: String)
data class Track(
    val id: String, val source: Source, val title: String,
    val artist: String?, val album: String?, val durationMs: Long?,
    val cueStartMs: Long = 0, val cueEndMs: Long? = null
)
data class QueueState(val id: String, val name: String, val tracks: List<String>,
                      val index: Int = 0, val positionMs: Long = 0) {
    init {
        require(positionMs >= 0)
        require(if (tracks.isEmpty()) index == 0 else index in tracks.indices)
    }
}
data class Queues(val items: List<QueueState>, val activeId: String) {
    init {
        require(items.size in 1..5 && items.distinctBy { it.id }.size == items.size)
        require(items.any { it.id == activeId })
    }
    fun switchTo(id: String, currentIndex: Int, positionMs: Long) = Queues(
        items.map { if (it.id == activeId) it.copy(index = currentIndex, positionMs = positionMs) else it }, id
    )
}
interface Library {
    suspend fun scan(allowedTrees: Set<String>)
    suspend fun search(text: String, offset: Int, limit: Int): List<Track>
}
interface AudioEngine {
    suspend fun load(queue: QueueState)
    fun play()
    fun pause()
    fun seek(positionMs: Long)
}
interface QueueStore {
    suspend fun restore(): Queues?
    suspend fun save(snapshot: Queues)
}
