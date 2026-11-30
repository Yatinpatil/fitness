package com.fittrack.ui.nutrition

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fittrack.AppContainer
import com.fittrack.data.db.FoodItemEntity
import com.fittrack.data.db.MealTemplateEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.data.prefs.AppSettings
import com.fittrack.data.seed.FoodSeed
import com.fittrack.domain.Units
import com.fittrack.domain.model.MetricType
import com.fittrack.domain.nutrition.NutritionMath
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.ConfirmDialog
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.NumberField
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.profile.SwitchRow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

data class NutritionSettingsState(
    val profile: ProfileEntity? = null,
    val settings: AppSettings = AppSettings(),
    val templates: List<MealTemplateEntity> = emptyList(),
    val customFoods: List<FoodItemEntity> = emptyList(),
    val builtInCount: Int = 0,
    val latestWeightKg: Double? = null,
)

class NutritionSettingsViewModel(private val c: AppContainer) : ViewModel() {
    val state = combine(
        c.profiles.profile, c.settings.settings, c.nutrition.templates, c.nutrition.foods, c.activity.metrics(MetricType.WEIGHT),
    ) { p, s, t, f, w ->
        NutritionSettingsState(p, s, t, f.filter { it.isCustom }, f.count { !it.isCustom }, w.firstOrNull()?.value)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NutritionSettingsState())

    fun setEnabled(v: Boolean) = viewModelScope.launch { c.settings.update { it.copy(nutritionEnabled = v) } }
    fun updateProfile(t: (ProfileEntity) -> ProfileEntity) = viewModelScope.launch { c.profiles.update(t) }
    fun deleteTemplate(id: String) = viewModelScope.launch { c.nutrition.deleteTemplate(id) }
    fun saveFood(f: FoodItemEntity) = viewModelScope.launch { c.nutrition.saveCustomFood(f) }
    fun deleteFood(id: String) = viewModelScope.launch { c.nutrition.deleteCustomFood(id) }
}

@Composable
fun NutritionSettingsScreen(onBack: () -> Unit) {
    val vm = appViewModel { NutritionSettingsViewModel(it) }
    val s by vm.state.collectAsState()
    var editing by remember { mutableStateOf<FoodItemEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleteTemplate by remember { mutableStateOf<MealTemplateEntity?>(null) }

    AppScaffold("Food settings", onBack = onBack) { pad ->
        val p = s.profile ?: return@AppScaffold
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AppCard {
                SwitchRow("Food logging", "Shows Food on Home and Activity, and lets the coach read your meals. Turning it off keeps what you've logged.",
                    s.settings.nutritionEnabled, vm::setEnabled)
            }
            AppCard {
                Text("Daily targets (optional)", style = MaterialTheme.typography.titleMedium)
                Muted("Leave blank for no target. Logging works fine without any.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                // Local text so typing isn't interrupted; each change is saved.
                var protein by remember { mutableStateOf(p.proteinGoalG?.toString() ?: "") }
                var kcal by remember { mutableStateOf(p.calorieGoal?.toString() ?: "") }
                var fv by remember { mutableStateOf(p.fruitVegGoal?.toString() ?: "") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(protein, { v -> protein = v; vm.updateProfile { it.copy(proteinGoalG = v.toIntOrNull()?.takeIf { n -> n in 1..400 }) } },
                        "Protein", Modifier.weight(1f), decimal = false, suffix = "g")
                    NumberField(kcal, { v -> kcal = v; vm.updateProfile { it.copy(calorieGoal = v.toIntOrNull()?.takeIf { n -> n in 500..6000 }) } },
                        "Calories", Modifier.weight(1f), decimal = false, suffix = "kcal")
                }
                NumberField(fv, { v -> fv = v; vm.updateProfile { it.copy(fruitVegGoal = v.toIntOrNull()?.takeIf { n -> n in 1..15 }) } },
                    "Fruit & veg servings", Modifier.fillMaxWidth(), decimal = false)
                val w = s.latestWeightKg
                Muted(
                    "A common protein range for active adults is about 1.2–1.6 g per kg of body weight a day" +
                        (w?.let { " (about ${(it * 1.2).roundToInt()}–${(it * 1.6).roundToInt()} g at your latest ${Units.formatWeight(it, p.unitSystem)})" } ?: "") +
                        ". Five or more fruit and veg servings a day is a common guideline. These are general figures, not advice for you; " +
                        "check with a doctor or dietitian if you have a medical condition.",
                    style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp),
                )
            }
            AppCard {
                Text("Saved meals", style = MaterialTheme.typography.titleMedium)
                if (s.templates.isEmpty()) Muted("Save a meal from its ⋮ menu to log it again in one tap.", style = MaterialTheme.typography.bodySmall)
                s.templates.forEach { t ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                            Text(t.name)
                            Muted(t.items.joinToString(", ") { NutritionMath.itemLabel(it.name, it.quantity, it.unit) } +
                                " · ${NutritionMath.totalOfDrafts(t.items).kcal.roundToInt()} kcal", style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { deleteTemplate = t }) { Icon(Icons.Filled.Close, "Delete ${t.name}") }
                    }
                }
            }
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("My foods", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(4.dp)); Text("Add") }
                }
                if (s.customFoods.isEmpty()) Muted("Add packaged foods from their label, or your own recipes.", style = MaterialTheme.typography.bodySmall)
                s.customFoods.forEach { f ->
                    Column(Modifier.fillMaxWidth().clickable { editing = f }.padding(vertical = 6.dp)) {
                        Text(f.name)
                        Muted(foodSubtitle(f), style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                }
            }
            AppCard {
                Text("About the food data", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text("${s.builtInCount} built-in foods · updated ${FoodSeed.UPDATED.format(DateTimeFormatter.ofPattern("d MMM yyyy"))}",
                    style = MaterialTheme.typography.bodyMedium)
                Muted(FoodSeed.ABOUT, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                Muted("Serving assumptions: " + FoodSeed.SERVING_ASSUMPTIONS, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                Muted("Photo-based estimates aren't available. Foods you add yourself are marked “Mine”.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
    if (adding) CustomFoodDialog(onSave = vm::saveFood, onDismiss = { adding = false })
    editing?.let { f -> CustomFoodDialog(existing = f, onSave = vm::saveFood, onDelete = { vm.deleteFood(f.id) }, onDismiss = { editing = null }) }
    deleteTemplate?.let { t ->
        ConfirmDialog("Delete “${t.name}”?", "Meals you already logged from it stay in your log.", "Delete",
            onConfirm = { vm.deleteTemplate(t.id) }, onDismiss = { deleteTemplate = null }, destructive = true)
    }
}
