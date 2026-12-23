package com.fazli.vispar.core

import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SubtitleStatus { IDLE, LOADING, READY, MISSING, DISABLED }

/** What the page shows of the subtitles. */
data class SubtitleView(
    val tracks: List<SubtitleTrack> = emptyList(),
    val active: String? = null,
    /** Lines for the page to draw. Without them the decoder draws its own track, if one is active. */
    val cues: Cues = Cues.NONE,
    /** The subtitle file that the lines came from. */
    val file: String? = null,
    val status: SubtitleStatus = SubtitleStatus.IDLE,
    /** Later by so much; earlier when negative. */
    val shiftMs: Int = 0,
) {
    val on: Boolean get() = active != null || !cues.isEmpty()
}

private const val OWN = "mkv:"
private const val QUIET_MS = 400L
private const val PATIENCE_MS = 8000L
private const val NAMES_TRIED = 2

/**
 * Decides which subtitle of one playing file shows, and that only one does.
 *
 * An MKV is read here first, because the decoder draws its text tiny and in its own way. Then come the
 * tracks as the decoder has them, and last a subtitle file that lies beside the film. What the viewer chose
 * for this title goes before all of them.
 */
class SubtitleSession(
    parent: CoroutineScope,
    private val source: Source,
    private val decoder: Decoder,
    private val settings: Settings,
    /** The choice for this title, as saved. */
    private var choice: SubtitleChoice,
    private val remember: (change: (SubtitleChoice) -> SubtitleChoice) -> Unit,
    /** The lines of a subtitle file, or null when it cannot be read. */
    private val load: suspend (url: String) -> List<Cue>?,
    private val read: ReadRange,
    /** Where the MKV is taken apart, one thing at a time. */
    private val work: CoroutineContext = EmptyCoroutineContext,
) {
    private val scope = CoroutineScope(parent.coroutineContext + Job(parent.coroutineContext[Job]))
    private val mutableView = MutableStateFlow(SubtitleView())
    val view: StateFlow<SubtitleView> = mutableView.asStateFlow()

    private enum class Own { UNUSED, OPENING, OPEN, FAILED }

    private var own = Own.UNUSED
    private var index: MkvIndex? = null
    private var ownTrack: Int? = null
    private var opening: Job? = null
    private var reading: Job? = null

    private var engineTracks = emptyList<EngineTrack>()
    private var engineActive: String? = null

    /** The decoder has told all of its tracks. */
    private var known = false

    /** What the decoder draws has been settled for this file. */
    private var settled = false
    private var probed = false

    private var cues = Cues.NONE
    private var file: String? = null
    private var status = SubtitleStatus.IDLE

    /** A later request makes the answers of earlier ones worthless. */
    private var asked = 0
    private var asking: String? = null
    private var deadLink: String? = null

    private val saved get() = choice.withoutDeadLink(deadLink)
    private val silenced get() = !settings.subtitlesEnabled || saved.off == true || !saved.url.isNullOrEmpty()
    private val ownWanted = containerOf(source) == "mkv"
    private val ownFirst get() = ownWanted && !silenced && own != Own.FAILED

    init {
        scope.launch {
            var quiet: Job? = null
            combine(decoder.subtitles, decoder.audio, decoder.status) { text, audio, status -> text to (audio.isNotEmpty() || text.isNotEmpty() || status == PlayStatus.READY) }.collect { (text, told) ->
                if (text != engineTracks) onEngineTracks(text)
                // They come one by one, and the first need not be the best.
                if (told && !known) {
                    quiet?.cancel()
                    quiet = scope.launch {
                        delay(QUIET_MS)
                        tracksKnown()
                    }
                }
            }
        }
        scope.launch {
            delay(PATIENCE_MS)
            tracksKnown()
        }
        begin()
    }

    fun close() = scope.cancel()

    private fun publish() {
        val tracks = index?.takeIf { own == Own.OPEN }?.tracks?.map(::ownInfo) ?: engineTracks.map { SubtitleTrack(it.id, it.language, it.name) }
        mutableView.value = SubtitleView(
            tracks, ownTrack?.let { "$OWN$it" } ?: engineActive, cues, file,
            if (settings.subtitlesEnabled) status else SubtitleStatus.DISABLED, (choice.offsetMs ?: 0.0).toInt(),
        )
    }

    private fun ownInfo(t: MkvTrack) = SubtitleTrack("$OWN${t.number}", t.language, t.name ?: t.language, t.name, t.isDefault)

    // The track that the decoder draws.

    private fun drawEngine(id: String?) {
        engineActive = id
        if (id != null || engineTracks.any { it.selected }) decoder.subtitle(id)
    }

    private fun onEngineTracks(list: List<EngineTrack>) {
        engineTracks = list
        val selected = list.find { it.selected }?.id
        when {
            // It picks the default track of the file by itself.
            selected != null && (silenced || ownFirst || ownTrack != null || !cues.isEmpty()) && engineActive == null -> drawEngine(null)
            else -> engineActive = selected
        }
        settle()
    }

    private fun tracksKnown() {
        if (known) return
        known = true
        settle()
    }

    /** Run after every change: what the decoder draws, and whether to look for a file. */
    private fun settle() {
        if (!settled && known && !ownFirst) {
            if (silenced || !cues.isEmpty()) {
                settled = true
                drawEngine(null)
            } else if (engineTracks.isNotEmpty()) {
                settled = true
                val infos = engineTracks.map { SubtitleTrack(it.id, it.language, it.name) }
                pickTrack(infos, settings.subtitleLanguage, saved.language)?.let { drawEngine(it.id) }
            }
        }
        val step = planSidecar(
            source, settings.subtitlesEnabled, settings.subtitleAutoProbe,
            hasTracks = engineTracks.isNotEmpty() || own == Own.OPEN,
            known = known && !(ownFirst && own != Own.OPEN),
            saved, source.url.takeIf { probed },
        )
        when (step) {
            SidecarStep.DISABLED -> status = SubtitleStatus.DISABLED
            SidecarStep.LOAD_SAVED -> saved.url?.let { if (it != file && it != asking) scope.launch { open(it) } }
            SidecarStep.PROBE -> probe()
            SidecarStep.NONE -> if (engineTracks.isNotEmpty() && !ownFirst && asking == null) status = SubtitleStatus.READY
        }
        publish()
    }

    // The tracks inside an MKV.

    /** From the start, or again after the viewer turned the subtitles on or off or took another one. */
    private fun begin() {
        opening?.cancel()
        stopReading()
        index = null
        own = Own.UNUSED
        if (ownWanted && !silenced) {
            own = Own.OPENING
            opening = scope.launch {
                try {
                    val found = withContext(work) { readMkvIndex(read) }
                    index = found
                    own = Own.OPEN
                    pickTrack(found.tracks.map(::ownInfo), settings.subtitleLanguage, saved.language)?.let { showOwn(it.id) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    own = Own.FAILED
                }
                settle()
            }
        }
        settle()
    }

    private fun stopReading() {
        reading?.cancel()
        reading = null
        ownTrack = null
    }

    private fun showOwn(id: String) {
        val index = index ?: return
        val track = index.tracks.find { "$OWN${it.number}" == id } ?: return
        stopReading()
        dropFile()
        drawEngine(null)
        ownTrack = track.number
        status = SubtitleStatus.LOADING
        reading = scope.launch {
            val page = this
            val all = withContext(work) {
                readMkvTrack(read, index, track, decoder.time.value) { lines -> page.launch { showLines(lines) } }
            }
            showLines(all)
            if (all.isEmpty()) {
                ownTrack = null
                status = SubtitleStatus.MISSING
                publish()
            }
        }
        publish()
    }

    private fun showLines(lines: List<Cue>) {
        if (lines.isEmpty()) return
        cues = Cues(lines)
        status = SubtitleStatus.READY
        publish()
    }

    // Subtitle files.

    private fun dropFile() {
        asked++
        asking = null
        cues = Cues.NONE
        file = null
    }

    private fun showFile(lines: List<Cue>, url: String) {
        drawEngine(null)
        stopReading()
        cues = Cues(lines)
        file = url
        status = SubtitleStatus.READY
    }

    private suspend fun <T> ask(url: String, get: suspend () -> T): T? {
        val mine = ++asked
        asking = url
        status = SubtitleStatus.LOADING
        publish()
        val answer = get()
        if (mine != asked) return null
        asking = null
        return answer
    }

    private fun probe() {
        probed = true
        scope.launch {
            // One after the other: the first name is mostly the right one, and the server also sends the film.
            val found = ask(source.url) { sidecarNames(source.url).take(NAMES_TRIED).firstNotNullOfOrNull { url -> load(url)?.let { listOf(url to it) } } ?: emptyList() } ?: return@launch
            val (url, lines) = found.firstOrNull() ?: ("" to emptyList())
            if (url.isEmpty()) status = SubtitleStatus.MISSING else showFile(lines, url)
            publish()
        }
    }

    /** Shows a subtitle file and remembers it for this title. Returns whether it can be read. */
    suspend fun open(url: String): Boolean {
        val lines = ask(url) { load(url).orEmpty() } ?: return false
        if (lines.isEmpty()) {
            status = SubtitleStatus.MISSING
            if (choice.url == url) {
                // What the film has of its own takes over.
                settled = false
                deadLink = url
                begin()
            }
            publish()
            return false
        }
        deadLink = null
        showFile(lines, url)
        save { it.copy(url = url, off = false) }
        return true
    }

    // The menu.

    private fun save(change: (SubtitleChoice) -> SubtitleChoice) {
        val before = saved
        choice = change(choice)
        remember(change)
        if ((before.off == true) != (saved.off == true) || before.url != saved.url) begin() else publish()
    }

    fun select(track: SubtitleTrack) {
        if (track.id.startsWith(OWN)) {
            showOwn(track.id)
        } else {
            stopReading()
            dropFile()
            settled = true
            drawEngine(track.id)
        }
        save { it.copy(language = track.language, off = false, url = null) }
    }

    fun turnOff() {
        stopReading()
        dropFile()
        drawEngine(null)
        settled = true
        status = SubtitleStatus.DISABLED
        save { it.copy(off = true, url = null) }
    }

    /** Picks a track again, or looks for a file again. */
    fun turnOn() {
        probed = false
        settled = false
        status = SubtitleStatus.IDLE
        save { it.copy(off = false) }
    }

    fun shift(ms: Int) = save { it.copy(offsetMs = subtitleShift(ms).toDouble()) }
}
