package com.fittrack.ui.nutrition

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fittrack.AppContainer
import com.fittrack.data.db.MealTemplateEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.data.prefs.AppSettings
import com.fittrack.domain.Units
import com.fittrack.domain.model.MealType
import com.fittrack.domain.nutrition.DayNutrition
import com.fittrack.domain.nutrition.MealWithItems
import com.fittrack.domain.nutrition.NutritionMath
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.SectionTitle
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.train.dateLabel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

data class NutritionState(
    val date: LocalDate = LocalDate.now(),
    val meals: List<MealWithItems> = emptyList(),
    val week: List<DayNutrition> = emptyList(),
    val profile: ProfileEntity? = null,
    val templates: List<MealTemplateEntity> = emptyList(),
    val settings: AppSettings = AppSettings(),
)

sealed interface NutritionEvent {
    data class Logged(val name: String, val mealId: String) : NutritionEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class NutritionViewModel(private val c: AppContainer, initial: LocalDate) : ViewModel() {
    private val date = MutableStateFlow(initial)
    val events = MutableSharedFlow<NutritionEvent>(extraBufferCapacity = 4)

    /** The selected day and the six before it, for the week strip. */
    private val range = date.flatMapLatest { d -> c.nutrition.meals(d.minusDays(6), d) }

    val state = combine(date, range, c.profiles.profile, c.nutrition.templates, c.settings.settings) { d, meals, p, t, s ->
        NutritionState(
            date = d, meals = meals.filter { it.meal.date == d }.sortedBy { it.meal.time },
            week = (0L..6L).map { NutritionMath.day(d.minusDays(it), meals) }, profile = p, templates = t, settings = s,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NutritionState(date = initial))

    fun setDate(d: LocalDate) { date.value = if (d.isAfter(LocalDate.now())) LocalDate.now() else d }

    fun logSaved(t: MealTemplateEntity) = viewModelScope.launch {
        val id = c.nutrition.logTemplate(t.id, date.value) ?: return@launch
        events.emit(NutritionEvent.Logged(t.name, id))
    }

    fun undo(mealId: String) = viewModelScope.launch { c.nutrition.deleteMeal(mealId) }
}

@Composable
fun NutritionScreen(
    initialDate: LocalDate?,
    onBack: () -> Unit,
    onMeal: (id: String, date: LocalDate?, type: MealType?) -> Unit,
    onPhoto: (LocalDate) -> Unit,
    onSettings: () -> Unit,
    onDescribe: (String) -> Unit,
) {
    val vm = appViewModel(key = "nutrition-$initialDate") { NutritionViewModel(it, initialDate ?: LocalDate.now()) }
    val s by vm.state.collectAsState()
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is NutritionEvent.Logged -> scope.launch {
                    val r = snack.showSnackbar("Logged ${e.name}", actionLabel = "Undo", duration = SnackbarDuration.Long)
                    if (r == SnackbarResult.ActionPerformed) vm.undo(e.mealId)
                }
            }
        }
    }
    val p = s.profile
    val today = LocalDate.now()

    AppScaffold(
        title = "Food",
        onBack = onBack,
        snackbarHost = { SnackbarHost(snack) },
        actions = { IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "Food settings") } },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { onMeal("new", s.date, null) }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Log meal") })
        },
    ) { pad ->
        p ?: return@AppScaffold
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.setDate(s.date.minusDays(1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous day") }
                    Text(dateLabel(s.date), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.setDate(s.date.plusDays(1)) }, enabled = s.date.isBefore(today)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next day")
                    }
                }
            }
            item {
                DayTotalsCard(s.week.firstOrNull() ?: NutritionMath.day(s.date, emptyList()), p,
                    title = if (s.date == today) "Today so far" else "Totals")
            }
            items(s.meals, key = { it.meal.id }) { m -> MealCard(m) { onMeal(m.meal.id, null, null) } }
            item {
                FilledTonalButton(onClick = { onPhoto(s.date) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.PhotoCamera, null); Spacer(Modifier.width(8.dp)); Text("Snap a meal: estimate from a photo")
                }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(MealType.BREAKFAST, MealType.LUNCH, MealType.SNACK, MealType.DINNER).forEach { t ->
                        OutlinedButton(onClick = { onMeal("new", s.date, t) }, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                            Text("+ ${t.label}")
                        }
                    }
                }
            }
            if (s.templates.isNotEmpty()) {
                item {
                    SectionTitle("Saved meals")
                    val day = when (s.date) {
                        today -> "now"
                        today.minusDays(1) -> "for yesterday"
                        else -> "for ${dateLabel(s.date)}"
                    }
                    Muted("Tap one to log it $day.", style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        s.templates.forEach { t ->
                            val kcal = NutritionMath.totalOfDrafts(t.items).kcal.roundToInt()
                            AssistChip(onClick = { vm.logSaved(t) }, label = { Text("${t.name} · $kcal kcal") })
                        }
                    }
                }
            }
            if (s.settings.coachEnabled) {
                item {
                    TextButton(onClick = {
                        val type = MealType.forHour(java.time.LocalTime.now().hour).label.lowercase()
                        onDescribe(
                            when (s.date) {
                                today -> "For $type I had "
                                today.minusDays(1) -> "Yesterday I ate "
                                else -> "On ${dateLabel(s.date)} I ate "
                            },
                        )
                    }) {
                        Icon(Icons.Filled.AutoAwesome, null); Spacer(Modifier.width(6.dp)); Text("Describe a meal to the coach")
                    }
                }
            }
            item { SectionTitle("Last 7 days") }
            items(s.week, key = { it.date.toString() }) { d -> WeekRow(d, p, selected = d.date == s.date) { vm.setDate(d.date) } }
            item {
                Muted("Food numbers are estimates from typical recipes and household measures. See Food settings for the assumptions.",
                    style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun WeekRow(d: DayNutrition, p: ProfileEntity, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(dateLabel(d.date), style = if (selected) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        val t = d.totals
        Muted(
            when {
                d.meals == 0 -> "–"
                d.itemCount == 0 -> "${d.meals} quick log" + if (d.meals == 1) "" else "s"
                else -> "${Units.grouped(t.kcal.roundToInt())} kcal · ${Units.num(t.proteinG, 0)} g protein" +
                    (p.proteinGoalG?.takeIf { t.proteinG >= it }?.let { " ✓" } ?: "")
            },
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
