package apk.mavier.dguitar.data.format

import apk.mavier.dguitar.domain.model.StrumDirection
import apk.mavier.dguitar.domain.model.StrumPattern
import apk.mavier.dguitar.domain.model.StrumPatterns
import apk.mavier.dguitar.domain.model.StrumStroke
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persists the user-created strumming patterns. Custom patterns live next to
 * the built-in catalog and are identified by the `custom-` prefix.
 */
object StrumPatternCodec {

    private const val MAX_PATTERNS = 60
    private const val MAX_STROKES = 32

    fun encode(patterns: List<StrumPattern>): String {
        val array = JSONArray()
        patterns
            .filter { StrumPatterns.isCustom(it) }
            .take(MAX_PATTERNS)
            .forEach { array.put(patternToJson(it)) }
        return array.toString()
    }

    fun decode(raw: String?): List<StrumPattern> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val result = mutableListOf<StrumPattern>()
        for (index in 0 until array.length()) {
            val objectValue = array.optJSONObject(index) ?: continue
            val pattern = runCatching {
                patternFromJson(objectValue)
            }.getOrNull() ?: continue
            if (result.none { it.id == pattern.id }) result.add(pattern)
            if (result.size >= MAX_PATTERNS) break
        }
        return result
    }

    private fun patternToJson(pattern: StrumPattern): JSONObject {
        val objectValue = JSONObject()
        objectValue.put("id", pattern.id)
        objectValue.put("name", pattern.name)
        objectValue.put("beats", pattern.beatsPerBar)
        objectValue.put("subdivisions", pattern.subdivisionsPerBeat)
        val strokes = JSONArray()
        pattern.strokes.forEach { stroke ->
            strokes.put(
                JSONObject()
                    .put("step", stroke.step)
                    .put("dir", stroke.direction.name)
                    .put("accent", stroke.accent)
            )
        }
        objectValue.put("strokes", strokes)
        return objectValue
    }

    private fun patternFromJson(objectValue: JSONObject): StrumPattern? {
        val id = objectValue.optString("id", "").trim()
        val name = objectValue.optString("name", "").trim()
        if (id.isEmpty() || !id.startsWith(StrumPatterns.CUSTOM_PREFIX)) return null
        if (name.isEmpty()) return null
        val beats = objectValue.optInt("beats", 0)
        val subdivisions = objectValue.optInt("subdivisions", 0)
        if (beats <= 0 || subdivisions <= 0) return null
        val strokesArray = objectValue.optJSONArray("strokes") ?: return null
        val strokes = mutableListOf<StrumStroke>()
        for (index in 0 until strokesArray.length().coerceAtMost(MAX_STROKES)) {
            val strokeObject = strokesArray.optJSONObject(index) ?: continue
            val direction = runCatching {
                StrumDirection.valueOf(strokeObject.optString("dir", ""))
            }.getOrNull() ?: continue
            if (direction == StrumDirection.REST) continue
            strokes.add(
                StrumStroke(
                    step = strokeObject.optInt("step", -1),
                    direction = direction,
                    accent = strokeObject.optBoolean("accent", false)
                )
            )
        }
        if (strokes.isEmpty()) return null
        return StrumPattern(
            id = id,
            name = name,
            beatsPerBar = beats,
            subdivisionsPerBeat = subdivisions,
            strokes = strokes
        )
    }
}
