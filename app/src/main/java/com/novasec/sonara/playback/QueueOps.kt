package com.novasec.sonara.playback

import androidx.media3.common.Player
import com.novasec.sonara.data.Library
import com.novasec.sonara.util.ShuffleLogic

/** Queue changes that work on any Player (the service's ExoPlayer or the UI's MediaController). */
object QueueOps {

    fun ids(player: Player): List<Long> =
        (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).mediaId.toLongOrNull() }

    /**
     * Turns shuffle on by moving the current song to the front and shuffling everything else,
     * or off by putting the queue back in its earlier order. Playback is never interrupted.
     */
    fun setShuffle(player: Player, on: Boolean, library: Library) {
        if (on == PlayerExtras.shuffle.value) return
        val count = player.mediaItemCount
        val cur = player.currentMediaItemIndex
        if (count < 2 || cur < 0) {
            PlayerExtras.shuffle.value = on
            if (on) PlayerExtras.orderBeforeShuffle = ids(player)
            return
        }
        val items = (0 until count).map { player.getMediaItemAt(it) }
        if (on) {
            PlayerExtras.orderBeforeShuffle = items.mapNotNull { it.mediaId.toLongOrNull() }
            val rest = items.filterIndexed { i, _ -> i != cur }
            val shuffled = ShuffleLogic.smartShuffle(rest, { item ->
                item.mediaId.toLongOrNull()?.let { library.song(it)?.artist } ?: item.mediaMetadata.artist?.toString() ?: ""
            })
            if (cur + 1 < count) player.removeMediaItems(cur + 1, count)
            if (cur > 0) player.removeMediaItems(0, cur)
            player.addMediaItems(shuffled)
        } else {
            val original = PlayerExtras.orderBeforeShuffle
            val present = items.associateBy { it.mediaId }
            val ordered = original.map { it.toString() }.filter { it in present }.toMutableList()
            for (it in items) if (it.mediaId !in ordered) ordered.add(it.mediaId) // songs added while shuffled
            val currentId = items[cur].mediaId
            val pos = ordered.indexOf(currentId)
            val before = ordered.subList(0, pos).mapNotNull { present[it] }
            val after = ordered.subList(pos + 1, ordered.size).mapNotNull { present[it] }
            if (cur + 1 < count) player.removeMediaItems(cur + 1, count)
            if (cur > 0) player.removeMediaItems(0, cur)
            if (before.isNotEmpty()) player.addMediaItems(0, before)
            if (after.isNotEmpty()) player.addMediaItems(after)
        }
        PlayerExtras.shuffle.value = on
    }
}
