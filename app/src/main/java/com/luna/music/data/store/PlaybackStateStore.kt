package com.luna.music.data.store

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.io.File

/**
 * The queue as it stood when the app last had it, so closing the app is not the same as stopping.
 *
 * Only **track ids** are kept, in queue order. The tracks themselves come from MediaStore and are
 * never persisted anywhere in this app, so the restore goes through [com.luna.music.data.model.Library.resolve]
 * like a playlist does — which also means a track that has since been deleted, hidden or moved off
 * the card simply isn't in the restored queue instead of failing to load when it is reached.
 *
 * [index] is a position in [trackIds] rather than a track id because a queue may hold the same
 * track twice; the id at that index is what the restore actually matches on, so a queue that lost a
 * few tracks still comes back on the right one.
 *
 * Two things are deliberately *not* stored. Whether it was playing — restoring the queue puts the
 * strip back with the track you left on it, while resuming playback is something nobody asked the
 * app to do by launching it. And, as a rule, the position within the track: coming back to the
 * middle of a song is not what anyone wants from it, so a restored track starts at its beginning.
 *
 * The exception is [positionMs], for tracks long enough that starting over *is* the loss — a
 * podcast, an audiobook. It is kept only for a current track at least
 * [com.luna.music.data.store.Settings.resumePositionMinutes] long, and 0 otherwise.
 */
@Serializable
data class SavedQueue(
    val trackIds: List<Long> = emptyList(),
    val index: Int = 0,
    val shuffle: Boolean = false,
    /**
     * The order [trackIds] was in before it was shuffled, so the toggle is still reversible after a
     * relaunch. Null whenever there is nothing to go back to — see
     * [com.luna.music.playback.PlayerController], where shuffling means rearranging the queue rather
     * than reading it out of order.
     */
    val unshuffledIds: List<Long>? = null,
    val repeatMode: Int = 0,
    /**
     * Where in the track at [index] playback was, in milliseconds. 0 means "from the top", which is
     * what every track shorter than the resume threshold gets — see the class comment.
     *
     * On disk this lives in [SavedPosition], not here; it is put back into the value
     * [PlaybackStateStore.awaitLoaded] returns, and a file written before the split still has it.
     */
    val positionMs: Long = 0L
) {
    val isEmpty: Boolean get() = trackIds.isEmpty()

    companion object {
        val Empty = SavedQueue()
    }
}

/**
 * Where in the current track playback was — kept in a file of its own, apart from [SavedQueue].
 *
 * The position is the one part of the state that changes while nothing else does: it is written
 * every couple of seconds while a track plays, and writing the whole queue (thousands of ids, for a
 * shuffled library) that often to save one number would be most of the app's disk traffic. So the
 * queue is rewritten only when it changes, and this small record carries the moment.
 *
 * [trackId] ties it to the track it was measured in. The two files are written independently, so a
 * process killed between them can leave a position for a track the stored queue is not on; it is
 * then ignored rather than applied to the wrong song.
 */
@Serializable
data class SavedPosition(
    val trackId: Long = 0L,
    val positionMs: Long = 0L
)

class PlaybackStateStore(context: Context, scope: CoroutineScope) {

    // Short enough that the position saved every [PlayerController.PositionSaveMs] reaches the disk
    // well inside three seconds of the moment it describes — a killed app never comes back further
    // behind than that — and still long enough that a burst of player events (a skip and its pause,
    // a reorder) is one write rather than several.
    private val debounceMs = 500L

    private val store = JsonStore(
        file = File(context.filesDir, "playback.json"),
        serializer = SavedQueue.serializer(),
        defaultValue = SavedQueue.Empty,
        scope = scope,
        debounceMs = debounceMs
    )

    private val position = JsonStore(
        file = File(context.filesDir, "playback-position.json"),
        serializer = SavedPosition.serializer(),
        defaultValue = SavedPosition(),
        scope = scope,
        debounceMs = debounceMs
    )

    /**
     * The stored queue once both files have been read — see [JsonStore.awaitLoaded] — with the
     * position put back in it when it belongs to the queue's current track.
     *
     * A file from before the position moved out still carries it in [SavedQueue.positionMs], and
     * that is used when there is no separate record yet, so an update does not lose the place.
     */
    suspend fun awaitLoaded(): SavedQueue {
        val queue = store.awaitLoaded()
        val saved = position.awaitLoaded()
        if (queue.isEmpty) return queue
        val currentId = queue.trackIds.getOrNull(queue.index)
        return when {
            saved.trackId != 0L && saved.trackId == currentId -> queue.copy(positionMs = saved.positionMs)
            saved.trackId != 0L -> queue.copy(positionMs = 0L)
            else -> queue
        }
    }

    /**
     * Records [queue]. The queue file is touched only when something other than the position
     * changed; the position goes to its own record every time.
     */
    fun save(queue: SavedQueue) {
        val withoutPosition = queue.copy(positionMs = 0L)
        if (store.state.value != withoutPosition) store.update { withoutPosition }
        val currentId = queue.trackIds.getOrNull(queue.index) ?: 0L
        val moment = SavedPosition(currentId, queue.positionMs)
        if (position.state.value != moment) position.update { moment }
    }

    fun clear() {
        store.update { SavedQueue.Empty }
        position.update { SavedPosition() }
    }

    suspend fun flush() {
        store.flush()
        position.flush()
    }
}
