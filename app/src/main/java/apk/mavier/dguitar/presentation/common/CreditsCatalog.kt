package apk.mavier.dguitar.presentation.common

/** A person with the role they played in the project and an optional social handle. */
data class CreditPerson(
    val name: String,
    val role: String,
    val handle: String? = null,
    val network: String? = null,
    val isFamily: Boolean = false
) {
    /** Ready-to-show social line, e.g. "Facebook · @victor.balestrini". */
    val socialLabel: String? = handle?.let { value ->
        if (network.isNullOrBlank()) "@$value" else "$network · @$value"
    }
}

/** A quote that inspires the project, with its attribution. */
data class CreditQuote(
    val text: String,
    val author: String
)

/**
 * Everything the credits dialog shows, independent of Android views so the
 * content can be verified with plain JVM tests.
 */
data class CreditsContent(
    val honoreeName: String,
    val honoreeDates: String,
    val honoreeBio: String,
    val dedication: String,
    val people: List<CreditPerson>,
    val quotes: List<CreditQuote>
) {
    val creators: List<CreditPerson> = people.filterNot { it.isFamily }
    val family: List<CreditPerson> = people.filter { it.isFamily }
}

/**
 * Single source of truth for the dedication and credits. The dialog only
 * renders this content, so editing names, roles or quotes happens in one place
 * and the regression test checks the same interface callers rely on.
 */
object CreditsCatalog {

    const val PRIVACY_POLICY_URL =
        "https://jviersalas.github.io/maestro-dennys/privacy.html"

    fun content(): CreditsContent = CreditsContent(
        honoreeName = "Dennys Ruiz",
        honoreeDates = "† 2026",
        honoreeBio = "Guitarrista y maestro de música de Mariara, Venezuela.",
        dedication = "Esta app nace como homenaje a su legado musical y a su manera de compartir la música.",
        people = listOf(
            CreditPerson(
                "Yetsi Laya",
                "Esposa de Dennys Ruiz",
                handle = "yetsi.laya.35",
                isFamily = true
            ),
            CreditPerson(
                "Liam David Ruiz López",
                "Hijo de Dennys Ruiz",
                isFamily = true
            ),
            CreditPerson(
                "Gael David Ruiz Laya",
                "Hijo de Dennys Ruiz",
                isFamily = true
            ),
            CreditPerson(
                "Javier Rodríguez",
                "Desarrollador",
                handle = "jviersalas"
            ),
            CreditPerson(
                "Víctor Balestrini",
                "Consejero de módulos y músico",
                handle = "victor.balestrini",
                network = "Facebook"
            )
        ),
        quotes = listOf(
            CreditQuote(
                text = "Cuando llegue mi momento, espero haber dejado un poco de alegría en el mundo a través de mi guitarra.",
                author = "B.B. King"
            )
        )
    )
}
