package com.fittrack.ui.coach

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fittrack.AppContainer
import com.fittrack.data.coach.CoachModels
import com.fittrack.data.coach.LlmProvider
import com.fittrack.data.coach.endpoint
import com.fittrack.data.coach.llmProvider
import com.fittrack.data.coach.withEndpoint
import com.fittrack.data.db.CoachConversationEntity
import com.fittrack.data.prefs.AppSettings
import com.fittrack.data.prefs.CoachKeyStore
import com.fittrack.data.prefs.LlmEndpoint
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.ChipSelector
import com.fittrack.ui.components.ConfirmDialog
import com.fittrack.ui.components.EmptyState
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.NumberField
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.profile.SwitchRow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class CoachSettingsState(
    val settings: AppSettings = AppSettings(),
    /** Key for the selected provider. */
    val apiKey: String? = null,
    val requestsToday: Int = 0,
    val costMonth: Double = 0.0,
)

@OptIn(ExperimentalCoroutinesApi::class)
class CoachSettingsViewModel(private val c: AppContainer) : ViewModel() {
    private val key = c.settings.settings.flatMapLatest { s -> c.coach.apiKey(s.llmProvider) }

    val state = combine(c.settings.settings, key, c.coach.requestsToday(), c.coach.costThisMonth()) { s, k, n, cost ->
        CoachSettingsState(s, k, n, cost)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CoachSettingsState())

    /** null = not tested; Pair(ok, message). */
    val test = MutableStateFlow<Pair<Boolean, String>?>(null)
    val testing = MutableStateFlow(false)

    /** Non-null while the model picker is open. */
    val models = MutableStateFlow<List<String>?>(null)
    val loadingModels = MutableStateFlow(false)
    val modelsError = MutableStateFlow<String?>(null)

    private fun clearChecks() { test.value = null; modelsError.value = null }

    fun update(t: (AppSettings) -> AppSettings) = viewModelScope.launch { c.settings.update(t) }

    fun setProvider(p: LlmProvider) = viewModelScope.launch { c.settings.update { it.copy(coachProvider = p.id) }; clearChecks() }

    fun setEndpoint(p: LlmProvider, t: (LlmEndpoint) -> LlmEndpoint) = viewModelScope.launch {
        c.settings.update { s -> s.withEndpoint(p, t(s.endpoint(p))) }
        test.value = null
    }

    fun setKey(p: LlmProvider, k: String?) = viewModelScope.launch { c.coach.setApiKey(p, k); clearChecks() }

    fun testConnection() = viewModelScope.launch {
        testing.value = true
        val r = c.coach.provider.testConnection()
        test.value = r.fold({ true to it }, { false to (it.message ?: "Failed") })
        testing.value = false
    }

    fun loadModels() = viewModelScope.launch {
        loadingModels.value = true
        modelsError.value = null
        c.coach.provider.listModels().fold({ models.value = it }, { modelsError.value = it.message ?: "Couldn't load models." })
        loadingModels.value = false
    }

    fun closeModels() { models.value = null }

    fun deleteAllChats() = viewModelScope.launch { c.coach.deleteAllConversations() }
}

private fun usd(v: Double) = "$" + String.format(Locale.US, "%.2f", v)

private val localHosts = setOf("localhost", "127.0.0.1", "10.0.2.2")
private fun httpHost(u: String) = u.removePrefix("http://").substringBefore('/').substringBefore(':')

/** HTTPS anywhere; plain http only to this phone itself (the app blocks unencrypted traffic elsewhere). */
private fun validUrl(u: String) = u.isEmpty() || u.startsWith("https://") || (u.startsWith("http://") && httpHost(u) in localHosts)

private fun httpWarning(u: String): String? =
    if (u.startsWith("http://") && httpHost(u) !in localHosts) "Use https://. Plain http is only allowed to a server on this phone (http://localhost)." else null

private fun priceText(v: Double?) = v?.let { String.format(Locale.US, "%.4f", it).trimEnd('0').trimEnd('.') } ?: ""

@Composable
fun CoachSettingsScreen(onBack: () -> Unit) {
    val vm = appViewModel { CoachSettingsViewModel(it) }
    val st by vm.state.collectAsState()
    val test by vm.test.collectAsState()
    val testing by vm.testing.collectAsState()
    val models by vm.models.collectAsState()
    val loadingModels by vm.loadingModels.collectAsState()
    val modelsError by vm.modelsError.collectAsState()
    val s = st.settings
    val p = s.llmProvider
    val ep = s.endpoint(p)
    var keyInput by remember(p) { mutableStateOf("") }
    var replacing by remember(p) { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmRemoveKey by remember { mutableStateOf(false) }
    val canCall = st.apiKey != null || !p.keyRequired

    AppScaffold("Coach settings", onBack = onBack) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppCard {
                SwitchRow("Use the AI coach", "Answers questions, builds workouts, logs what you describe and estimates meals from photos. Needs internet.",
                    s.coachEnabled) { v -> vm.update { it.copy(coachEnabled = v) } }
            }

            AppCard {
                Text("AI provider", style = MaterialTheme.typography.titleMedium)
                Muted("Keys and models are saved per provider, so you can switch back and forth.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                ChipSelector(LlmProvider.entries, setOf(p), { it.label }, { vm.setProvider(it) })
            }

            AppCard {
                if (p == LlmProvider.CUSTOM) {
                    Text("Server", style = MaterialTheme.typography.titleMedium)
                    var url by remember(p, ep.baseUrl) { mutableStateOf(ep.baseUrl) }
                    OutlinedTextField(
                        value = url, onValueChange = { url = it.trim() }, singleLine = true, label = { Text("Server address") },
                        placeholder = { Text("https://my-server.example.com/v1") }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Muted(httpWarning(url) ?: "The part before /chat/completions, usually ending in /v1.",
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = { vm.setEndpoint(p) { it.copy(baseUrl = url) } }, enabled = url != ep.baseUrl && validUrl(url)) { Text("Save") }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Text(if (p.keyRequired) "${p.label} API key" else "API key (optional)", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                val key = st.apiKey
                if (key != null && !replacing) {
                    Text(CoachKeyStore.masked(key), style = MaterialTheme.typography.bodyLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { replacing = true; keyInput = "" }) { Text("Replace") }
                        TextButton(onClick = { confirmRemoveKey = true }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                    }
                } else {
                    OutlinedTextField(
                        value = keyInput, onValueChange = { keyInput = it.trim() }, singleLine = true,
                        label = { Text(p.keyHint) }, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Button(onClick = { vm.setKey(p, keyInput); replacing = false; keyInput = "" },
                            enabled = keyInput.length >= if (p.keyRequired) 16 else 1) { Text("Save key") }
                        if (replacing) TextButton(onClick = { replacing = false }) { Text("Cancel") }
                    }
                }
                Muted(
                    p.keyHelp + " The key is stored only on this phone and isn't in backups or exports." +
                        if (p == LlmProvider.CUSTOM) "" else " Usage is billed to your ${p.label} account.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp),
                )
                if (canCall) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                        OutlinedButton(onClick = { vm.testConnection() }, enabled = !testing) { Text(if (testing) "Checking…" else "Test connection") }
                    }
                    test?.let { (ok, msg) ->
                        Text(msg, style = MaterialTheme.typography.bodySmall,
                            color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }

            AppCard {
                Text("Model", style = MaterialTheme.typography.titleMedium)
                if (p == LlmProvider.ANTHROPIC) {
                    CoachModels.options.forEach { o ->
                        Row(Modifier.fillMaxWidth().clickable { vm.update { it.copy(coachModel = o.id) } }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = s.coachModel == o.id, onClick = { vm.update { it.copy(coachModel = o.id) } })
                            Column {
                                Text(o.label)
                                Muted(o.blurb, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                } else {
                    var model by remember(p, ep.model) { mutableStateOf(ep.model) }
                    OutlinedTextField(
                        value = model, onValueChange = { model = it.trim() }, singleLine = true, label = { Text("Model name") },
                        placeholder = { Text("Choose below or type it") }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        OutlinedButton(onClick = { vm.loadModels() }, enabled = canCall && !loadingModels) {
                            Text(if (loadingModels) "Loading…" else "Choose from your account")
                        }
                        if (model != ep.model) TextButton(onClick = { vm.setEndpoint(p) { it.copy(model = model) } }) { Text("Save") }
                    }
                    modelsError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp)) }
                    Muted(
                        if (!p.photos) "Photo meal estimates aren't available with ${p.label}; everything else works."
                        else "For photo meal estimates, pick a model that accepts images. A capable model gives better plans; small local models may struggle with the reply format.",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp),
                    )
                }
                if (p == LlmProvider.ANTHROPIC || p.effort) {
                    Spacer(Modifier.height(8.dp))
                    Text("Thinking depth", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    val depths = listOf("low" to "Quick", "medium" to "Balanced", "high" to "Thorough")
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        depths.forEachIndexed { i, (id, label) ->
                            SegmentedButton(
                                selected = s.coachEffort == id, onClick = { vm.update { it.copy(coachEffort = id) } },
                                shape = SegmentedButtonDefaults.itemShape(i, depths.size),
                            ) { Text(label) }
                        }
                    }
                    Muted("Deeper thinking gives more careful answers but is slower and costs more." +
                        if (p == LlmProvider.OPENAI) " Used by reasoning models; ignored by others." else "",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                }
            }

            AppCard {
                Text("Spending limits", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                var daily by remember(s.coachDailyLimit) { mutableStateOf(s.coachDailyLimit.toString()) }
                var budget by remember(s.coachMonthlyBudgetUsd) { mutableStateOf(String.format(Locale.US, "%.2f", s.coachMonthlyBudgetUsd).trimEnd('0').trimEnd('.')) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(daily, { v -> daily = v; v.toIntOrNull()?.takeIf { it in 1..500 }?.let { n -> vm.update { it.copy(coachDailyLimit = n) } } },
                        "Messages per day", Modifier.weight(1f), decimal = false)
                    NumberField(budget, { v -> budget = v; v.toDoubleOrNull()?.takeIf { it in 0.5..500.0 }?.let { d -> vm.update { it.copy(coachMonthlyBudgetUsd = d) } } },
                        "Monthly budget", Modifier.weight(1f), suffix = "USD")
                }
                if (p != LlmProvider.ANTHROPIC) {
                    Spacer(Modifier.height(8.dp))
                    Text(if (p == LlmProvider.CUSTOM) "Prices (optional)" else "${p.label} prices (optional)", style = MaterialTheme.typography.titleSmall)
                    var pin by remember(p, ep.priceInPerM) { mutableStateOf(priceText(ep.priceInPerM)) }
                    var pout by remember(p, ep.priceOutPerM) { mutableStateOf(priceText(ep.priceOutPerM)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                        NumberField(pin, { v -> pin = v; vm.setEndpoint(p) { it.copy(priceInPerM = v.toDoubleOrNull()) } },
                            "Input", Modifier.weight(1f), suffix = "$/1M")
                        NumberField(pout, { v -> pout = v; vm.setEndpoint(p) { it.copy(priceOutPerM = v.toDoubleOrNull()) } },
                            "Output", Modifier.weight(1f), suffix = "$/1M")
                    }
                    Muted(
                        if (p == LlmProvider.OPENROUTER) "OpenRouter reports each request's real cost, so you can leave these empty."
                        else if (p == LlmProvider.CUSTOM) "Only for paid gateways, in US dollars per million tokens. A server you run yourself costs nothing; leave these empty."
                        else "From ${p.label}'s price page, in US dollars per million tokens. Leave empty and cost isn't counted; the daily message limit still applies.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text("Today: ${st.requestsToday} of ${s.coachDailyLimit} messages · This month ≈ ${usd(st.costMonth)} of ${usd(s.coachMonthlyBudgetUsd)}",
                    style = MaterialTheme.typography.bodyMedium)
                Muted(
                    if (p == LlmProvider.ANTHROPIC) "Estimated from token counts at list prices. Your Anthropic console shows the exact bill."
                    else "Estimated from token counts. Your provider's dashboard shows the exact bill.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            AppCard {
                Text("What the coach sees", style = MaterialTheme.typography.titleMedium)
                Muted(
                    "With each message: your goals, schedule, equipment and restrictions; the exercises that fit them; this and next week's plan; " +
                        "workouts and activity from the last two weeks (plus 4-week averages); check-ins and sleep from the last week; recent weight; your goals; " +
                        "habits and water today; and, when food logging is on, the food list and your meals from the last week. " +
                        "Meal photos are sent only when you ask for a photo estimate. Everything goes only to the provider you picked above. " +
                        "Your name isn't sent. The app checks every suggestion against your restrictions and equipment, and nothing changes until you confirm it.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            AppCard {
                Text("Chats", style = MaterialTheme.typography.titleMedium)
                Muted("Changes you applied and usage totals are kept even if you delete chats.", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { confirmDelete = true }) { Text("Delete all chats", color = MaterialTheme.colorScheme.error) }
            }

            if (p != LlmProvider.CUSTOM) {
                AppCard {
                    Text("Advanced", style = MaterialTheme.typography.titleMedium)
                    var url by remember(p, ep.baseUrl) { mutableStateOf(ep.baseUrl) }
                    OutlinedTextField(
                        value = url, onValueChange = { url = it.trim() }, singleLine = true, label = { Text("${p.label} API address") },
                        placeholder = { Text(p.defaultBaseUrl) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Muted(httpWarning(url) ?: "Leave empty unless you route requests through your own proxy or gateway.",
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = { vm.setEndpoint(p) { it.copy(baseUrl = url) } }, enabled = url != ep.baseUrl && validUrl(url)) { Text("Save") }
                    }
                }
            }
        }
    }
    models?.let { list ->
        ModelPicker(list, ep.model, onPick = { m -> vm.setEndpoint(p) { it.copy(model = m) }; vm.closeModels() }, onDismiss = vm::closeModels)
    }
    if (confirmDelete) ConfirmDialog("Delete all chats?", "Every coach conversation is removed from this phone.", "Delete",
        onConfirm = { vm.deleteAllChats() }, onDismiss = { confirmDelete = false }, destructive = true)
    if (confirmRemoveKey) ConfirmDialog("Remove ${p.label} API key?", "The coach stops working with ${p.label} until you add a key again.", "Remove",
        onConfirm = { vm.setKey(p, null) }, onDismiss = { confirmRemoveKey = false }, destructive = true)
}

/** Searchable list of the models a key can use. */
@Composable
private fun ModelPicker(models: List<String>, current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val shown = models.filter { q.isBlank() || q.lowercase() in it.lowercase() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a model") },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, singleLine = true, label = { Text("Search ${models.size} models") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(shown, key = { it }) { m ->
                        Row(Modifier.fillMaxWidth().clickable { onPick(m) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = m == current, onClick = { onPick(m) })
                            Spacer(Modifier.width(4.dp))
                            Text(m, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (shown.isEmpty()) Muted("No match. Close this and type the name instead.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

// ---------------------------------------------------------------------------------------------- history

class CoachHistoryViewModel(private val c: AppContainer) : ViewModel() {
    val conversations = c.coach.conversations.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    fun delete(id: String) = viewModelScope.launch { c.coach.deleteConversation(id) }
}

private val historyFmt = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.ENGLISH)

@Composable
fun CoachHistoryScreen(onBack: () -> Unit, onOpen: (String) -> Unit, onNew: () -> Unit) {
    val vm = appViewModel { CoachHistoryViewModel(it) }
    val list by vm.conversations.collectAsState()
    var deleting by remember { mutableStateOf<CoachConversationEntity?>(null) }
    AppScaffold("Past chats", onBack = onBack, actions = { IconButton(onClick = onNew) { Icon(Icons.Filled.AddComment, "New chat") } }) { pad ->
        val items = list ?: return@AppScaffold
        if (items.isEmpty()) {
            EmptyState(Icons.Filled.Forum, "No chats yet", "Conversations with the coach show up here.", Modifier.padding(pad))
            return@AppScaffold
        }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(vertical = 8.dp)) {
            items(items, key = { it.id }) { conv ->
                Row(Modifier.fillMaxWidth().clickable { onOpen(conv.id) }.padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Forum, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(conv.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                        Muted(conv.updatedAt.atZone(ZoneId.systemDefault()).format(historyFmt), style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { deleting = conv }) { Icon(Icons.Filled.Delete, "Delete chat") }
                }
                HorizontalDivider()
            }
        }
    }
    deleting?.let { conv ->
        ConfirmDialog("Delete this chat?", "\"${conv.title}\" is removed from this phone.", "Delete",
            onConfirm = { vm.delete(conv.id) }, onDismiss = { deleting = null }, destructive = true)
    }
}
