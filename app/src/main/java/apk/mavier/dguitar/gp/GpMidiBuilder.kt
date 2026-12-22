@file:OptIn(ExperimentalUnsignedTypes::class, kotlin.contracts.ExperimentalContracts::class)

package apk.mavier.dguitar.gp

import alphaTab.Settings
import alphaTab.midi.AlphaSynthMidiFileHandler
import alphaTab.midi.ControllerType
import alphaTab.midi.ControlChangeEvent
import alphaTab.midi.IMidiFileHandler
import alphaTab.midi.MidiFile
import alphaTab.midi.MidiFileGenerator
import alphaTab.midi.NoteOffEvent
import alphaTab.midi.NoteOnEvent
import alphaTab.midi.ProgramChangeEvent
import alphaTab.model.Track as AlphaTrack

/**
 * Maps a projected track index to a unique melodic MIDI channel, skipping the
 * percussion channel (9). Supports up to 15 melodic tracks; beyond that
 * channels are reused (extremely unlikely for stringed arrangements).
 */
internal fun melodicChannel(projectedIndex: Int): Double = when {
    projectedIndex < 9 -> projectedIndex.toDouble()
    projectedIndex < 15 -> (projectedIndex + 1).toDouble()
    else -> {
        val wrapped = projectedIndex % 15
        if (wrapped < 9) wrapped.toDouble() else (wrapped + 1).toDouble()
    }
}

/**
 * Builds the alphaTab MIDI used for playback. Each projected track is assigned
 * its own channel and its selected instrument `(bank, program)`; non-projected
 * tracks (percussion, non-stringed) are dropped by [GpProjectionHandler].
 */
internal object GpMidiBuilder {

    fun build(parsed: GpParseResult, instruments: List<GpInstrument>): MidiFile {
        val score = parsed.score
        val projected = parsed.projectedTrackIndexes
        val byIndex = HashMap<Double, AlphaTrack>()
        for (track in score.tracks) byIndex[track.index] = track

        val instrumentByTrack = HashMap<Double, GpInstrument>()
        for (projectedIndex in projected.indices) {
            val alphaIndex = projected[projectedIndex]
            val track = byIndex[alphaIndex] ?: continue
            val instrument = instruments.getOrNull(projectedIndex) ?: continue
            val channel = melodicChannel(projectedIndex)
            track.playbackInfo.primaryChannel = channel
            track.playbackInfo.secondaryChannel = channel
            track.playbackInfo.program = instrument.program.toDouble()
            track.playbackInfo.bank = instrument.bank.toDouble()
            instrumentByTrack[alphaIndex] = instrument
        }

        val projectedSet = projected.toHashSet()
        for (track in score.tracks) {
            if (track.index !in projectedSet) {
                track.playbackInfo.primaryChannel = PERCUSSION_CHANNEL
                track.playbackInfo.secondaryChannel = PERCUSSION_CHANNEL
            }
        }

        val midi = MidiFile()
        val delegate = AlphaSynthMidiFileHandler(midi, false)
        val handler = GpProjectionHandler(delegate, projectedSet, instrumentByTrack)
        val generator = MidiFileGenerator(score, Settings(), handler)
        generator.generate()
        return midi
    }

    /**
     * Builds a single-note MIDI for note/fret audition on a track's channel
     * with the selected instrument. It carries its own bank/program so it is
     * independent of the current channel state.
     */
    fun auditionMidi(
        channel: Double,
        bank: Int,
        program: Int,
        key: Int,
        velocity: Int,
        lengthTicks: Double
    ): MidiFile {
        val midi = MidiFile()
        val msb = (bank ushr 7) and 0x7F
        val lsb = bank and 0x7F
        midi.addEvent(ControlChangeEvent(0.0, 0.0, channel, ControllerType.BankSelectCoarse, msb.toDouble()))
        midi.addEvent(ControlChangeEvent(0.0, 0.0, channel, ControllerType.BankSelectFine, lsb.toDouble()))
        midi.addEvent(ProgramChangeEvent(0.0, 0.0, channel, program.toDouble()))
        midi.addEvent(NoteOnEvent(0.0, 0.0, channel, key.toDouble(), velocity.toDouble()))
        midi.addEvent(NoteOffEvent(0.0, lengthTicks, channel, key.toDouble(), 0.0))
        return midi
    }

    private const val PERCUSSION_CHANNEL = 9.0
}

/**
 * Delegating handler that forwards only the projected (stringed, non-percussion)
 * tracks to the real handler. Track-less events (tempo, time signature, tick
 * shift) and the end-of-track marker are always forwarded so the MIDI keeps its
 * tempo map and true end tick.
 */
internal class GpProjectionHandler(
    private val delegate: IMidiFileHandler,
    private val projected: Set<Double>,
    private val instrumentByTrack: Map<Double, GpInstrument>
) : IMidiFileHandler {

    override fun addTimeSignature(tick: Double, timeSignatureNumerator: Double, timeSignatureDenominator: Double) {
        delegate.addTimeSignature(tick, timeSignatureNumerator, timeSignatureDenominator)
    }

    override fun addTempo(tick: Double, tempo: Double) {
        delegate.addTempo(tick, tempo)
    }

    override fun addTickShift(tickShift: Double) {
        delegate.addTickShift(tickShift)
    }

    override fun addRest(track: Double, tick: Double, channel: Double) {
        if (track in projected) delegate.addRest(track, tick, channel)
    }

    override fun addNote(
        track: Double,
        start: Double,
        length: Double,
        key: Double,
        velocity: Double,
        channel: Double
    ) {
        if (track in projected) delegate.addNote(track, start, length, key, velocity, channel)
    }

    override fun addControlChange(
        track: Double,
        tick: Double,
        channel: Double,
        controller: ControllerType,
        value: Double
    ) {
        if (track !in projected) return
        val rewritten = when (controller) {
            ControllerType.BankSelectCoarse ->
                (((instrumentByTrack[track]?.bank ?: 0) ushr 7) and 0x7F).toDouble()
            ControllerType.BankSelectFine ->
                ((instrumentByTrack[track]?.bank ?: 0) and 0x7F).toDouble()
            else -> value
        }
        delegate.addControlChange(track, tick, channel, controller, rewritten)
    }

    override fun addProgramChange(track: Double, tick: Double, channel: Double, program: Double) {
        if (track !in projected) return
        val rewritten = instrumentByTrack[track]?.program?.toDouble() ?: program
        delegate.addProgramChange(track, tick, channel, rewritten)
    }

    override fun addBend(track: Double, tick: Double, channel: Double, value: Double) {
        if (track in projected) delegate.addBend(track, tick, channel, value)
    }

    override fun addNoteBend(track: Double, tick: Double, channel: Double, key: Double, value: Double) {
        if (track in projected) delegate.addNoteBend(track, tick, channel, key, value)
    }

    override fun finishTrack(track: Double, tick: Double) {
        delegate.finishTrack(track, tick)
    }
}
