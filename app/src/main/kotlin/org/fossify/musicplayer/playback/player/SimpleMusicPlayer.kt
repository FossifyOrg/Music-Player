package org.fossify.musicplayer.playback.player

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import org.fossify.musicplayer.extensions.currentMediaItems
import org.fossify.musicplayer.extensions.maybeForceNext
import org.fossify.musicplayer.extensions.maybeForcePrevious
import org.fossify.musicplayer.extensions.maybeRestartOnPrevious
import org.fossify.musicplayer.extensions.move
import org.fossify.musicplayer.extensions.shuffledMediaItemsIndices
import org.fossify.musicplayer.inlines.indexOfFirstOrNull
import kotlin.random.Random

@UnstableApi
class SimpleMusicPlayer(private val exoPlayer: ExoPlayer) : ForwardingPlayer(exoPlayer) {

    /**
     * The default implementation only advertises the seek to next and previous item in the case
     * that it's not the first or last track. We manually advertise that these
     * are available to ensure next/previous buttons are always visible.
     */
    override fun getAvailableCommands(): Player.Commands {
        return super.getAvailableCommands()
            .buildUpon()
            .addAll(
                COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                COMMAND_SEEK_TO_PREVIOUS,
                COMMAND_SEEK_TO_NEXT,
                COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            )
            .build()
    }

    override fun seekToNext() {
        play()
        if (maybeForceNext()) return
        super.seekToNext()
    }

    override fun seekToPrevious() {
        play()
        if (maybeRestartOnPrevious()) return
        if (maybeForcePrevious()) return
        super.seekToPrevious()
    }

    override fun seekToNextMediaItem() = seekToNext()

    override fun seekToPreviousMediaItem() = seekToPrevious()

    override fun getAudioSessionId() = exoPlayer.audioSessionId

    /**
     * Creates a new shuffle order each time shuffle is enabled. ExoPlayer keeps the previous order when shuffle is
     * turned off and on again, which made the same order repeat, so the order is rebuilt here.
     */
    override fun setShuffleModeEnabled(shuffleModeEnabled: Boolean) {
        if (shuffleModeEnabled && !exoPlayer.shuffleModeEnabled) {
            createShuffleOrderStartingWithCurrentItem()
        }
        super.setShuffleModeEnabled(shuffleModeEnabled)
    }

    /**
     * ExoPlayer replaces the shuffle order with a random one when the playlist is replaced, so the item that starts
     * playing can sit in the middle of the order. The order is rebuilt so that it starts with that item.
     */
    override fun setMediaItems(mediaItems: List<MediaItem>) {
        super.setMediaItems(mediaItems)
        maybeCreateShuffleOrderStartingWithCurrentItem()
    }

    override fun setMediaItems(mediaItems: List<MediaItem>, resetPosition: Boolean) {
        super.setMediaItems(mediaItems, resetPosition)
        maybeCreateShuffleOrderStartingWithCurrentItem()
    }

    override fun setMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long) {
        super.setMediaItems(mediaItems, startIndex, startPositionMs)
        maybeCreateShuffleOrderStartingWithCurrentItem()
    }

    private fun maybeCreateShuffleOrderStartingWithCurrentItem() {
        if (exoPlayer.shuffleModeEnabled) {
            createShuffleOrderStartingWithCurrentItem()
        }
    }

    /**
     * Starts the shuffled order with the item that is playing, followed by a random order of the other items.
     * Without this the current item can sit in the middle of the order, and the items before it are skipped.
     */
    private fun createShuffleOrderStartingWithCurrentItem() {
        val itemCount = exoPlayer.mediaItemCount
        val currentIndex = exoPlayer.currentMediaItemIndex
        if (itemCount == 0 || currentIndex !in 0 until itemCount) return

        val indices = listOf(currentIndex) + (0 until itemCount).filter { it != currentIndex }.shuffled()
        exoPlayer.shuffleOrder = DefaultShuffleOrder(indices.toIntArray(), Random.nextLong())
    }

    fun setSkipSilence(skipSilence: Boolean) {
        exoPlayer.skipSilenceEnabled = skipSilence
    }

    /**
     * This is done here only because the player interface doesn't yet support the shuffle order concept: https://github.com/androidx/media/issues/325
     * To ensure the correct item is played, we manually alter the shuffle order here.
     */
    @Deprecated("Should be rewritten when https://github.com/androidx/media/issues/325 is implemented.")
    fun setShuffleIndices(indices: IntArray) {
        val shuffleOrder = DefaultShuffleOrder(indices, Random.nextLong())
        exoPlayer.shuffleOrder = shuffleOrder
    }

    @Deprecated("Should be rewritten when https://github.com/androidx/media/issues/325 is implemented.")
    fun setNextMediaItem(mediaItem: MediaItem) {
        val currentIndex = currentMediaItems.indexOfFirstOrNull { it.mediaId == mediaItem.mediaId }
        if (currentIndex != null) {
            if (shuffleModeEnabled) {
                ensureItemPlaysNext(currentIndex)
            } else {
                moveMediaItem(currentIndex, nextMediaItemIndex)
            }
        } else {
            val newIndex = currentMediaItemIndex + 1
            addMediaItem(newIndex, mediaItem)
            ensureItemPlaysNext(newIndex)
        }
    }

    private fun ensureItemPlaysNext(itemIndex: Int) {
        val nextMediaItemIndex = nextMediaItemIndex
        if (itemIndex != nextMediaItemIndex && shuffleModeEnabled) {
            val shuffledIndices = shuffledMediaItemsIndices.toMutableList()
            val shuffledCurrentIndex = shuffledIndices.indexOf(itemIndex)
            val shuffledNewIndex = shuffledIndices.indexOf(nextMediaItemIndex)
            shuffledIndices.move(currentIndex = shuffledCurrentIndex, newIndex = shuffledNewIndex)
            exoPlayer.shuffleOrder = DefaultShuffleOrder(
                shuffledIndices.toIntArray(),
                Random.nextLong()
            )
        }
    }
}
