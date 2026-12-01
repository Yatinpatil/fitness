package com.fittrack.ui.coach

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import com.fittrack.ui.components.BigButton
import com.fittrack.ui.components.heroBrush
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fittrack.AppContainer
import com.fittrack.data.coach.CoachModels
import com.fittrack.data.coach.CoachStatus
import com.fittrack.data.db.ActivityLogEntity
import com.fittrack.data.db.CoachMessageEntity
import com.fittrack.data.db.ExerciseEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.domain.coach.ActivityProposal
import com.fittrack.domain.coach.Checked
import com.fittrack.domain.coach.CoachRole
import com.fittrack.domain.coach.CoachSafety
import com.fittrack.domain.coach.CoachTask
import com.fittrack.domain.coach.FailureKind
import com.fittrack.domain.coach.ProposalStatus
import com.fittrack.domain.coach.RawProposal
import com.fittrack.domain.model.UnitSystem
import com.fittrack.ui.activity.LogActivityDialog
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.Banner
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.Tone
import com.fittrack.ui.navigation.appViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

data class CoachUiMessage(
    val m: CoachMessageEntity,
    val checked: List<Checked> = emptyList(),
    val dataUsed: List<String> = emptyList(),
    /** As the model sent them; used to describe proposals that are already settled. */
    val raw: List<RawProposal> = emptyList(),
)

data class CoachUiState(
    val loaded: Boolean = false,
    val conversationId: String? = null,
    val messages: List<CoachUiMessage> = emptyList(),
    val busy: Boolean = false,
    val status: CoachStatus? = null,
    val profile: ProfileEntity? = null,
    val exercises: Map<String, ExerciseEntity> = emptyMap(),
    val costMonth: Double = 0.0,
    val redFlag: Boolean = false,
)

sealed interface CoachEvent {
    data class Snack(val text: String, val plannedId: String? = null, val mealId: String? = null) : CoachEvent
    data class OpenSession(val id: String) : CoachEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class CoachViewModel(private val c: AppContainer, initialConversation: String?, initialTask: CoachTask) : ViewModel() {
    private val convId = MutableStateFlow(initialConversation)
    private val redFlag = MutableStateFlow(false)
    private val exercises = MutableStateFlow<Map<String, ExerciseEntity>>(emptyMap())
    /** The entry point's task applies to the first message; follow-ups are normal questions. */
    private var nextTask = initialTask
    val events = MutableSharedFlow<CoachEvent>(extraBufferCapacity = 4)

    init { viewModelScope.launch { exercises.value = c.catalog.map() } }

    private val messages = convId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else c.coach.messages(id) }
        .mapLatest { list -> list.map { ui(it) } }

    private suspend fun ui(m: CoachMessageEntity): CoachUiMessage {
        if (m.role != CoachRole.COACH) return CoachUiMessage(m)
        val reply = c.coach.parse(m.rawJson)
        return CoachUiMessage(m, c.coach.checked(m), reply?.dataUsed.orEmpty(), reply?.proposals.orEmpty())
    }

    val state: StateFlow<CoachUiState> = combine(
        combine(convId, messages, c.coach.busy) { id, msgs, busy -> Triple(id, msgs, id != null && id in busy) },
        combine(c.coach.status, c.profiles.profile, c.coach.costThisMonth()) { st, p, cost -> Triple(st, p, cost) },
        combine(redFlag, exercises) { r, ex -> r to ex },
    ) { (id, msgs, busy), (st, p, cost), (r, ex) ->
        CoachUiState(true, id, msgs, busy, st, p, ex, cost, r)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CoachUiState())

    fun consent(p: com.fittrack.data.coach.LlmProvider) = viewModelScope.launch { c.coach.consent(p) }

    fun send(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        if (CoachSafety.isRedFlag(t)) redFlag.value = true
        val task = nextTask
        nextTask = CoachTask.ANSWER
        viewModelScope.launch { convId.value = c.coach.send(convId.value, t, task) }
    }

    fun retry(noticeId: String) { c.coach.retry(noticeId) }

    fun newChat() {
        convId.value = null
        redFlag.value = false
        nextTask = CoachTask.ANSWER
    }

    fun draft(p: ActivityProposal): ActivityLogEntity = c.coach.draftActivity(p)

    /** Runs in the app scope so a half-applied change can't be cancelled by leaving the screen. */
    fun apply(messageId: String, index: Int, startNow: Boolean = false, activity: ActivityLogEntity? = null) {
        c.appScope.launch {
            val r = c.coach.apply(messageId, index, startNow, activity)
            events.emit(if (r.sessionId != null) CoachEvent.OpenSession(r.sessionId) else CoachEvent.Snack(r.message, r.plannedId, r.mealId))
        }
    }

    fun dismiss(messageId: String, index: Int) { viewModelScope.launch { c.coach.dismiss(messageId, index) } }
}

private fun usd(v: Double) = "$" + String.format(Locale.US, "%.2f", v)

private fun suggestions(task: CoachTask): List<String> = when (task) {
    CoachTask.PARSE_LOG -> listOf(
        "Walked 30 minutes after lunch", "Had 2 rotis, dal and bhindi for lunch", "Drank 500 ml of water", "Weighed 78.4 kg this morning",
    )
    CoachTask.PLAN_WORKOUT -> listOf("20-minute upper body", "Gentle mobility, 15 minutes", "Full body, 30 minutes")
    CoachTask.EXPLAIN, CoachTask.PHOTO_MEAL -> emptyList() // opened with the question already written
    CoachTask.ANSWER -> listOf(
        "Build me a 20-minute workout for today",
        "How did my last two weeks go?",
        "I walked 25 minutes after lunch",
        "Busy week ahead. What should I keep?",
    )
}

private fun placeholder(task: CoachTask) = when (task) {
    CoachTask.PARSE_LOG -> "Describe what you did or ate…"
    CoachTask.PLAN_WORKOUT -> "What kind of workout?"
    else -> "Ask your coach…"
}

@Composable
fun CoachScreen(
    conversationId: String?,
    prompt: String?,
    task: CoachTask,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    onHistory: () -> Unit,
    onOpenPlanned: (String) -> Unit,
    onOpenSession: (String) -> Unit,
    onOpenMeal: (String) -> Unit,
) {
    val vm = appViewModel { CoachViewModel(it, conversationId, task) }
    val s by vm.state.collectAsState()
    var input by rememberSaveable { mutableStateOf(prompt.orEmpty()) }
    var reviewing by remember { mutableStateOf<Triple<String, Int, ActivityLogEntity>?>(null) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    val unit = s.profile?.unitSystem ?: UnitSystem.METRIC
    val ready = s.status?.ready == true
    var consentFor by remember { mutableStateOf<String?>(null) }
    var reporting by remember { mutableStateOf<CoachMessageEntity?>(null) }
    val sendNow: (String) -> Unit = { text ->
        val st = s.status
        if (st != null && !st.consented) consentFor = text
        else { vm.send(text); input = ""; focus.clearFocus() }
    }
    val voice = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        val heard = r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!heard.isNullOrBlank()) input = (input.trimEnd() + " " + heard).trim()
    }

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is CoachEvent.OpenSession -> onOpenSession(e.id)
                is CoachEvent.Snack -> scope.launch {
                    val openable = e.plannedId != null || e.mealId != null
                    val r = snack.showSnackbar(
                        e.text, actionLabel = if (openable) "Open" else null,
                        duration = if (openable) SnackbarDuration.Long else SnackbarDuration.Short,
                    )
                    if (r == SnackbarResult.ActionPerformed) {
                        e.plannedId?.let(onOpenPlanned)
                        e.mealId?.let(onOpenMeal)
                    }
                }
            }
        }
    }
    // Same item count as the LazyColumn below; computed from state so it already includes the item just added.
    val itemCount = (if (!ready) 1 else 0) + (if (s.messages.isEmpty()) 1 else 0) + s.messages.size +
        (if (s.redFlag) 1 else 0) + (if (s.busy) 1 else 0) + 1
    LaunchedEffect(itemCount, s.messages.lastOrNull()?.m?.proposalStatus) {
        if (s.messages.isNotEmpty()) list.animateScrollToItem(itemCount - 1)
    }

    AppScaffold(
        title = "Coach",
        titleContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CoachAvatar(40.dp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("Coach", style = MaterialTheme.typography.titleMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(
                            if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline))
                        Spacer(Modifier.width(5.dp))
                        Muted(
                            when { !ready -> "Not connected"; s.busy -> "Typing…"; else -> "Online" },
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        },
        onBack = onBack,
        snackbarHost = { SnackbarHost(snack) },
        actions = {
            IconButton(onClick = onHistory) { Icon(Icons.Filled.History, "Past chats") }
            IconButton(onClick = { vm.newChat(); input = "" }) { Icon(Icons.Filled.AddComment, "New chat") }
            IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "Coach settings") }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextField(
                            value = input, onValueChange = { input = it }, enabled = ready,
                            placeholder = { Text(placeholder(task)) }, maxLines = 4, modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(28.dp),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                                disabledIndicatorColor = Color.Transparent,
                            ),
                            trailingIcon = {
                                // Voice input (spec §12.4 "user speaks or types"): Android's own speech recogniser fills the box for review.
                                IconButton(onClick = {
                                    val intent = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                        .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                        .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, placeholder(task))
                                    runCatching { voice.launch(intent) }.onFailure {
                                        scope.launch { snack.showSnackbar("Voice input isn't available on this phone.") }
                                    }
                                }, enabled = ready) { Icon(Icons.Filled.Mic, "Speak") }
                            },
                        )
                        Spacer(Modifier.width(8.dp))
                        FilledIconButton(
                            // Drop the keyboard so the reply and its suggestion cards are visible.
                            onClick = { sendNow(input) },
                            enabled = ready && !s.busy && input.isNotBlank(),
                            modifier = Modifier.size(52.dp),
                        ) { Icon(Icons.AutoMirrored.Filled.Send, "Send") }
                    }
                    Muted(
                        listOfNotNull(
                            s.status?.modelLabel,
                            if (ready) "≈ ${usd(s.costMonth)} this month" else null,
                            CoachSafety.FOOTER,
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                    )
                }
            }
        },
    ) { pad ->
        if (!s.loaded) return@AppScaffold
        LazyColumn(
            Modifier.fillMaxSize().padding(pad), state = list,
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!ready) item { SetupCard(s.status, onSettings) }
            if (s.messages.isEmpty()) {
                item { Intro(task, ready) { input = it } }
            }
            items(s.messages, key = { it.m.id }) { um ->
                when (um.m.role) {
                    CoachRole.USER -> UserBubble(um.m.text)
                    CoachRole.COACH -> CoachBubble(
                        um, s.exercises, unit,
                        onApply = { i, startNow -> vm.apply(um.m.id, i, startNow) },
                        onReview = { i, p -> reviewing = Triple(um.m.id, i, vm.draft(p)) },
                        onDismiss = { i -> vm.dismiss(um.m.id, i) },
                        onReport = { reporting = um.m },
                    )
                    CoachRole.NOTICE -> NoticeBubble(um.m, onRetry = { vm.retry(um.m.id) }, onSettings = onSettings)
                }
            }
            if (s.redFlag) item { Banner(CoachSafety.EMERGENCY_TEXT, Tone.WARNING, Icons.Filled.Warning) }
            if (s.busy) item { Thinking() }
            item { Spacer(Modifier.height(4.dp)) }
        }
    }

    reporting?.let { m ->
        ReportReplyDialog(m, onDone = { msg -> scope.launch { snack.showSnackbar(msg) } }, onDismiss = { reporting = null })
    }
    consentFor?.let { text ->
        s.status?.let { st ->
            CoachConsentDialog(st.provider, photo = false,
                onAgree = { vm.consent(st.provider); vm.send(text); input = ""; focus.clearFocus() },
                onDismiss = { consentFor = null })
        }
    }

    reviewing?.let { (messageId, index, draft) ->
        LogActivityDialog(
            unit, existing = draft, title = "Check and save",
            onSave = { vm.apply(messageId, index, activity = it) },
            onDismiss = { reviewing = null },
        )
    }
}

/** The coach's face: a sparkle on a green-to-violet disc. */
@Composable
fun CoachAvatar(size: androidx.compose.ui.unit.Dp) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(cs.primary, cs.secondary))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.AutoAwesome, null, tint = cs.onPrimary, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
private fun SetupCard(status: CoachStatus?, onSettings: () -> Unit) {
    AppCard(brush = heroBrush()) {
        Text(
            if (status?.enabled == false) "The coach is turned off" else "Connect the coach",
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(4.dp))
        Muted(
            if (status?.enabled == false) "Turn it on in coach settings. Everything else in the app works without it."
            else "Provider: ${status?.provider?.label ?: "not chosen"}. Add your API key and pick a model in coach settings; the key stays on this phone. " +
                "You can use Anthropic Claude, OpenAI, Google Gemini, OpenRouter, Groq, Mistral, DeepSeek, xAI or your own OpenAI-compatible server.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(12.dp))
        BigButton("Coach settings", onSettings)
    }
}

@Composable
private fun Intro(task: CoachTask, ready: Boolean, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CoachAvatar(72.dp)
        Spacer(Modifier.height(4.dp))
        Text(
            when (task) {
                CoachTask.PARSE_LOG -> "Tell me what you did or ate"
                CoachTask.PLAN_WORKOUT -> "What should we build?"
                CoachTask.EXPLAIN -> "Let's look at it together"
                CoachTask.ANSWER, CoachTask.PHOTO_MEAL -> "Ask about your training"
            },
            style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
        )
        Muted(
            "The coach sees your profile, plan, recent workouts, activity, check-ins, weight and food log. " +
                "It can suggest workouts, log activities and meals you describe, move sessions or adjust targets. Nothing changes until you tap to confirm.",
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 8.dp),
        )
        if (ready) {
            Spacer(Modifier.height(4.dp))
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                suggestions(task).forEach { s ->
                    Surface(
                        onClick = { onPick(s) }, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(s, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UserBubble(text: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Surface(color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp), modifier = Modifier.widthIn(max = 300.dp)) {
            Text(text, color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
        }
    }
}

@Composable
private fun CoachBubble(
    um: CoachUiMessage,
    exercises: Map<String, ExerciseEntity>,
    unit: UnitSystem,
    onApply: (Int, Boolean) -> Unit,
    onReview: (Int, ActivityProposal) -> Unit,
    onDismiss: (Int) -> Unit,
    onReport: () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            CoachAvatar(30.dp)
            Spacer(Modifier.width(8.dp))
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(22.dp, 22.dp, 22.dp, 6.dp)) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    CoachText(um.m.text)
                    if (um.dataUsed.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Muted("Based on: " + um.dataUsed.take(6).joinToString(" · "), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        Column(Modifier.padding(start = 38.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        um.checked.forEachIndexed { i, ch ->
            val status = um.m.proposalStatus.getOrNull(i)?.let { runCatching { ProposalStatus.valueOf(it) }.getOrNull() } ?: ProposalStatus.PENDING
            // Re-validation is for pending suggestions. Once applied, the data has changed (a moved session is now
            // "already on that day"), so a settled suggestion is shown from what was proposed.
            if (status != ProposalStatus.PENDING && ch is Checked.Rejected) SettledProposal(um.raw.getOrNull(i), status, unit)
            else ProposalCard(ch, status, exercises, unit, onApply = { startNow -> onApply(i, startNow) }, onReview = { p -> onReview(i, p) }, onDismiss = { onDismiss(i) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Muted(
                listOfNotNull(um.m.model?.let { CoachModels.label(it) }, if (um.m.costUsd > 0) "≈ ${usd(um.m.costUsd)}" else null).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 6.dp).weight(1f),
            )
            TextButton(onClick = onReport) {
                Icon(Icons.Filled.Flag, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(4.dp))
                Text("Report", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        }
    }
}

@Composable
private fun NoticeBubble(m: CoachMessageEntity, onRetry: () -> Unit, onSettings: () -> Unit) {
    val settingsKinds = setOf(FailureKind.NOT_CONFIGURED, FailureKind.LIMIT_REACHED, FailureKind.AUTH, FailureKind.BILLING, FailureKind.BAD_REQUEST)
    AppCard(containerColor = MaterialTheme.colorScheme.tertiaryContainer) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Spacer(Modifier.width(10.dp))
            Text(m.text, color = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (m.failure in settingsKinds) TextButton(onClick = onSettings) { Text("Settings") }
            if (m.failure != FailureKind.NOT_CONFIGURED && m.failure != FailureKind.LIMIT_REACHED) TextButton(onClick = onRetry) { Text("Retry") }
        }
    }
}

@Composable
private fun Thinking() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CoachAvatar(30.dp)
        Spacer(Modifier.width(8.dp))
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(22.dp, 22.dp, 22.dp, 6.dp)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Muted("Thinking…")
            }
        }
    }
}

/** Minimal formatting the coach is asked to use: paragraphs, "- " bullets and **bold**. */
@Composable
fun CoachText(text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        text.trim().lines().forEach { raw ->
            val line = raw.trimEnd()
            val trimmed = line.trimStart()
            when {
                line.isBlank() -> Spacer(Modifier.height(2.dp))
                trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ") -> Row {
                    Text("•", modifier = Modifier.padding(start = 2.dp, end = 8.dp))
                    Text(bold(trimmed.drop(2)), style = MaterialTheme.typography.bodyMedium)
                }
                trimmed.startsWith("#") -> Text(bold(trimmed.trimStart('#', ' ')), style = MaterialTheme.typography.titleSmall)
                else -> Text(bold(line), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private fun bold(s: String): AnnotatedString = buildAnnotatedString {
    s.split("**").forEachIndexed { i, part ->
        if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(part) } else append(part)
    }
}
