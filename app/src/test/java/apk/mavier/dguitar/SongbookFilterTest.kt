package apk.mavier.dguitar

import apk.mavier.dguitar.domain.model.Chords
import apk.mavier.dguitar.domain.model.Song
import apk.mavier.dguitar.domain.model.SongBar
import apk.mavier.dguitar.domain.model.SongChord
import apk.mavier.dguitar.domain.model.SongPart
import apk.mavier.dguitar.domain.model.SongbookFilter
import apk.mavier.dguitar.domain.model.SongbookFilterMode
import org.junit.Assert.assertEquals
import org.junit.Test

class SongbookFilterTest {

    private fun song(
        id: String,
        title: String,
        artist: String = "",
        favorite: Boolean = false,
        lastOpenedAt: Long = 0L
    ) = Song(
        id = id,
        title = title,
        artist = artist,
        favorite = favorite,
        lastOpenedAt = lastOpenedAt,
        parts = listOf(
            SongPart(
                name = "Verso",
                bars = listOf(SongBar(listOf(SongChord(0, Chords.MAJOR))))
            )
        )
    )

    @Test
    fun favoritesGoFirstInTheAllFilter() {
        val songs = listOf(
            song("a", "Alma"),
            song("b", "Bolero", favorite = true),
            song("c", "Cielo")
        )

        val result = SongbookFilter.apply(songs, "", SongbookFilterMode.ALL)

        assertEquals(listOf("Bolero", "Alma", "Cielo"), result.map { it.title })
    }

    @Test
    fun searchMatchesTitleAndArtistIgnoringCaseAndAccents() {
        val songs = listOf(
            song("a", "Canción de cuna", artist = "Dennys"),
            song("b", "Otra", artist = "Mariara")
        )

        assertEquals(
            listOf("Canción de cuna"),
            SongbookFilter.apply(songs, "cancion", SongbookFilterMode.ALL)
                .map { it.title }
        )
        assertEquals(
            listOf("Otra"),
            SongbookFilter.apply(songs, "MARIARA", SongbookFilterMode.ALL)
                .map { it.title }
        )
    }

    @Test
    fun favoritesFilterOnlyKeepsMarkedSongs() {
        val songs = listOf(
            song("a", "Alma"),
            song("b", "Bolero", favorite = true)
        )

        val result = SongbookFilter.apply(
            songs,
            "",
            SongbookFilterMode.FAVORITES
        )

        assertEquals(listOf("Bolero"), result.map { it.title })
    }

    @Test
    fun recentFilterOrdersByLastOpenedAndHidesNeverOpened() {
        val songs = listOf(
            song("a", "Alma", lastOpenedAt = 10),
            song("b", "Bolero", lastOpenedAt = 30),
            song("c", "Cielo"),
            song("d", "Duna", lastOpenedAt = 20)
        )

        val result = SongbookFilter.apply(songs, "", SongbookFilterMode.RECENT)

        assertEquals(listOf("Bolero", "Duna", "Alma"), result.map { it.title })
    }

    @Test
    fun queryCombinesWithTheSelectedFilter() {
        val songs = listOf(
            song("a", "Alma", favorite = true),
            song("b", "Alma mía"),
            song("c", "Bolero", favorite = true)
        )

        val result = SongbookFilter.apply(
            songs,
            "alma",
            SongbookFilterMode.FAVORITES
        )

        assertEquals(listOf("Alma"), result.map { it.title })
    }
}
