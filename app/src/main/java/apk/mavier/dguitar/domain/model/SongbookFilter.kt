package apk.mavier.dguitar.domain.model

import java.text.Normalizer

enum class SongbookFilterMode {
    ALL,
    FAVORITES,
    RECENT
}

/**
 * Filtering and ordering for the songbook list. Kept pure so the search and
 * the favorites/recent rules are covered by JVM tests.
 */
object SongbookFilter {

    fun apply(
        songs: List<Song>,
        query: String,
        mode: SongbookFilterMode
    ): List<Song> {
        val needle = normalize(query)
        val matches = songs
            .filter { mode != SongbookFilterMode.FAVORITES || it.favorite }
            .filter { needle.isEmpty() || matches(it, needle) }

        return when (mode) {
            SongbookFilterMode.ALL -> matches.sortedWith(
                compareByDescending<Song> { it.favorite }
                    .thenBy { normalize(it.title) }
            )

            SongbookFilterMode.FAVORITES -> matches.sortedBy { normalize(it.title) }

            SongbookFilterMode.RECENT -> matches
                .filter { it.lastOpenedAt > 0L }
                .sortedWith(
                    compareByDescending<Song> { it.lastOpenedAt }
                        .thenBy { normalize(it.title) }
                )
        }
    }

    private fun matches(song: Song, needle: String): Boolean =
        normalize(song.title).contains(needle) ||
            normalize(song.artist).contains(needle)

    private fun normalize(value: String): String {
        val decomposed = Normalizer.normalize(value, Normalizer.Form.NFD)
        return decomposed
            .replace(DIACRITICS, "")
            .trim()
            .lowercase()
    }

    private val DIACRITICS = Regex("\\p{M}+")
}
