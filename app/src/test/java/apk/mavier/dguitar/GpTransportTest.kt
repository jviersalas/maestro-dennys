package apk.mavier.dguitar

import apk.mavier.dguitar.gp.GpAudioSink
import apk.mavier.dguitar.gp.GpBar
import apk.mavier.dguitar.gp.GpNote
import apk.mavier.dguitar.gp.GpPlaybackStatus
import apk.mavier.dguitar.gp.GpSong
import apk.mavier.dguitar.gp.GpTechnique
import apk.mavier.dguitar.gp.GpTrack
import apk.mavier.dguitar.gp.GpTransport
import apk.mavier.dguitar.presentation.common.Scheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GpTransportTest {

    private class FakeScheduler : Scheduler {

        private data class Task(val at: Long, val id: Long, val action: () -> Unit)

        var now = 0L
            private set
        private val tasks = mutableListOf<Task>()
        private val cancelled = mutableSetOf<Long>()
        private var nextId = 0L

        override fun postDelayed(delayMs: Long, action: () -> Unit): Scheduler.Cancellable {
            val id = nextId++
            tasks.add(Task(now + delayMs, id, action))
            return object : Scheduler.Cancellable {
                override fun cancel() {
                    cancelled.add(id)
                }
            }
        }

        fun advanceBy(deltaMs: Long) {
            val target = now + deltaMs
            while (true) {
                val next = tasks
                    .filter { it.id !in cancelled && it.at <= target }
                    .minByOrNull { it.at } ?: break
                tasks.remove(next)
                now = next.at
                next.action()
            }
            now = target
        }
    }

    private class RecordingSink(private val clock: () -> Long) : GpAudioSink {
        data class Pluck(
            val timeMs: Long,
            val stringIndex: Int,
            val midi: Int,
            val bass: Boolean = false
        )

        val plucks = mutableListOf<Pluck>()
        var silences = 0

        override fun pluck(stringIndex: Int, midi: Int, bass: Boolean) {
            plucks.add(Pluck(clock(), stringIndex, midi, bass))
        }

        override fun silence() {
            silences++
        }
    }

    private fun note(id: Long, track: Int, string: Int, fret: Int, start: Long, end: Long): GpNote =
        GpNote(
            id = id,
            trackIndex = track,
            barIndex = (start / 1000L).toInt(),
            beatIndex = 0,
            stringIndex = string,
            fret = fret,
            midi = 60 + fret,
            startMs = start,
            endMs = end,
            techniques = setOf(GpTechnique.NORMAL),
            technique = GpTechnique.NORMAL
        )

    private fun song(): GpSong = GpSong(
        title = "Transport",
        artist = "",
        album = "",
        tempo = 120,
        bars = listOf(
            GpBar(0, 1, 0, 1000, 4, 4),
            GpBar(1, 2, 1000, 2000, 4, 4)
        ),
        tracks = listOf(
            GpTrack(
                index = 0,
                name = "Guitar",
                tuning = listOf(64, 59, 55, 50, 45, 40),
                tuningName = "Standard",
                capo = 0,
                notes = listOf(
                    note(1, 0, 0, 0, 0, 500),
                    note(2, 0, 1, 2, 0, 500),
                    note(3, 0, 2, 2, 500, 1000),
                    note(4, 0, 3, 0, 1000, 1800)
                ),
                maxFret = 2
            ),
            GpTrack(
                index = 1,
                name = "Bass",
                tuning = listOf(43, 38, 33, 28),
                tuningName = "Bass",
                capo = 0,
                notes = listOf(note(5, 1, 0, 3, 0, 1200)),
                maxFret = 3
            )
        ),
        durationMs = 2000
    )

    private fun setup(tickMs: Long = 100): Triple<FakeScheduler, RecordingSink, GpTransport> {
        val scheduler = FakeScheduler()
        val sink = RecordingSink { scheduler.now }
        val transport = GpTransport(
            song = song(),
            sink = sink,
            scheduler = scheduler,
            clock = { scheduler.now },
            tickIntervalMs = tickMs
        )
        return Triple(scheduler, sink, transport)
    }

    @Test
    fun playsChordNotesFromEveryTrackTogetherAndFinishesAtTheEnd() {
        val (scheduler, sink, transport) = setup()
        assertEquals(GpPlaybackStatus.IDLE, transport.state.value.status)

        transport.play()

        assertEquals(GpPlaybackStatus.PLAYING, transport.state.value.status)
        assertEquals(
            listOf(
                RecordingSink.Pluck(0, 0, 60),
                RecordingSink.Pluck(0, 1, 62),
                RecordingSink.Pluck(0, 0, 63, bass = true)
            ),
            sink.plucks
        )
        assertEquals(setOf(1L, 2L), transport.activeNoteIds.value)

        scheduler.advanceBy(500)
        assertEquals(500L, transport.playheadMs.value)
        assertEquals(4, sink.plucks.size)
        assertEquals(RecordingSink.Pluck(500, 2, 62), sink.plucks.last())
        assertEquals(setOf(3L), transport.activeNoteIds.value)

        scheduler.advanceBy(500)
        assertEquals(1000L, transport.playheadMs.value)
        assertEquals(RecordingSink.Pluck(1000, 3, 60), sink.plucks.last())
        assertEquals(setOf(4L), transport.activeNoteIds.value)

        scheduler.advanceBy(1000)
        assertEquals(GpPlaybackStatus.FINISHED, transport.state.value.status)
        assertEquals(2000L, transport.playheadMs.value)
        assertEquals(1, sink.silences)
        assertEquals(5, sink.plucks.size)

        // Pressing play again restarts from the beginning.
        transport.play()
        assertEquals(0L, transport.playheadMs.value)
        assertEquals(GpPlaybackStatus.PLAYING, transport.state.value.status)
        assertEquals(8, sink.plucks.size)
    }

    @Test
    fun pauseKeepsPositionAndResumeDoesNotRepeatPlayedNotes() {
        val (scheduler, sink, transport) = setup()
        transport.play()
        scheduler.advanceBy(200)

        transport.pause()

        assertEquals(GpPlaybackStatus.PAUSED, transport.state.value.status)
        assertEquals(200L, transport.playheadMs.value)
        assertEquals(200L, transport.positionNow())
        assertEquals(1, sink.silences)
        assertEquals(3, sink.plucks.size)

        scheduler.advanceBy(300)
        assertEquals(200L, transport.playheadMs.value)

        transport.play()
        assertEquals(3, sink.plucks.size)
        scheduler.advanceBy(300)
        assertEquals(500L, transport.playheadMs.value)
        assertEquals(4, sink.plucks.size)
        assertEquals(2, sink.plucks.last().stringIndex)
        assertEquals(62, sink.plucks.last().midi)
    }

    @Test
    fun seekAndBarNavigationUpdatePlayheadAndActiveNotes() {
        val (_, _, transport) = setup()

        transport.seekTo(1200)
        assertEquals(1200L, transport.playheadMs.value)
        assertEquals(GpPlaybackStatus.PAUSED, transport.state.value.status)
        assertEquals(setOf(4L), transport.activeNoteIds.value)

        transport.skipToPreviousBar()
        assertEquals(1000L, transport.playheadMs.value)

        transport.skipToNextBar()
        assertEquals(1000L, transport.playheadMs.value)

        transport.seekToBar(0)
        assertEquals(0L, transport.playheadMs.value)
        assertEquals(GpPlaybackStatus.PAUSED, transport.state.value.status)
        assertEquals(setOf(1L, 2L), transport.activeNoteIds.value)

        transport.skipToNextBar()
        assertEquals(1000L, transport.playheadMs.value)

        transport.skipToPreviousBar()
        assertEquals(0L, transport.playheadMs.value)

        transport.seekTo(-100)
        assertEquals(0L, transport.playheadMs.value)
        transport.seekTo(999_999)
        assertEquals(2000L, transport.playheadMs.value)
        assertEquals(GpPlaybackStatus.FINISHED, transport.state.value.status)
    }

    @Test
    fun speedScalesPlayheadAdvance() {
        val (scheduler, sink, transport) = setup()
        transport.play()
        transport.setSpeed(2f)

        assertEquals(2f, transport.state.value.speed)
        scheduler.advanceBy(300)
        assertEquals(600L, transport.playheadMs.value)
        assertEquals(4, sink.plucks.size)

        transport.setSpeed(0.5f)
        scheduler.advanceBy(200)
        assertEquals(700L, transport.playheadMs.value)
        transport.setSpeed(100f)
        assertEquals(2f, transport.state.value.speed)
        transport.setSpeed(0.01f)
        assertEquals(0.25f, transport.state.value.speed)
    }

    @Test
    fun selectingTrackChangesTheVisibleTrackWhileAllTracksKeepPlaying() {
        val (scheduler, sink, transport) = setup()
        transport.play()
        scheduler.advanceBy(100)
        sink.plucks.clear()
        sink.silences = 0

        transport.selectTrack(1)

        assertEquals(1, transport.state.value.trackIndex)
        assertEquals(GpPlaybackStatus.PLAYING, transport.state.value.status)
        assertEquals(100L, transport.playheadMs.value)
        assertEquals("Bass", transport.currentTrack?.name)
        assertEquals(0, sink.silences)
        assertTrue(sink.plucks.isEmpty())
        assertEquals(setOf(5L), transport.activeNoteIds.value)

        scheduler.advanceBy(400)
        assertEquals(500L, transport.playheadMs.value)
        assertEquals(listOf(RecordingSink.Pluck(500, 2, 62)), sink.plucks)

        scheduler.advanceBy(500)
        assertEquals(1000L, transport.playheadMs.value)
        assertEquals(RecordingSink.Pluck(1000, 3, 60), sink.plucks.last())
        assertEquals(setOf(5L), transport.activeNoteIds.value)

        scheduler.advanceBy(200)
        assertEquals(1200L, transport.playheadMs.value)
        // The bass note has ended; active ids follow the visible bass track.
        assertTrue(transport.activeNoteIds.value.isEmpty())

        scheduler.advanceBy(800)
        assertEquals(GpPlaybackStatus.FINISHED, transport.state.value.status)
    }

    @Test
    fun releaseStopsClockWithoutFurtherCallbacks() {
        val (scheduler, sink, transport) = setup()
        transport.play()
        transport.release()
        scheduler.advanceBy(1000)

        assertEquals(0L, transport.playheadMs.value)
        assertTrue(sink.silences >= 1)
        assertEquals(3, sink.plucks.size)
        assertEquals(GpPlaybackStatus.IDLE, transport.state.value.status)
    }
}
