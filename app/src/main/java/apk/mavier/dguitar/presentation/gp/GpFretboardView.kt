package apk.mavier.dguitar.presentation.gp

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import apk.mavier.dguitar.gp.GpNote
import apk.mavier.dguitar.gp.GpSong
import apk.mavier.dguitar.gp.GpTechnique
import apk.mavier.dguitar.gp.GpTrack
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Interactive vertical fretboard for Guitar Pro files. Strings run vertically
 * (highest string on the left), frets are horizontal wires that grow downwards
 * and fret numbers sit in the right-hand gutter. It supports any string count
 * and tuning, highlights active notes with a color per technique, previews
 * upcoming notes, supports vertical pinch zoom / pan, and tap-to-preview frets
 * or tap-a-note to seek.
 */
class GpFretboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onNoteTap: ((GpNote) -> Unit)? = null
    var onFretTap: ((Int, Int) -> Unit)? = null
    var onZoomChanged: ((Float) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val gestureDetector = GestureDetector(context, GestureListener())
    private val scaleDetector = ScaleGestureDetector(context, ScaleListener())

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val boardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val boardRect = RectF()
    private val roundRect = RectF()

    private var song: GpSong? = null
    private var trackIndex: Int = 0
    private var track: GpTrack? = null

    private var geometry: GpVerticalFretboardGeometry? = null
    private var fretCount = 24

    private var positionMs = 0L
    private var durationMs = 0L
    private var playing = false

    private var scrollY = 0f
    private var zoom = 1f
    private var scrollAnimator: ValueAnimator? = null
    private var suppressFollowUntil = 0L
    private var scaledDuringGesture = false

    private var activeNotes: List<GpNote> = emptyList()
    private var upcomingNotes: List<GpNote> = emptyList()
    private var recentNotes: List<GpNote> = emptyList()

    init {
        isClickable = true
        isFocusable = true
        contentDescription = "Mástil interactivo"
    }

    fun setSong(newSong: GpSong, newTrackIndex: Int) {
        song = newSong
        durationMs = newSong.durationMs
        selectTrackInternal(newTrackIndex, resetViewport = true)
    }

    fun setTrackIndex(index: Int) {
        if (song == null) return
        selectTrackInternal(index, resetViewport = true)
    }

    /** Selected track index, or null while no song has been loaded. */
    fun trackIndexOrNull(): Int? = if (song != null) trackIndex else null

    private fun selectTrackInternal(index: Int, resetViewport: Boolean) {
        val currentSong = song ?: return
        trackIndex = index.coerceIn(0, max(0, currentSong.tracks.size - 1))
        track = currentSong.tracks.getOrNull(trackIndex)
        fretCount = max(24, min(36, (track?.maxFret ?: 0) + 2))
        if (resetViewport) {
            cancelScrollAnimation()
            scrollY = 0f
            zoom = 1f
            onZoomChanged?.invoke(zoom)
        }
        rebuildGeometry()
        refreshVisibleNotes()
        invalidate()
    }

    fun setPlaybackPosition(position: Long) {
        positionMs = position.coerceIn(0L, max(0L, durationMs))
        refreshVisibleNotes()
        maybeAutoFollow()
        invalidate()
    }

    fun setPlaying(isPlaying: Boolean) {
        playing = isPlaying
        invalidate()
    }

    fun zoomBy(factor: Float) {
        val focus = height * 0.5f
        setZoom((zoom * factor).coerceIn(MIN_ZOOM, MAX_ZOOM), focus)
    }

    fun resetViewport() {
        cancelScrollAnimation()
        zoom = 1f
        scrollY = 0f
        onZoomChanged?.invoke(zoom)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildGeometry()
    }

    private fun rebuildGeometry() {
        val currentTrack = track ?: return
        val count = currentTrack.tuning.size.coerceAtLeast(1)
        geometry = GpVerticalFretboardGeometry.compute(
            width = width,
            height = height,
            stringCount = count,
            density = density,
            fretCount = fretCount
        )
        scrollY = geometry?.clampScroll(scrollY, zoom) ?: 0f
    }

    private fun refreshVisibleNotes() {
        val currentSong = song ?: run {
            activeNotes = emptyList()
            upcomingNotes = emptyList()
            recentNotes = emptyList()
            return
        }
        val t = positionMs
        activeNotes = currentSong.activeNotes(trackIndex, t)
        upcomingNotes = currentSong
            .notesStartingIn(trackIndex, t + 1L, t + UPCOMING_WINDOW_MS)
            .take(MAX_UPCOMING)
        val lookbackStart = max(0L, t - UPCOMING_WINDOW_MS)
        if (lookbackStart >= t) {
            recentNotes = emptyList()
        } else {
            recentNotes = currentSong
                .notesStartingIn(trackIndex, lookbackStart, t)
                .filter { it.endMs <= t && t - it.endMs < FADE_MS }
                .takeLast(MAX_RECENT)
        }
    }

    // ---------------------------------------------------------------------
    // Layout helpers
    // ---------------------------------------------------------------------

    private fun dp(value: Float): Float = value * density

    private fun clampScroll(value: Float): Float =
        geometry?.clampScroll(value, zoom) ?: 0f

    private fun cancelScrollAnimation() {
        scrollAnimator?.cancel()
        scrollAnimator = null
    }

    private fun animateScrollTo(target: Float) {
        val clamped = clampScroll(target)
        if (abs(clamped - scrollY) < 1f) return
        cancelScrollAnimation()
        val animator = ValueAnimator.ofFloat(scrollY, clamped).apply {
            duration = 220L
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                scrollY = it.animatedValue as Float
                invalidate()
            }
        }
        scrollAnimator = animator
        animator.start()
    }

    private fun setZoom(newZoom: Float, focusY: Float) {
        val geo = geometry ?: return
        val clamped = newZoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        if (abs(clamped - zoom) < 0.0001f) return
        val oldFretHeight = geo.fretHeight(zoom)
        val nut = geo.nutY(scrollY)
        val focusFretPosition = if (oldFretHeight > 0f) {
            (focusY - nut) / oldFretHeight
        } else {
            0f
        }
        zoom = clamped
        val newFretHeight = geo.fretHeight(zoom)
        val targetScroll = geo.topLaneHeight + focusFretPosition * newFretHeight - focusY
        scrollY = geo.clampScroll(targetScroll, zoom)
        cancelScrollAnimation()
        onZoomChanged?.invoke(zoom)
        maybeAutoFollow()
        invalidate()
    }

    private fun maybeAutoFollow() {
        val geo = geometry ?: return
        if (scrollAnimator?.isRunning == true) return
        if (SystemClock.uptimeMillis() < suppressFollowUntil) return
        val focus = activeNotes.maxByOrNull { it.fret } ?: upcomingNotes.firstOrNull() ?: return
        val y = geo.cellCenterY(focus.fret, scrollY, zoom)
        val topBand = height * 0.24f
        val bottomBand = height * 0.72f
        if (y < topBand || y > bottomBand) {
            val targetCenter = height * 0.44f
            val targetScroll = if (focus.fret <= 0) {
                0f
            } else {
                geo.topLaneHeight + (focus.fret - 0.5f) * geo.fretHeight(zoom) - targetCenter
            }
            animateScrollTo(geo.clampScroll(targetScroll, zoom))
        }
    }

    // ---------------------------------------------------------------------
    // Drawing
    // ---------------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(BG)
        val geo = geometry
        val currentTrack = track
        if (geo == null || currentTrack == null) {
            drawEmptyState(canvas)
            return
        }
        drawBoard(canvas, geo, currentTrack)
        drawFretNumbers(canvas, geo)
        drawNotes(canvas, geo)
    }

    private fun drawEmptyState(canvas: Canvas) {
        textPaint.color = TEXT_MUTED
        textPaint.textSize = dp(14f)
        val metrics = textPaint.fontMetrics
        val baseline = height * 0.5f - (metrics.ascent + metrics.descent) * 0.5f
        canvas.drawText("Importa un archivo .gp para ver el mástil", width * 0.5f, baseline, textPaint)
    }

    private fun drawBoard(canvas: Canvas, geo: GpVerticalFretboardGeometry, currentTrack: GpTrack) {
        val fretHeight = geo.fretHeight(zoom)
        val nut = geo.nutY(scrollY)

        boardRect.set(geo.boardLeft, 0f, geo.boardRight, height.toFloat())
        boardPaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            height.toFloat(),
            WOOD_TOP,
            WOOD_BOTTOM,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(boardRect, boardPaint)
        boardPaint.shader = null

        // Subtle open-string lane above the nut.
        if (nut > 0f) {
            val laneTop = max(0f, nut - geo.topLaneHeight)
            val laneBottom = min(nut, height.toFloat())
            if (laneBottom > laneTop) {
                fillPaint.color = OPEN_LANE
                canvas.drawRect(geo.boardLeft, laneTop, geo.boardRight, laneBottom, fillPaint)
            }
        }

        // Inlay markers along the centre of the neck.
        val markerRadius = min(geo.baseNoteRadius * 0.42f, fretHeight * 0.11f).coerceAtLeast(dp(3.5f))
        fillPaint.color = INLAY
        for (fret in 1..fretCount) {
            if (fret !in INLAY_FRETS) continue
            val cy = geo.cellCenterY(fret, scrollY, zoom)
            if (cy < -dp(20f) || cy > height + dp(20f)) continue
            if (fret == 12 || fret == 24) {
                val dx = (geo.boardRight - geo.boardLeft) * 0.14f
                canvas.drawCircle(geo.boardCenterX - dx, cy, markerRadius, fillPaint)
                canvas.drawCircle(geo.boardCenterX + dx, cy, markerRadius, fillPaint)
            } else {
                canvas.drawCircle(geo.boardCenterX, cy, markerRadius, fillPaint)
            }
        }

        // Fret wires, horizontal and increasing downwards.
        val firstVisibleFret = max(1, floor((0f - nut) / fretHeight).toInt())
        val lastVisibleFret = min(fretCount, ceil((height - nut) / fretHeight).toInt() + 1)
        linePaint.strokeWidth = dp(1.4f)
        linePaint.color = FRET_WIRE
        for (fret in firstVisibleFret..lastVisibleFret) {
            val y = geo.wireY(fret, scrollY, zoom)
            if (y < 0f || y > height) continue
            canvas.drawLine(geo.boardLeft, y, geo.boardRight, y, linePaint)
        }

        // Nut at the top of the neck.
        if (nut > -dp(8f) && nut < height + dp(8f)) {
            linePaint.strokeWidth = dp(4.5f)
            linePaint.color = NUT_COLOR
            canvas.drawLine(geo.boardLeft - dp(2f), nut, geo.boardRight + dp(2f), nut, linePaint)
        }

        // Strings, vertical, with a glow for strings that currently have an active note.
        val activeByString = HashMap<Int, Int>()
        for (note in activeNotes) {
            activeByString[note.stringIndex] = GpTechniquePalette.color(note.technique)
        }
        val stringCount = min(geo.stringXs.size, currentTrack.tuning.size)
        for (index in 0 until stringCount) {
            val x = geo.stringXs[index]
            val thickness = geo.stringThickness(index, density)
            // Shadow under string.
            linePaint.color = STRING_SHADOW
            linePaint.strokeWidth = thickness + dp(2f)
            canvas.drawLine(x + dp(1.5f), 0f, x + dp(1.5f), height.toFloat(), linePaint)
            val activeColor = activeByString[index]
            if (activeColor != null) {
                val glowColor = activeColor and 0x00FFFFFF
                linePaint.color = glowColor or 0x44000000
                linePaint.strokeWidth = thickness + dp(11f)
                canvas.drawLine(x, 0f, x, height.toFloat(), linePaint)
                linePaint.color = glowColor or 0x99000000.toInt()
                linePaint.strokeWidth = thickness + dp(5f)
                canvas.drawLine(x, 0f, x, height.toFloat(), linePaint)
                linePaint.color = activeColor
                linePaint.strokeWidth = thickness + dp(1.6f)
                canvas.drawLine(x, 0f, x, height.toFloat(), linePaint)
            } else {
                linePaint.color = STRING_COLOR
                linePaint.strokeWidth = thickness
                canvas.drawLine(x, 0f, x, height.toFloat(), linePaint)
            }
        }
    }

    private fun drawFretNumbers(canvas: Canvas, geo: GpVerticalFretboardGeometry) {
        textPaint.textSize = dp(10.5f)
        val activeFrets = activeNotes.mapTo(HashSet()) { it.fret }
        val centerX = geo.boardRight + (width - geo.boardRight) * 0.5f
        val metrics = textPaint.fontMetrics
        val first = max(1, floor((0f - geo.nutY(scrollY)) / geo.fretHeight(zoom)).toInt() - 1)
        val last = min(fretCount, ceil((height - geo.nutY(scrollY)) / geo.fretHeight(zoom)).toInt() + 1)
        for (fret in first..last) {
            val cy = geo.cellCenterY(fret, scrollY, zoom)
            if (cy < dp(10f) || cy > height - dp(8f)) continue
            textPaint.color = if (fret in activeFrets) ACCENT_HIGHLIGHT else TEXT_MUTED
            val baseline = cy - (metrics.ascent + metrics.descent) * 0.5f
            canvas.drawText(fret.toString(), centerX, baseline, textPaint)
        }
    }

    private fun drawNotes(canvas: Canvas, geo: GpVerticalFretboardGeometry) {
        val radius = geo.noteRadius(zoom)

        // Recently finished notes fade out.
        for (note in recentNotes) {
            val age = positionMs - note.endMs
            val fade = (1f - age.toFloat() / FADE_MS).coerceIn(0f, 1f)
            if (fade <= 0f) continue
            val x = noteX(note, geo) ?: continue
            val y = geo.cellCenterY(note.fret, scrollY, zoom)
            val color = GpTechniquePalette.color(note.technique)
            val noteRadius = radius * 0.88f
            fillPaint.color = withAlpha(color, (0.28f * fade * 255).toInt())
            canvas.drawCircle(x, y, noteRadius, fillPaint)
            drawFretLabel(
                canvas,
                note.fret,
                x,
                y,
                noteRadius,
                withAlpha(GpTechniquePalette.textColorFor(color), (200 * fade).toInt())
            )
        }

        // Upcoming notes, dim and slightly smaller.
        for (note in upcomingNotes) {
            val x = noteX(note, geo) ?: continue
            val y = geo.cellCenterY(note.fret, scrollY, zoom)
            if (y < -dp(30f) || y > height + dp(30f)) continue
            val color = GpTechniquePalette.color(note.technique)
            val noteRadius = radius * 0.8f
            fillPaint.color = Color.argb(150, 16, 14, 24)
            canvas.drawCircle(x, y, noteRadius, fillPaint)
            strokePaint.color = withAlpha(color, 185)
            strokePaint.strokeWidth = dp(1.8f)
            canvas.drawCircle(x, y, noteRadius, strokePaint)
            drawFretLabel(canvas, note.fret, x, y, noteRadius, withAlpha(color, 230))
            drawTechniqueGlyph(canvas, note.technique, x, y, noteRadius, 180)
        }

        // Active notes on top, with glow and a gentle pulse.
        val now = SystemClock.uptimeMillis()
        val pulse = if (playing) {
            1f + 0.06f * sin((now % 600L).toFloat() / 600f * 2f * Math.PI.toFloat())
        } else {
            1f
        }
        for (note in activeNotes) {
            val x = noteX(note, geo) ?: continue
            val y = geo.cellCenterY(note.fret, scrollY, zoom)
            val color = GpTechniquePalette.color(note.technique)
            val noteRadius = radius * 1.12f * pulse
            // Halo.
            fillPaint.color = withAlpha(color, 48)
            canvas.drawCircle(x, y, noteRadius * 1.85f, fillPaint)
            fillPaint.color = withAlpha(color, 85)
            canvas.drawCircle(x, y, noteRadius * 1.42f, fillPaint)
            // Body.
            fillPaint.color = color
            canvas.drawCircle(x, y, noteRadius, fillPaint)
            strokePaint.color = Color.argb(235, 255, 255, 255)
            strokePaint.strokeWidth = dp(2.2f)
            canvas.drawCircle(x, y, noteRadius, strokePaint)
            drawFretLabel(canvas, note.fret, x, y, noteRadius, GpTechniquePalette.textColorFor(color))
            drawTechniqueGlyph(canvas, note.technique, x, y, noteRadius, 255)
        }
    }

    private fun noteX(note: GpNote, geo: GpVerticalFretboardGeometry): Float? =
        geo.stringXs.getOrNull(note.stringIndex)

    private fun drawFretLabel(canvas: Canvas, fret: Int, x: Float, y: Float, radius: Float, color: Int) {
        textPaint.color = color
        val label = fret.toString()
        textPaint.textSize = when {
            label.length >= 3 -> radius * 0.62f
            label.length == 2 -> radius * 0.8f
            else -> radius * 1.02f
        }
        val metrics = textPaint.fontMetrics
        val baseline = y - (metrics.ascent + metrics.descent) * 0.5f
        canvas.drawText(label, x, baseline, textPaint)
    }

    private fun drawTechniqueGlyph(
        canvas: Canvas,
        technique: GpTechnique,
        x: Float,
        y: Float,
        radius: Float,
        alpha: Int
    ) {
        val glyph = GpTechniquePalette.glyph(technique)
        if (glyph.isEmpty()) return
        val color = GpTechniquePalette.color(technique)
        textPaint.color = withAlpha(color, alpha)
        textPaint.textSize = dp(10f)
        if (glyph.length > 1) textPaint.textSize = dp(8.5f)
        val baseline = y + radius + dp(13f)
        if (baseline > height - dp(4f)) return
        canvas.drawText(glyph, x, baseline, textPaint)
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    // ---------------------------------------------------------------------
    // Touch handling
    // ---------------------------------------------------------------------

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancelScrollAnimation()
                suppressFollowUntil = SystemClock.uptimeMillis() + FOLLOW_PAUSE_MS
                scaledDuringGesture = false
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                suppressFollowUntil = SystemClock.uptimeMillis() + FOLLOW_PAUSE_MS
            }
        }

        scaleDetector.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
            scaledDuringGesture = true
        }
        if (!scaledDuringGesture) {
            gestureDetector.onTouchEvent(event)
        } else if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            gestureDetector.onTouchEvent(event)
        }
        return true
    }

    private fun handleTap(x: Float, y: Float) {
        val geo = geometry ?: return
        val currentTrack = track ?: return
        val radius = geo.noteRadius(zoom)
        // 1. A tap on a visible note seeks to it.
        var bestNote: GpNote? = null
        var bestDistance = Float.MAX_VALUE
        for (note in activeNotes + upcomingNotes) {
            val nx = noteX(note, geo) ?: continue
            val ny = geo.cellCenterY(note.fret, scrollY, zoom)
            val dx = abs(x - nx)
            val dy = abs(y - ny)
            if (dx > radius * 1.70f || dy > radius * 1.70f) continue
            val distance = dx * dx + dy * dy
            if (distance < bestDistance) {
                bestDistance = distance
                bestNote = note
            }
        }
        val noteHit = bestNote
        if (noteHit != null) {
            onNoteTap?.invoke(noteHit)
            return
        }

        // 2. Otherwise preview the string/fret under the finger.
        val stringIndex = nearestStringIndex(x, geo, currentTrack.tuning.size) ?: return
        val nut = geo.nutY(scrollY)
        val fretHeight = geo.fretHeight(zoom)
        val fret = when {
            y >= nut -> floor((y - nut) / fretHeight).toInt() + 1
            y >= nut - geo.topLaneHeight -> 0
            else -> -1
        }
        if (fret !in 0..fretCount) return
        onFretTap?.invoke(stringIndex, fret)
    }

    private fun nearestStringIndex(x: Float, geo: GpVerticalFretboardGeometry, tuningCount: Int): Int? {
        val count = min(tuningCount, geo.stringXs.size)
        if (count <= 0) return null
        var bestIndex = -1
        var bestDistance = Float.MAX_VALUE
        for (index in 0 until count) {
            val distance = abs(x - geo.stringXs[index])
            if (distance < bestDistance) {
                bestDistance = distance
                bestIndex = index
            }
        }
        val gap = if (count > 1) abs(geo.stringXs[1] - geo.stringXs[0]) else dp(40f)
        return if (bestDistance <= gap * 0.65f) bestIndex else null
    }

    private inner class GestureListener : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            if (!scaledDuringGesture) handleTap(e.x, e.y)
            return true
        }

        override fun onScroll(
            e1: MotionEvent?,
            e2: MotionEvent,
            distanceX: Float,
            distanceY: Float
        ): Boolean {
            if (scaleDetector.isInProgress) return false
            if (geometry == null) return false
            scrollY = clampScroll(scrollY + distanceY)
            cancelScrollAnimation()
            suppressFollowUntil = SystemClock.uptimeMillis() + FOLLOW_PAUSE_MS
            invalidate()
            return true
        }
    }

    private inner class ScaleListener : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
            scaledDuringGesture = true
            suppressFollowUntil = SystemClock.uptimeMillis() + FOLLOW_PAUSE_MS
            return geometry != null
        }

        override fun onScale(detector: ScaleGestureDetector): Boolean {
            setZoom(zoom * detector.scaleFactor, detector.focusY)
            return true
        }
    }

    private companion object {
        const val MIN_ZOOM = 0.6f
        const val MAX_ZOOM = 2.4f
        const val UPCOMING_WINDOW_MS = 2500L
        const val FADE_MS = 450L
        const val MAX_UPCOMING = 24
        const val MAX_RECENT = 16
        const val FOLLOW_PAUSE_MS = 2600L

        val INLAY_FRETS = setOf(3, 5, 7, 9, 12, 15, 17, 19, 21, 24)

        val BG = Color.parseColor("#0E0E14")
        val WOOD_TOP = Color.parseColor("#2C2438")
        val WOOD_BOTTOM = Color.parseColor("#191420")
        val OPEN_LANE = Color.parseColor("#140F1B")
        val INLAY = Color.argb(42, 255, 255, 255)
        val FRET_WIRE = Color.argb(185, 207, 201, 226)
        val NUT_COLOR = Color.parseColor("#EDE7F6")
        val STRING_COLOR = Color.argb(235, 228, 223, 244)
        val STRING_SHADOW = Color.argb(130, 0, 0, 0)
        val TEXT_MUTED = Color.parseColor("#8E88A3")
        val ACCENT_HIGHLIGHT = Color.parseColor("#C9B8FF")
    }
}
