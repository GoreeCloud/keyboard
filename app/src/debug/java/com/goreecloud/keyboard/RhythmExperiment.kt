package com.goreecloud.keyboard

import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.goreecloud.keyboard.typing.*

/** Synthetic QA panel only, never a general-purpose typing mode. */
internal class RhythmExperiment(context: android.content.Context, private val current: () -> SuggestionScope?) {
    var eligible by mutableStateOf(false)
        private set
    private var generation = -1L
    private var type = 0
    private var options = 0
    private var started by mutableStateOf(false)
    private var terminal by mutableStateOf(false)
    private var ending by mutableStateOf(false)
    private var separating by mutableStateOf(false)
    private var status by mutableStateOf("Rhythm QA not started")
    private var candidate by mutableStateOf<ComposingEditPlanner.Preview?>(null)
    private val input by lazy { OrderedCompositionInput({ if (eligible && started) current() else null }) }
    private val dictionary by lazy { PersonalDictionaryStore(context.applicationContext) }
    private val admission by lazy {
        PersonalWordAdmission(currentTarget = {
            if (!started || terminal || ending || separating) null
            else scope(generation)?.let { input.acknowledged(it) }
        }, persist = { dictionary.addExplicit(it) })
    }
    private var wordOffer by mutableStateOf<PersonalWordAdmission.Offer?>(null)
    private var canAdd by mutableStateOf(false)
    private var wordStatus by mutableStateOf("")

    private fun clearOffer() {
        wordOffer = null
        canAdd = false
        wordStatus = ""
        admission.clear()
    }

    private fun requestWord(expected: Long) {
        if (scope(expected) == null || !canAdd) return
        wordOffer = admission.request(explicit = true)
        if (wordOffer == null) wordStatus = "QA word not available"
    }

    private fun confirmWord(expected: Long, offer: PersonalWordAdmission.Offer) {
        if (scope(expected) == null || wordOffer !== offer) return
        wordOffer = null
        canAdd = false
        wordStatus = when (admission.confirm(offer, explicit = true)) {
            PersonalWordAdmission.Result.SAVED -> "QA personal word saved"
            PersonalWordAdmission.Result.STALE_OR_DENIED -> "QA word denied"
            PersonalWordAdmission.Result.NOT_SAVED_OR_UNKNOWN -> "QA word save not verified"
        }
    }


    fun configure(info: EditorInfo?, generation: Long) {
        stop()
        eligible = ModeDiagnostics.allowed(info) &&
            info?.privateImeOptions == "com.goreecloud.keyboard.qa.RHYTHM_TEST_V1" &&
            allowsSuggestions(info.inputType, info.imeOptions, userEnabled = true)
        if (eligible && info != null) {
            this.generation = generation
            type = info.inputType
            options = info.imeOptions
        }
    }

    fun stop() {
        clearOffer()
        if (started) input.finish()
        eligible = false
        started = false
        terminal = false
        ending = false
        separating = false
        candidate = null
        status = "Rhythm QA not started"
        generation = -1
        type = 0
        options = 0
    }

    private fun scope(expected: Long): SuggestionScope? =
        if (eligible && generation == expected) current()?.takeIf { it.generation == expected } else null

    private fun start(expected: Long) {
        val live = scope(expected) ?: return
        if (started) return
        started = true
        if (input.begin(live, type, options, userEnabled = true).allowed) {
            status = "Rhythm QA move cursor"
        } else {
            status = "Rhythm QA denied"
            started = false
        }
    }

    private fun report(result: OrderedCompositionInput.Result) {
        status = when (result.status) {
            OrderedCompositionInput.Status.AWAITING_ACK -> "Rhythm QA awaiting acknowledgement"
            OrderedCompositionInput.Status.QUEUED -> "Rhythm QA queued"
            OrderedCompositionInput.Status.BACKPRESSURE -> "Rhythm QA input not accepted"
            OrderedCompositionInput.Status.NOT_ATTEMPTED -> "Rhythm QA input not attempted"
            OrderedCompositionInput.Status.UNKNOWN -> "Rhythm QA uncertain edit; cancelled " + result.cancelled
            OrderedCompositionInput.Status.CANCELLED -> "Rhythm QA cancelled " + result.cancelled
        }
    }

    private fun letter(expected: Long, value: Char) {
        val live = scope(expected) ?: return
        if (!started || terminal || ending || separating) return
        clearOffer()
        candidate = null
        report(input.letter(live, value))
    }

    private fun endWord(expected: Long) {
        val live = scope(expected) ?: return
        if (!started || terminal || ending || separating || candidate == null) return
        clearOffer()
        candidate = null
        ending = true
        val result = input.endWord(live)
        report(result)
        if (result.status != OrderedCompositionInput.Status.AWAITING_ACK) {
            ending = false
            terminal = true
            input.finish()
        }
    }

    private fun space(expected: Long) {
        val live = scope(expected) ?: return
        if (!started || terminal || ending || separating || !input.idle(live)) return
        clearOffer()
        candidate = null
        separating = true
        val result = input.delimiter(live, ' ')
        report(result)
        if (result.status != OrderedCompositionInput.Status.AWAITING_ACK) {
            separating = false
            terminal = true
            input.finish()
        }
    }

    // A single explicit synthetic action creates three rapid letter events.
    // The second and third must queue while the first write awaits its callback.
    private fun burst(expected: Long) {
        val live = scope(expected) ?: return
        if (!started || terminal || ending || separating || !input.idle(live)) return
        clearOffer()
        candidate = null
        for (c in "teh") {
            val result = input.letter(live, c)
            report(result)
            if (result.status !in setOf(OrderedCompositionInput.Status.AWAITING_ACK,
                    OrderedCompositionInput.Status.QUEUED)) {
                terminal = true
                input.finish()
                return
            }
        }
    }

    private fun choose(expected: Long, preview: ComposingEditPlanner.Preview, index: Int) {
        val live = scope(expected) ?: return
        if (!started || terminal || ending || separating || candidate !== preview) return
        clearOffer()
        candidate = null
        status = when (input.select(live, preview, index)) {
            CommitResult.APPLIED -> "Rhythm QA replacement acknowledged"
            CommitResult.STALE_OR_DENIED -> "Rhythm QA replacement denied"
            CommitResult.EDITOR_REJECTED_OR_UNKNOWN -> "Rhythm QA replacement uncertain"
        }
        terminal = true
        input.finish()
        // No new authorization within this editor generation.
    }

    fun selection(oldStart: Int, oldEnd: Int, newStart: Int, newEnd: Int,
        candidatesStart: Int, candidatesEnd: Int) {
        if (!started || terminal) return
        val live = scope(generation) ?: run { stop(); return }
        val result = input.onSelection(live, oldStart, oldEnd, newStart, newEnd, candidatesStart, candidatesEnd)
        candidate = input.preview(live)
        val acknowledged = input.acknowledged(live)
        val offer = wordOffer
        if (offer != null && (acknowledged == null || !offer.target.matches(acknowledged))) {
            clearOffer()
        }
        canAdd = acknowledged != null && !ending && !separating && wordStatus != "QA personal word saved"
        if (result != null) report(result)
        else if (ending && input.idle(live)) {
            ending = false
            status = "Rhythm QA word ended"
        }
        else if (separating && input.idle(live)) {
            separating = false
            status = "Rhythm QA space inserted"
        }
        else if (candidate != null) status = "Rhythm QA preview ready"
        else if (candidatesStart == -1 && candidatesEnd == -1 && newStart == newEnd && newStart >= 0 &&
            status == "Rhythm QA move cursor") status = "Rhythm QA cursor observed"
    }

    @Composable fun Panel(expected: Long, onHide: () -> Unit) {
        val touchInsets = WindowInsets.navigationBars.union(WindowInsets.mandatorySystemGestures)
            .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
        Surface {
            Column(Modifier.fillMaxWidth().windowInsetsPadding(touchInsets).padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Synthetic Rhythm QA only", style = MaterialTheme.typography.titleMedium)
                Text(status)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!started) Button(onClick = { start(expected) }) { Text("Start Rhythm QA") }
                    else if (!terminal && !ending && !separating) {
                        for (c in listOf('t', 'e', 'h')) {
                            Button(onClick = { letter(expected, c) }) { Text("QA $c") }
                        }
                    }
                    OutlinedButton(onClick = onHide) { Text("Hide") }
                }
                if (started && !terminal && !ending && !separating && status == "Rhythm QA word ended") {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(onClick = { space(expected) }) { Text("QA space") }
                        OutlinedButton(onClick = { burst(expected) }) { Text("QA burst") }
                    }
                }
                if (started && !terminal && !ending && !separating && status == "Rhythm QA space inserted") {
                    OutlinedButton(onClick = { burst(expected) }) { Text("QA burst") }
                }
                if (canAdd && wordOffer == null) {
                    TextButton(onClick = { requestWord(expected) }) { Text("QA Add word") }
                }
                wordOffer?.let { offer ->
                    Text("Save synthetic word: " + offer.word)
                    Row {
                        TextButton(onClick = { confirmWord(expected, offer) }) { Text("QA Confirm word") }
                        TextButton(onClick = { clearOffer() }) { Text("QA Cancel word") }
                    }
                }
                if (wordStatus.isNotEmpty()) Text(wordStatus)
                val preview = candidate
                if (preview != null) {
                    OutlinedButton(onClick = { endWord(expected) }) { Text("QA finish word") }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        preview.candidates.forEachIndexed { index, suggestion ->
                            OutlinedButton(onClick = { choose(expected, preview, index) },
                                modifier = Modifier.weight(1f)) { Text("Use " + suggestion.word) }
                        }
                    }
                }
            }
        }
    }
}
