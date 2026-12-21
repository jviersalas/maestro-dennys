package apk.mavier.dguitar.presentation.gp

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import apk.mavier.dguitar.R
import apk.mavier.dguitar.domain.model.Pitch
import apk.mavier.dguitar.gp.GpBar
import apk.mavier.dguitar.gp.GpNote
import apk.mavier.dguitar.gp.GpSong
import apk.mavier.dguitar.gp.GpTabNotationLayout
import apk.mavier.dguitar.gp.GpTabWindow
import apk.mavier.dguitar.gp.GpTechnique
import apk.mavier.dguitar.gp.GpTrack
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Compact bottom tablature strip: two consecutive bars side by side with one
 * horizontal line per string. The current bar and sounding notes are
 * highlighted, the window advances with playback, and notes/bars can be
 * touched to seek.
 */
class GpTabStripView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onNoteTap: ((GpNote) -> Unit)? = null
    var onSeekRequested: ((Long) -> Unit)? = null

    private data class BarColumn(val bar: GpBar, val left: Float, val right: Float)
    private data class NoteHit(
        val note: GpNote,
        val x: Float,
        val y: Float,
        val halfWidth: Float,
        val halfHeight: Float
    )

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val roundRect = RectF()

    private var song: GpSong? = null
    private var trackIndex = 0
    private var track: GpTrack? = null
    private var notesByBar: Map<Int, List<GpNote>> = emptyMap()

    private var windowBars: List<GpBar> = emptyList()
    private var windowStart = Int.MIN_VALUE
    private var currentBarIndex = -1
    private var positionMs = 0L
    private var durationMs = 0L
    private var playing = false

    private var drawnColumns: List<BarColumn> = emptyList()
    private val noteHits = ArrayList<NoteHit>()

    private var downX = 0f
    private var downY = 0f
    private var pendingNote: GpNote? = null
    private var draggingColumn: BarColumn? = null
    private var scrubbing = false
    private var scrubTargetMs = -1L

    init {
        isClickable = true
        isFocusable = true
        contentDescription = context.getString(R.string.gp_tab_description)
    }

    fun setSong(newSong: GpSong, newTrackIndex: Int) {
        song = newSong
        durationMs = newSong.durationMs
        positionMs = 0L
        windowStart = Int.MIN_VALUE
        currentBarIndex = -1
        selectTrack(newTrackIndex)
    }

    fun setTrackIndex(index: Int) {
        if (song == null) return
        selectTrack(index)
    }

    private fun selectTrack(index: Int) {
        val currentSong = song ?: return
        trackIndex = index.coerceIn(0, max(0, currentSong.tracks.size - 1))
        track = currentSong.tracks.getOrNull(trackIndex)
        notesByBar = track?.notes?.groupBy { it.barIndex }.orEmpty()
        windowStart = Int.MIN_VALUE
        currentBarIndex = barIndexAt(positionMs)
        refreshWindow()
        invalidate()
    }

    fun setPlaybackPosition(position: Long) {
        positionMs = position.coerceIn(0L, max(0L, durationMs))
        currentBarIndex = barIndexAt(positionMs)
        if (!scrubbing) refreshWindow()
        invalidate()
    }

    fun setPlaying(isPlaying: Boolean) {
        playing = isPlaying
        invalidate()
    }

    private fun barIndexAt(timeMs: Long): Int {
        val currentSong = song ?: return -1
        val bars = currentSong.bars
        if (bars.isEmpty()) return -1
        return currentSong.barIndexAt(timeMs).coerceIn(0, bars.lastIndex)
    }

    private fun refreshWindow() {
        val currentSong = song
        val bars = currentSong?.bars
        if (currentSong == null || bars.isNullOrEmpty() || currentBarIndex < 0) {
            windowBars = emptyList()
            windowStart = Int.MIN_VALUE
            return
        }
        val indices = GpTabWindow.barsForWindow(bars.size, currentBarIndex, 2)
        val start = indices.firstOrNull() ?: -1
        if (start == windowStart && windowBars.isNotEmpty()) return
        windowStart = start
        windowBars = indices.mapNotNull { bars.getOrNull(it) }
    }

    // ---------------------------------------------------------------------
    // Drawing
    // ---------------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(PANEL_BACKGROUND)
        noteHits.clear()
        drawnColumns = emptyList()

        val currentTrack = track
        if (song == null || currentTrack == null || windowBars.isEmpty()) {
            drawEmptyState(canvas)
            return
        }
        if (width <= 0 || height <= 0) return

        val strings = currentTrack.tuning
        val stringCount = strings.size.coerceAtLeast(1)
        val leftGutter = dp(34f)
        val rightMargin = dp(12f)
        val topPadding = dp(22f)
        val bottomPadding = dp(12f)
        val staffLeft = leftGutter
        val staffRight = (width - rightMargin).coerceAtLeast(staffLeft + dp(40f))
        val staffTop = topPadding + dp(10f)
        val staffBottom = (height - bottomPadding).coerceAtLeast(staffTop + dp(20f))
        val lineGap = if (stringCount > 1) {
            (staffBottom - staffTop) / (stringCount - 1)
        } else {
            staffBottom - staffTop
        }
        val stringYs = FloatArray(stringCount) { index ->
            if (stringCount == 1) {
                (staffTop + staffBottom) * 0.5f
            } else {
                staffTop + lineGap * index
            }
        }

        // Open-string names on the left, matching the order of the lines.
        val activeByString = HashMap<Int, Int>()
        for (note in song?.activeNotes(trackIndex, positionMs).orEmpty()) {
            activeByString[note.stringIndex] = GpTechniquePalette.color(note.technique)
        }
        labelPaint.textSize = min(dp(13f), max(dp(8.5f), lineGap * 0.58f))
        val labelMetrics = labelPaint.fontMetrics
        val labelOffset = -(labelMetrics.ascent + labelMetrics.descent) * 0.5f
        for (index in 0 until stringCount) {
            val midi = strings[index]
            val name = Pitch.name(Pitch.pitchClass(midi), useFlats = false)
            labelPaint.color = activeByString[index] ?: TEXT_SECONDARY
            canvas.drawText(name, leftGutter * 0.5f, stringYs[index] + labelOffset, labelPaint)
        }

        // String lines.
        linePaint.strokeWidth = dp(1f)
        linePaint.color = STAFF_LINE
        for (index in 0 until stringCount) {
            canvas.drawLine(staffLeft, stringYs[index], staffRight, stringYs[index], linePaint)
        }

        // Bar columns.
        val barCount = windowBars.size.coerceAtLeast(1)
        val barGap = dp(10f)
        val totalWidth = (staffRight - staffLeft).coerceAtLeast(1f)
        val barWidth = ((totalWidth - barGap * (barCount - 1)) / barCount).coerceAtLeast(1f)
        val columns = ArrayList<BarColumn>(barCount)
        for ((slot, bar) in windowBars.withIndex()) {
            val left = staffLeft + slot * (barWidth + barGap)
            val right = left + barWidth
            val column = BarColumn(bar, left, right)
            columns.add(column)
            val isCurrent = bar.index == currentBarIndex
            if (isCurrent) {
                roundRect.set(left, dp(3f), right, height - dp(3f))
                fillPaint.color = CURRENT_BAR_BACKGROUND
                canvas.drawRoundRect(roundRect, dp(10f), dp(10f), fillPaint)
            }
            numberPaint.textSize = dp(10f)
            numberPaint.color = if (isCurrent) ACCENT else TEXT_MUTED
            val numberBaseline = (dp(3f) + dp(14f)).coerceAtMost(height - dp(4f))
            canvas.drawText(bar.number.toString(), left + dp(8f), numberBaseline, numberPaint)
            drawBarNotes(
                canvas = canvas,
                bar = bar,
                left = left,
                right = right,
                stringYs = stringYs,
                lineGap = lineGap,
                barWidth = barWidth
            )
        }
        drawnColumns = columns

        // Bar lines at the start, between bars and at the end.
        val barLineTop = (staffTop - dp(6f)).coerceAtLeast(0f)
        val barLineBottom = (staffBottom + dp(6f)).coerceAtMost(height.toFloat())
        linePaint.strokeWidth = dp(1.2f)
        linePaint.color = BAR_LINE
        for (slot in 0..columns.size) {
            val x = when (slot) {
                0 -> columns.first().left
                columns.size -> columns.last().right
                else -> (columns[slot - 1].right + columns[slot].left) * 0.5f
            }
            canvas.drawLine(x, barLineTop, x, barLineBottom, linePaint)
        }

        // Playhead inside the current bar, aligned with the note column range.
        val currentColumn = columns.firstOrNull { it.bar.index == currentBarIndex }
        if (currentColumn != null && currentColumn.bar.endMs > currentColumn.bar.startMs) {
            val innerPadding = min(dp(15f), (currentColumn.right - currentColumn.left) * 0.16f)
            val noteLeft = currentColumn.left + innerPadding
            val noteRight = currentColumn.right - innerPadding
            val fraction = ((positionMs - currentColumn.bar.startMs).toFloat() /
                (currentColumn.bar.endMs - currentColumn.bar.startMs)).coerceIn(0f, 1f)
            val playheadX = noteLeft + (noteRight - noteLeft) * fraction
            linePaint.strokeWidth = dp(1.6f)
            linePaint.color = PLAYHEAD
            canvas.drawLine(playheadX, barLineTop, playheadX, barLineBottom, linePaint)
        }
    }

    private fun drawBarNotes(
        canvas: Canvas,
        bar: GpBar,
        left: Float,
        right: Float,
        stringYs: FloatArray,
        lineGap: Float,
        barWidth: Float
    ) {
        val notes = notesByBar[bar.index].orEmpty()
        if (notes.isEmpty()) return
        val onsetColumns = GpTabNotationLayout.columns(notes)
        val innerPadding = min(dp(15f), barWidth * 0.16f)
        val noteLeft = left + innerPadding
        val noteRight = right - innerPadding
        val xs = GpTabNotationLayout.xPositions(
            bar = bar,
            startTimesMs = onsetColumns.map { it.startMs },
            left = noteLeft,
            right = noteRight,
            minGap = dp(23f)
        )

        val baseSize = min(dp(15f), max(dp(10f), lineGap * 0.62f))
        val densitySize = if (onsetColumns.size > 1) {
            min(baseSize, (noteRight - noteLeft) / (onsetColumns.size - 1) * 0.95f)
        } else {
            baseSize
        }
        val noteTextSize = densitySize.coerceAtLeast(dp(8.5f))
        textPaint.textSize = noteTextSize
        val metrics = textPaint.fontMetrics
        val baselineOffset = -(metrics.ascent + metrics.descent) * 0.5f
        val inCurrentBar = bar.index == currentBarIndex

        for (columnIndex in onsetColumns.indices) {
            val column = onsetColumns[columnIndex]
            val x = xs[columnIndex]
            for (note in column.notes) {
                val y = stringYs.getOrNull(note.stringIndex) ?: continue
                val label = note.fret.toString()
                val active = positionMs >= note.startMs && positionMs < note.endMs
                val techniqueColor = GpTechniquePalette.color(note.technique)
                val textWidth = textPaint.measureText(label)
                if (active) {
                    val pillHalfWidth = max(textWidth * 0.5f + dp(4f), noteTextSize * 0.62f)
                    val pillHalfHeight = max(noteTextSize * 0.62f, dp(8f))
                    fillPaint.color = withAlpha(techniqueColor, 68)
                    roundRect.set(
                        x - pillHalfWidth - dp(2f),
                        y - pillHalfHeight - dp(2f),
                        x + pillHalfWidth + dp(2f),
                        y + pillHalfHeight + dp(2f)
                    )
                    canvas.drawRoundRect(
                        roundRect,
                        pillHalfHeight + dp(2f),
                        pillHalfHeight + dp(2f),
                        fillPaint
                    )
                    fillPaint.color = techniqueColor
                    roundRect.set(
                        x - pillHalfWidth,
                        y - pillHalfHeight,
                        x + pillHalfWidth,
                        y + pillHalfHeight
                    )
                    canvas.drawRoundRect(roundRect, pillHalfHeight, pillHalfHeight, fillPaint)
                    textPaint.color = GpTechniquePalette.textColorFor(techniqueColor)
                } else {
                    textPaint.color = when {
                        !inCurrentBar -> TEXT_FUTURE
                        note.technique != GpTechnique.NORMAL -> techniqueColor
                        else -> TEXT_NOTE
                    }
                }
                canvas.drawText(label, x, y + baselineOffset, textPaint)
                noteHits.add(
                    NoteHit(
                        note = note,
                        x = x,
                        y = y,
                        halfWidth = max(noteTextSize * 0.78f, dp(13f)),
                        halfHeight = max(dp(10f), lineGap * 0.44f)
                    )
                )

                val glyph = GpTechniquePalette.glyph(note.technique)
                if (glyph.isNotEmpty()) {
                    glyphPaint.color = if (active) techniqueColor else withAlpha(techniqueColor, 210)
                    glyphPaint.textSize = max(dp(8f), noteTextSize * 0.62f)
                    val glyphX = x + textWidth * 0.5f + dp(4f)
                    val glyphBaseline = y - noteTextSize * 0.38f
                    canvas.drawText(glyph, glyphX, glyphBaseline, glyphPaint)
                }
            }
        }
    }

    private fun drawEmptyState(canvas: Canvas) {
        textPaint.color = TEXT_MUTED
        textPaint.textSize = dp(13f)
        val metrics = textPaint.fontMetrics
        val baseline = height * 0.5f - (metrics.ascent + metrics.descent) * 0.5f
        canvas.drawText(context.getString(R.string.gp_tab_empty), width * 0.5f, baseline, textPaint)
    }

    // ---------------------------------------------------------------------
    // Touch handling
    // ---------------------------------------------------------------------

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                scrubTargetMs = -1L
                pendingNote = findNoteHit(event.x, event.y)
                draggingColumn = findColumn(event.x)
                if (pendingNote == null) {
                    val column = draggingColumn
                    if (column != null) {
                        scrubbing = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                        updateScrub(event.x, column)
                    }
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (pendingNote != null &&
                    (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop)
                ) {
                    pendingNote = null
                }
                val column = draggingColumn
                if (pendingNote == null && column != null) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    updateScrub(event.x, column)
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                val note = pendingNote
                if (note != null &&
                    abs(event.x - downX) <= touchSlop &&
                    abs(event.y - downY) <= touchSlop
                ) {
                    onNoteTap?.invoke(note)
                } else {
                    draggingColumn?.let { updateScrub(event.x, it) }
                }
                endGesture()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                endGesture()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun updateScrub(x: Float, column: BarColumn) {
        val bar = column.bar
        if (bar.endMs <= bar.startMs) return
        val width = (column.right - column.left).coerceAtLeast(1f)
        val fraction = ((x - column.left) / width).coerceIn(0f, 1f)
        val target = bar.startMs + (
            (bar.endMs - bar.startMs - 1L).coerceAtLeast(0L) * fraction
            ).toLong()
        if (target == scrubTargetMs) return
        scrubTargetMs = target
        positionMs = target
        currentBarIndex = bar.index
        invalidate()
        onSeekRequested?.invoke(target)
    }

    private fun endGesture() {
        val wasScrubbing = scrubbing
        pendingNote = null
        draggingColumn = null
        scrubbing = false
        scrubTargetMs = -1L
        if (wasScrubbing) {
            currentBarIndex = barIndexAt(positionMs)
            refreshWindow()
            invalidate()
        }
    }

    private fun findNoteHit(x: Float, y: Float): GpNote? {
        var best: NoteHit? = null
        var bestDistance = Float.MAX_VALUE
        for (hit in noteHits) {
            val dx = abs(x - hit.x)
            val dy = abs(y - hit.y)
            if (dx > hit.halfWidth || dy > hit.halfHeight) continue
            val distance = dx * dx + dy * dy
            if (distance < bestDistance) {
                bestDistance = distance
                best = hit
            }
        }
        return best?.note
    }

    private fun findColumn(x: Float): BarColumn? =
        drawnColumns.firstOrNull { x >= it.left && x <= it.right }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    private fun dp(value: Float): Float = value * density

    private companion object {
        val PANEL_BACKGROUND = Color.parseColor("#100E16")
        val CURRENT_BAR_BACKGROUND = Color.argb(34, 124, 92, 255)
        val STAFF_LINE = Color.argb(150, 185, 179, 201)
        val BAR_LINE = Color.argb(190, 185, 179, 201)
        val PLAYHEAD = Color.parseColor("#B9A6FF")
        val ACCENT = Color.parseColor("#9B82FF")
        val TEXT_NOTE = Color.parseColor("#F5F2FF")
        val TEXT_FUTURE = Color.parseColor("#B9B3C9")
        val TEXT_SECONDARY = Color.parseColor("#B9B3C9")
        val TEXT_MUTED = Color.parseColor("#8E88A3")
    }
}
