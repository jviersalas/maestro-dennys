@file:OptIn(ExperimentalUnsignedTypes::class, kotlin.contracts.ExperimentalContracts::class)

package apk.mavier.dguitar

import alphaTab.midi.ControlChangeEvent
import alphaTab.midi.ControllerType
import alphaTab.midi.ProgramChangeEvent
import apk.mavier.dguitar.gp.GpInstrument
import apk.mavier.dguitar.gp.GpMidiBuilder
import apk.mavier.dguitar.gp.GpScoreParser
import apk.mavier.dguitar.gp.melodicChannel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GpMidiBuilderTest {

    private fun resource(name: String): ByteArray =
        javaClass.getResourceAsStream("/gp/$name")?.use { it.readBytes() }
            ?: error("Missing fixture $name")

    @Test
    fun melodicChannelSkipsPercussion() {
        assertEquals(0.0, melodicChannel(0), 0.0)
        assertEquals(8.0, melodicChannel(8), 0.0)
        assertEquals(10.0, melodicChannel(9), 0.0)
        assertEquals(15.0, melodicChannel(14), 0.0)
    }

    @Test
    fun buildAssignsProgramAndBankPerChannel() {
        val parsed = GpScoreParser.parseWithScore(resource("la_cucaracha.gp"))
        assertEquals(2, parsed.song.tracks.size)

        val instruments = listOf(
            GpInstrument("guitar:0", "Guitarra", "guitar", bank = 1, program = 0),
            GpInstrument("bass:0", "Bajo", "bass", bank = 2, program = 0)
        )
        val midi = GpMidiBuilder.build(parsed, instruments)

        val programChanges = ArrayList<ProgramChangeEvent>()
        val bankFine = HashMap<Double, Double>()
        for (event in midi.events) {
            when (event) {
                is ProgramChangeEvent -> programChanges.add(event)
                is ControlChangeEvent -> if (event.controller == ControllerType.BankSelectFine) {
                    bankFine[event.channel] = event.value
                }
            }
        }

        assertTrue("bank select fine for channel 0", bankFine.containsKey(0.0))
        assertTrue("bank select fine for channel 1", bankFine.containsKey(1.0))
        assertEquals(1.0, bankFine[0.0]!!, 0.0)
        assertEquals(2.0, bankFine[1.0]!!, 0.0)
        val programsByChannel = programChanges.groupBy { it.channel }
        assertEquals(0.0, programsByChannel[0.0]?.first()?.program ?: -1.0, 0.0)
        assertEquals(0.0, programsByChannel[1.0]?.first()?.program ?: -1.0, 0.0)
    }

    @Test
    fun buildRewritesInstrumentAutomationToSelectedProgram() {
        // stairway_to_heaven.gp carries instrument automations (programs 24, 26,
        // 29, 35, …) that would otherwise override our SF2 presets (0..8) and
        // silence every note. The builder must force every ProgramChange to the
        // selected instrument program.
        val parsed = GpScoreParser.parseWithScore(resource("stairway_to_heaven.gp"))
        val instruments = parsed.song.tracks.mapIndexed { index, _ ->
            GpInstrument("f:$index", "P", "font", bank = index + 1, program = 0)
        }
        val midi = GpMidiBuilder.build(parsed, instruments)

        val programs = ArrayList<Double>()
        for (event in midi.events) {
            if (event is ProgramChangeEvent) programs.add(event.program)
        }
        assertTrue("MIDI should contain program changes", programs.isNotEmpty())
        assertTrue("All programs must be the selected program 0, got $programs", programs.all { it == 0.0 })
    }

    @Test
    fun auditionMidiCarriesBankAndProgram() {
        val midi = GpMidiBuilder.auditionMidi(
            channel = 0.0,
            bank = 1,
            program = 0,
            key = 64,
            velocity = 100,
            lengthTicks = 960.0
        )

        val controls = ArrayList<ControlChangeEvent>()
        val programs = ArrayList<ProgramChangeEvent>()
        for (event in midi.events) {
            when (event) {
                is ControlChangeEvent -> controls.add(event)
                is ProgramChangeEvent -> programs.add(event)
            }
        }

        val coarse = controls.first { it.controller == ControllerType.BankSelectCoarse }
        val fine = controls.first { it.controller == ControllerType.BankSelectFine }
        assertEquals(0.0, coarse.value, 0.0)
        assertEquals(1.0, fine.value, 0.0)
        assertEquals(0.0, programs.single().program, 0.0)
    }
}
