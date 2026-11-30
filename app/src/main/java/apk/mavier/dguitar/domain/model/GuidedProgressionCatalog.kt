package apk.mavier.dguitar.domain.model

/**
 * Extended guided-progression catalog grouped by style. Degrees are written in
 * the same Roman-numeral notation shown in the UI and are converted to
 * semitone offsets from the selected key.
 */
object GuidedProgressionCatalog {

    private val entries = listOf(
        // Rock (1–20)
        g("rock-1", "Rock clásico", "Rock", "I–IV–V", "Rock"),
        g("rock-2", "Rock de estadio", "Rock", "I–V–vi–IV", "Rock/pop"),
        g("rock-3", "Rock de los 50s", "Rock", "I–vi–IV–V", "Rock & roll"),
        g("rock-4", "Rock and roll 12 compases", "Rock", "I–I–I–I–IV–IV–I–I–V–IV–I–V", "Rock & roll"),
        g("rock-5", "Rock duro", "Rock", "i–bVII–bVI–bVII", "Hard rock"),
        g("rock-6", "Rock alternativo", "Rock", "i–bVI–bIII–bVII", "Rock alternativo"),
        g("rock-7", "Rock grunge", "Rock", "i–bVII–IV–i", "Grunge"),
        g("rock-8", "Rock sureño", "Rock", "I–bVII–IV", "Southern rock"),
        g("rock-9", "Rock punk", "Rock", "I–IV–V–V", "Punk"),
        g("rock-10", "Rock garaje", "Rock", "i–bVII–bVI–V", "Garage rock"),
        g("rock-11", "Rock épico", "Rock", "i–bVI–bIII–bVII–iv", "Rock épico"),
        g("rock-12", "Rock de carretera", "Rock", "I–V–IV–I", "Rock clásico"),
        g("rock-13", "Rock psicodélico", "Rock", "i–bII–i–bVII", "Psicodelia"),
        g("rock-14", "Rock instrumental", "Rock", "i–bIII–bVII–IV", "Rock instrumental"),
        g("rock-15", "Rock progresivo", "Rock", "i–bVI–bVII–i–iv–bVII", "Prog rock"),
        g("rock-16", "Rock andino", "Rock", "i–bVII–bVI–bVII", "Rock latino"),
        g("rock-17", "Rockabilly", "Rock", "I–I–IV–I–V–IV–I–V", "Rockabilly"),
        g("rock-18", "Rock fusión", "Rock", "i–IV–bVII–bIII", "Fusión"),
        g("rock-19", "Rock de arena", "Rock", "I–bVII–IV–I", "Arena rock"),
        g("rock-20", "Rock oscuro", "Rock", "i–bVI–iv–V", "Rock gótico"),

        // Pop (21–40)
        g("pop-21", "Pop estándar", "Pop", "I–V–vi–IV", "Pop"),
        g("pop-22", "Pop de los 90s", "Pop", "I–IV–vi–V", "Pop"),
        g("pop-23", "Pop balada", "Pop", "vi–IV–I–V", "Pop balada"),
        g("pop-24", "Pop pegadizo", "Pop", "I–vi–IV–V", "Pop"),
        g("pop-25", "Pop de radio", "Pop", "I–V–vi–iii–IV–I–IV–V", "Pop"),
        g("pop-26", "Pop emotivo", "Pop", "vi–V–IV–V", "Pop emotivo"),
        g("pop-27", "Pop de verano", "Pop", "I–IV–V–vi", "Pop"),
        g("pop-28", "Pop synth", "Pop", "i–bVI–bIII–bVII", "Synth-pop"),
        g("pop-29", "Pop dance", "Pop", "i–bVII–bVI–bVII", "Dance pop"),
        g("pop-30", "Pop latino", "Pop", "i–bVII–bVI–V", "Pop latino"),
        g("pop-31", "Pop acústico", "Pop", "I–iii–IV–V", "Pop acústico"),
        g("pop-32", "Pop indie", "Pop", "I–V–ii–IV", "Indie pop"),
        g("pop-33", "Pop rock", "Pop", "I–IV–V–vi", "Pop rock"),
        g("pop-34", "Pop juvenil", "Pop", "I–vi–iii–V", "Pop teen"),
        g("pop-35", "Pop balada poderosa", "Pop", "vi–IV–I–V–vi–IV–V", "Pop balada"),
        g("pop-36", "Pop funk", "Pop", "i–bVII–bVI–bVII", "Pop funk"),
        g("pop-37", "Pop electrónico", "Pop", "i–bVI–bVII–i", "Electropop"),
        g("pop-38", "Pop de autor", "Pop", "I–ii–IV–V", "Pop cantautor"),
        g("pop-39", "Pop navideño", "Pop", "I–vi–ii–V", "Pop navideño"),
        g("pop-40", "Pop retro", "Pop", "I–vi–IV–V", "Pop retro"),

        // Blues (41–55)
        g("blues-41", "Blues de 12 compases", "Blues", "I–I–I–I–IV–IV–I–I–V–IV–I–V", "Blues"),
        g("blues-42", "Blues rápido", "Blues", "I–IV–I–V–IV–I", "Blues shuffle"),
        g("blues-43", "Blues menor", "Blues", "i–iv–i–V", "Blues menor"),
        g("blues-44", "Blues lento", "Blues", "I–IV–I–V", "Slow blues"),
        g("blues-45", "Blues menor 12 compases", "Blues", "i–i–i–i–iv–iv–i–i–V–iv–i–V", "Blues menor"),
        g("blues-46", "Blues de 8 compases", "Blues", "I–I–IV–I–V–IV–I–V", "Blues 8 bars"),
        g("blues-47", "Blues de 16 compases", "Blues", "I–I–I–I–IV–IV–I–I–V–V–IV–IV–I–I–V–V", "Blues 16 bars"),
        g("blues-48", "Blues jazz", "Blues", "I–IV–I–V–IV–I–ii–V", "Jazz blues"),
        g("blues-49", "Blues funk", "Blues", "i–iv–i–bVII", "Blues funk"),
        g("blues-50", "Blues rock", "Blues", "I–IV–V–IV", "Blues rock"),
        g("blues-51", "Blues de costa", "Blues", "I–IV–I–V", "Blues"),
        g("blues-52", "Blues gospel", "Blues", "I–IV–I–V–IV–I–I–V", "Gospel blues"),
        g("blues-53", "Blues de Chicago", "Blues", "I–IV–I–V–IV–I–V", "Chicago blues"),
        g("blues-54", "Blues de delta", "Blues", "I–IV–I–V", "Delta blues"),
        g("blues-55", "Blues moderno", "Blues", "i–bVII–iv–V", "Blues moderno"),

        // Jazz (56–75)
        g("jazz-56", "II–V–I mayor", "Jazz", "ii–V–I", "Jazz"),
        g("jazz-57", "II–V–I menor", "Jazz", "iiø–V–i", "Jazz menor"),
        g("jazz-58", "Cadencia jazz", "Jazz", "ii–V–I–vi", "Jazz"),
        g("jazz-59", "Turnaround jazz", "Jazz", "I–vi–ii–V", "Jazz"),
        g("jazz-60", "Rhythm changes", "Jazz", "I–vi–ii–V–I–vi–ii–V", "Jazz"),
        g("jazz-61", "Bebop", "Jazz", "ii–V–I–VI–ii–V–I", "Bebop"),
        g("jazz-62", "Jazz blues", "Jazz", "I–IV–I–V–IV–I–ii–V", "Jazz blues"),
        g("jazz-63", "Balada jazz", "Jazz", "I–vi–ii–V", "Jazz balada"),
        g("jazz-64", "Jazz modal", "Jazz", "i–bVII–bVI–V", "Jazz modal"),
        g("jazz-65", "Jazz fusión", "Jazz", "i–iv–bVII–bIII", "Jazz fusión"),
        g("jazz-66", "Swing", "Jazz", "I–vi–ii–V", "Swing"),
        g("jazz-67", "Bossa nova", "Jazz", "I–vi–ii–V", "Bossa nova"),
        g("jazz-68", "Samba jazz", "Jazz", "i–bVII–bVI–V", "Samba jazz"),
        g("jazz-69", "Jazz latino", "Jazz", "ii–V–I–bVII", "Jazz latino"),
        g("jazz-70", "Jazz waltz", "Jazz", "I–vi–ii–V", "Jazz waltz"),
        g("jazz-71", "Jazz blues menor", "Jazz", "i–iv–i–V–iv–i–ii–V", "Jazz blues menor"),
        g("jazz-72", "Jazz de standards", "Jazz", "I–vi–ii–V–iii–vi–ii–V", "Standards"),
        g("jazz-73", "Jazz moderno", "Jazz", "ii–V–I–bVII", "Jazz moderno"),
        g("jazz-74", "Jazz cool", "Jazz", "I–iii–IV–V", "Cool jazz"),
        g("jazz-75", "Jazz hard bop", "Jazz", "ii–V–I–VI–ii–V", "Hard bop"),

        // Funk / Soul / R&B (76–90)
        g("funk-76", "Funk de un acorde", "Funk", "i–i–i–i", "Funk"),
        g("funk-77", "Funk clásico", "Funk", "i–bVII–i–bVII", "Funk"),
        g("funk-78", "Funk James Brown", "Funk", "i–i–bVII–i", "Funk"),
        g("funk-79", "Funk rock", "Funk", "i–bVII–bVI–bVII", "Funk rock"),
        g("funk-80", "Funk disco", "Funk", "i–bVII–bVI–V", "Disco funk"),
        g("funk-81", "Soul", "Funk", "I–vi–ii–V", "Soul"),
        g("funk-82", "Soul clásico", "Funk", "I–IV–I–V", "Soul"),
        g("funk-83", "Motown", "Funk", "I–vi–IV–V", "Motown"),
        g("funk-84", "R&B moderno", "Funk", "i–bVI–bIII–bVII", "R&B"),
        g("funk-85", "Neo-soul", "Funk", "i–bIII–bVII–iv", "Neo-soul"),
        g("funk-86", "Funk latino", "Funk", "i–bVII–bVI–V", "Funk latino"),
        g("funk-87", "Gospel", "Funk", "I–IV–I–V", "Gospel"),
        g("funk-88", "Gospel moderno", "Funk", "I–iii–IV–V", "Gospel moderno"),
        g("funk-89", "Funk blues", "Funk", "i–iv–i–bVII", "Funk blues"),
        g("funk-90", "Soul psicodélico", "Funk", "i–bVII–iv–V", "Soul psicodélico"),

        // Metal (91–105)
        g("metal-91", "Metal clásico", "Metal", "i–bVI–bVII–i", "Heavy metal"),
        g("metal-92", "Power chords", "Metal", "i–bVII–bVI–bVII", "Metal"),
        g("metal-93", "Metal épico", "Metal", "i–bVI–bIII–bVII", "Epic metal"),
        g("metal-94", "Thrash", "Metal", "i–bVII–bVI–V", "Thrash metal"),
        g("metal-95", "Death metal", "Metal", "i–bII–i–bVII", "Death metal"),
        g("metal-96", "Metal progresivo", "Metal", "i–bVI–bVII–iv–i", "Prog metal"),
        g("metal-97", "Metal sinfónico", "Metal", "i–bVI–bIII–V", "Symphonic metal"),
        g("metal-98", "Metalcore", "Metal", "i–bVII–bVI–V", "Metalcore"),
        g("metal-99", "Nu metal", "Metal", "i–bVII–bVI–i", "Nu metal"),
        g("metal-100", "Doom metal", "Metal", "i–bVI–iv–i", "Doom metal"),
        g("metal-101", "Power metal", "Metal", "i–bVII–bVI–V", "Power metal"),
        g("metal-102", "Black metal", "Metal", "i–bII–bVII–i", "Black metal"),
        g("metal-103", "Groove metal", "Metal", "i–i–bVII–i", "Groove metal"),
        g("metal-104", "Metal industrial", "Metal", "i–bII–bVII–bVI", "Industrial"),
        g("metal-105", "Stoner rock", "Metal", "i–bVII–iv–i", "Stoner rock"),

        // Flamenco / Latino / Folclore (106–120)
        g("latino-106", "Cadencia andaluza", "Latino", "i–VII–VI–V", "Flamenco"),
        g("latino-107", "Flamenco por bulerías", "Latino", "i–VII–VI–V", "Flamenco"),
        g("latino-108", "Rumba flamenca", "Latino", "i–VII–VI–V", "Rumba"),
        g("latino-109", "Sevillanas", "Latino", "I–IV–V", "Sevillanas"),
        g("latino-110", "Tango", "Latino", "i–iv–V–i", "Tango"),
        g("latino-111", "Milonga", "Latino", "i–iv–V–i", "Milonga"),
        g("latino-112", "Bolero", "Latino", "i–iv–V–i", "Bolero"),
        g("latino-113", "Cumbia", "Latino", "i–iv–V–i", "Cumbia"),
        g("latino-114", "Salsa", "Latino", "i–iv–V–i", "Salsa"),
        g("latino-115", "Bachata", "Latino", "i–bVII–bVI–V", "Bachata"),
        g("latino-116", "Reggaetón", "Latino", "i–bVII–bVI–V", "Reggaetón"),
        g("latino-117", "Vallenato", "Latino", "I–IV–V", "Vallenato"),
        g("latino-118", "Joropo", "Latino", "I–IV–V", "Joropo"),
        g("latino-119", "Música andina", "Latino", "i–bVII–bVI–bVII", "Andino"),
        g("latino-120", "Zamba", "Latino", "i–iv–V–i", "Zamba")
    )

    fun all(): List<GuidedProgression> = entries

    private fun g(
        id: String,
        name: String,
        category: String,
        degrees: String,
        style: String
    ): GuidedProgression = GuidedProgression(
        id = id,
        name = name,
        category = category,
        degrees = degrees,
        description = style,
        chords = parseChords(degrees, category, style),
        suggestedScale = suggestedScale(category, style, degrees)
    )

    private fun parseChords(
        degrees: String,
        category: String,
        style: String
    ): List<GuidedChord> = degrees
        .split('–', '-')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .map { chordFor(it, category, style) }

    private fun chordFor(
        token: String,
        category: String,
        style: String
    ): GuidedChord {
        var text = token
        val halfDiminished = text.endsWith("ø")
        if (halfDiminished) text = text.dropLast(1)
        val flat = text.startsWith("b")
        if (flat) text = text.drop(1)

        val baseOffset = when (text.uppercase()) {
            "I" -> 0
            "II" -> 2
            "III" -> 4
            "IV" -> 5
            "V" -> 7
            "VI" -> 9
            "VII" -> 11
            else -> 0
        }
        val offset = normalizePitchClass(if (flat) baseOffset - 1 else baseOffset)
        val lowercase = text.any { it.isLowerCase() }
        val jazz = category == "Jazz"
        val blues = category == "Blues" || style.contains("blues", ignoreCase = true)
        val upper = text.uppercase()

        val quality = when {
            halfDiminished -> Chords.HALF_DIMINISHED
            lowercase -> {
                if (jazz && upper in setOf("II", "III", "VI")) {
                    Chords.MINOR_7
                } else {
                    Chords.MINOR
                }
            }
            blues && upper in setOf("I", "IV", "V") -> Chords.DOMINANT_7
            jazz && upper == "I" -> Chords.MAJOR_7
            jazz && upper == "V" -> Chords.DOMINANT_7
            else -> Chords.MAJOR
        }
        return GuidedChord(offset, quality)
    }

    private fun suggestedScale(
        category: String,
        style: String,
        degrees: String
    ): ScaleMode {
        val minor = degrees.trimStart().startsWith("i")
        return when {
            category == "Latino" &&
                (style == "Flamenco" || style == "Rumba") -> Scales.PHRYGIAN_DOMINANT
            style.contains("blues", ignoreCase = true) -> Scales.BLUES_MINOR
            category == "Jazz" && minor -> Scales.HARMONIC_MINOR
            minor -> Scales.NATURAL_MINOR
            else -> Scales.MAJOR
        }
    }

    private fun normalizePitchClass(value: Int): Int = ((value % 12) + 12) % 12
}
