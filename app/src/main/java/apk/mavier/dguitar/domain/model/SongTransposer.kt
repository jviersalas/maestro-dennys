package apk.mavier.dguitar.domain.model

/**
 * Non-destructive transposition for the songbook. Songs keep the chords the
 * user typed; capo and transpose are applied only when drawing or sounding.
 *
 * - [display] moves the written chord with the song transpose.
 * - [sounding] moves the pitch with both transpose and capo.
 */
object SongTransposer {

    fun transpose(chord: SongChord, semitones: Int): SongChord {
        val shift = normalize(semitones)
        if (shift == 0) return chord
        return chord.copy(
            rootPc = normalize(chord.rootPc + shift),
            bassPc = chord.bassPc?.let { normalize(it + shift) }
        )
    }

    fun display(chord: SongChord, song: Song): SongChord =
        transpose(chord, song.transpose)

    fun sounding(chord: SongChord, song: Song): SongChord =
        transpose(chord, song.transpose + song.capo)

    fun normalize(value: Int): Int = ((value % 12) + 12) % 12
}
