package com.fittrack.ui.nutrition

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.fittrack.data.repo.PhotoDraft
import com.fittrack.domain.nutrition.Confidence
import com.fittrack.ui.components.Banner
import com.fittrack.ui.components.Tone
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.fittrack.data.db.MealItemDraft
import com.fittrack.data.db.MealLogEntity
import com.fittrack.data.db.MealTemplateEntity
import com.fittrack.data.db.newId
import com.fittrack.domain.Units
import com.fittrack.domain.model.DataSource
import com.fittrack.domain.model.MealType
import com.fittrack.domain.nutrition.NutritionMath
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.ChipSelector
import com.fittrack.ui.components.ConfirmDialog
import com.fittrack.ui.components.DatePickerDialogField
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.SectionTitle
import com.fittrack.ui.components.StatRow
import com.fittrack.ui.components.Stepper
import com.fittrack.ui.components.TimePickerDialog
import com.fittrack.ui.navigation.appViewModel
import com.fittrack.ui.profile.FieldLabel
import com.fittrack.ui.profile.formatTime
import com.fittrack.ui.train.dateLabel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt

data class MealDraft(
    val id: String = newId(),
    val type: MealType,
    val customName: String = "",
    val date: LocalDate,
    val time: LocalTime,
    val quality: Int? = null,
    val proteinServings: Int? = null,
    val fruitVegServings: Int? = null,
    val notes: String = "",
    val items: List<MealItemDraft> = emptyList(),
    val source: DataSource = DataSource.MANUAL,
    val createdAt: Instant = Instant.now(),
    val photoPath: String? = null,
) {
    val hasContent: Boolean get() = items.isNotEmpty() || quality != null || (proteinServings ?: 0) > 0 ||
        (fruitVegServings ?: 0) > 0 || notes.isNotBlank()
}

data class MealEditorState(
    val existing: Boolean = false,
    val draft: MealDraft? = null,
    val foods: List<FoodItemEntity> = emptyList(),
    val recentIds: List<String> = emptyList(),
    val templates: List<MealTemplateEntity> = emptyList(),
    val photo: Bitmap? = null,
    /** Set while reviewing a fresh photo estimate. */
    val photoInfo: PhotoInfo? = null,
)

data class PhotoInfo(val kcalLow: Int, val kcalHigh: Int, val uncertainty: String)

class MealEditorViewModel(
    private val c: AppContainer, private val id: String, private val date: LocalDate?, private val type: MealType?,
) : ViewModel() {
    private val draft = MutableStateFlow<MealDraft?>(null)
    private val existing = MutableStateFlow(false)
    private val photo = MutableStateFlow<Bitmap?>(null)
    private val photoInfo = MutableStateFlow<PhotoInfo?>(null)
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)

    val state = combine(
        combine(draft, existing, photo, photoInfo) { d, ex, ph, pi -> listOf(d, ex, ph, pi) },
        c.nutrition.foods, c.nutrition.recentFoodIds, c.nutrition.templates,
    ) { (d, ex, ph, pi), f, r, t ->
        MealEditorState(ex as Boolean, d as MealDraft?, f, r, t, ph as Bitmap?, pi as PhotoInfo?)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MealEditorState())

    /** Adds a photo estimate handed over by the photo screen. */
    private suspend fun consume(p: PhotoDraft) {
        val d = draft.value ?: return
        val fresh = !existing.value && d.items.isEmpty()
        var path = d.photoPath
        if (p.photoPath != null) {
            if (path == null) path = p.photoPath else c.nutrition.photos.delete(p.photoPath) // one photo per meal: keep the first
        }
        draft.value = d.copy(
            items = d.items + p.items, photoPath = path,
            type = if (fresh) p.type ?: d.type else d.type,
            date = if (fresh) p.date ?: d.date else d.date,
        )
        photoInfo.value = PhotoInfo(p.kcalLow, p.kcalHigh, p.uncertainty)
        path?.let { photo.value = c.nutrition.photos.thumbnail(it, 1080) }
    }

    init {
        viewModelScope.launch {
            loadDraft()
            draft.value?.photoPath?.let { photo.value = c.nutrition.photos.thumbnail(it, 1080) }
            c.nutrition.pendingPhoto.collect { if (it != null) c.nutrition.takePhoto()?.let { p -> consume(p) } }
        }
    }

    private suspend fun loadDraft() {
        run {
            val m = if (id != "new") c.nutrition.meal(id) else null
            if (m != null) {
                existing.value = true
                draft.value = MealDraft(
                    id = m.meal.id, type = m.meal.type, customName = m.meal.customName.orEmpty(), date = m.meal.date, time = m.meal.time,
                    quality = m.meal.quality, proteinServings = m.meal.proteinServings, fruitVegServings = m.meal.fruitVegServings,
                    notes = m.meal.notes, items = m.items.map(NutritionMath::toDraft), source = m.meal.source, createdAt = m.meal.createdAt,
                    photoPath = m.meal.photoPath,
                )
            } else {
                val today = LocalDate.now()
                val d = date ?: today
                val now = LocalTime.now().withSecond(0).withNano(0)
                // Past days default to a typical time for the chosen meal, today to now.
                val time = if (d == today) now else NutritionMath.typicalTime(type ?: MealType.LUNCH)
                draft.value = MealDraft(type = type ?: MealType.forHour(time.hour), date = d, time = time)
            }
        }
    }

    fun update(t: (MealDraft) -> MealDraft) { draft.value = draft.value?.let(t) }

    fun addFood(f: FoodItemEntity, qty: Double, unit: String) {
        val item = NutritionMath.draft(f, qty, unit) ?: return
        update { it.copy(items = it.items + item) }
    }

    fun replaceItem(index: Int, f: FoodItemEntity?, qty: Double, unit: String) = update { d ->
        val old = d.items.getOrNull(index) ?: return@update d
        val next = f?.let { NutritionMath.draft(it, qty, unit) } ?: NutritionMath.rescale(old, qty)
        d.copy(items = d.items.toMutableList().also { it[index] = next })
    }

    fun removeItem(index: Int) = update { d -> d.copy(items = d.items.filterIndexed { i, _ -> i != index }) }

    fun addSaved(t: MealTemplateEntity) = viewModelScope.launch {
        val items = c.nutrition.refreshed(t.items)
        update { d -> d.copy(items = d.items + items, type = if (d.items.isEmpty() && t.type != null) t.type else d.type) }
    }

    fun toggleFavorite(id: String) = viewModelScope.launch { c.nutrition.toggleFavorite(id) }

    fun saveCustomFood(f: FoodItemEntity, then: (FoodItemEntity) -> Unit) = viewModelScope.launch {
        c.nutrition.saveCustomFood(f)
        then(c.nutrition.food(f.id) ?: f)
    }

    fun save(onDone: () -> Unit) = viewModelScope.launch {
        val d = draft.value ?: return@launch
        if (!d.hasContent) return@launch
        c.nutrition.saveMeal(
            MealLogEntity(
                id = d.id, date = d.date, time = d.time, type = d.type,
                customName = d.customName.trim().takeIf { d.type == MealType.OTHER && it.isNotEmpty() },
                quality = d.quality, proteinServings = d.proteinServings?.takeIf { it > 0 },
                fruitVegServings = d.fruitVegServings?.takeIf { it > 0 }, notes = d.notes.trim(), source = d.source, createdAt = d.createdAt,
                photoPath = d.photoPath,
            ),
            d.items,
        )
        onDone()
    }

    fun delete(onDone: () -> Unit) = viewModelScope.launch { draft.value?.let { c.nutrition.deleteMeal(it.id) }; onDone() }

    fun saveAsTemplate(name: String) = viewModelScope.launch {
        val d = draft.value ?: return@launch
        if (d.items.isEmpty() || name.isBlank()) return@launch
        c.nutrition.saveTemplate(name, d.type, d.items)
        messages.emit("Saved “${name.trim()}”. Log it again in one tap from Food.")
    }
}

private sealed interface Portion {
    data class New(val food: FoodItemEntity) : Portion
    data class Edit(val index: Int, val item: MealItemDraft, val food: FoodItemEntity?) : Portion
}

@Composable
fun MealEditorScreen(id: String, date: LocalDate?, type: MealType?, onBack: () -> Unit, onPhoto: (LocalDate, MealType) -> Unit) {
    val vm = appViewModel(key = "meal-$id-$date-$type") { MealEditorViewModel(it, id, date, type) }
    val s by vm.state.collectAsState()
    val snack = remember { SnackbarHostState() }
    var picker by remember { mutableStateOf(false) }
    var portion by remember { mutableStateOf<Portion?>(null) }
    var creating by remember { mutableStateOf<String?>(null) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.messages.collect { snack.showSnackbar(it) } }
    val d = s.draft
    val foodsById = remember(s.foods) { s.foods.associateBy { it.id } }

    AppScaffold(
        title = if (s.existing) "Edit meal" else "Log meal",
        onBack = onBack,
        snackbarHost = { SnackbarHost(snack) },
        actions = {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Save as a saved meal") }, enabled = d?.items?.isNotEmpty() == true,
                        onClick = { menu = false; naming = true })
                    if (s.existing) DropdownMenuItem(text = { Text("Delete meal") }, onClick = { menu = false; askDelete = true })
                }
            }
        },
        bottomBar = {
            Button(
                onClick = { vm.save(onBack) }, enabled = d?.hasContent == true,
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp),
            ) { Text("Save") }
        },
    ) { pad ->
        d ?: return@AppScaffold
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            s.photo?.let { bmp ->
                item {
                    Image(bmp.asImageBitmap(), "Meal photo", contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(16.dp)))
                }
            }
            s.photoInfo?.let { info ->
                item {
                    Banner(
                        "Estimated from a photo: likely ${Units.grouped(info.kcalLow)}–${Units.grouped(info.kcalHigh)} kcal. " +
                            (info.uncertainty.ifBlank { "A photo can't show oil, ghee or sugar." }) + " Check the amounts before saving.",
                        Tone.WARNING,
                    )
                }
            }
            item {
                ChipSelector(MealType.entries, setOf(d.type), { it.label }, { t -> vm.update { it.copy(type = t) } })
                if (d.type == MealType.OTHER) {
                    OutlinedTextField(d.customName, { v -> vm.update { it.copy(customName = v) } }, label = { Text("Name (e.g. Pre-workout)") },
                        singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                    OutlinedButton(onClick = { pickDate = true }) { Text(dateLabel(d.date)) }
                    OutlinedButton(onClick = { pickTime = true }) { Text(formatTime(d.time)) }
                }
            }
            item { SectionTitle("What you ate") }
            if (d.items.isEmpty()) {
                item { Muted("Add foods to get an estimate, or skip them and use the quick log below. Either is fine.", style = MaterialTheme.typography.bodySmall) }
            }
            itemsIndexed(d.items) { i, item ->
                Row(
                    Modifier.fillMaxWidth().clickable { portion = Portion.Edit(i, item, item.foodId?.let(foodsById::get)) }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.bodyLarge)
                        Muted("${NutritionMath.quantityLabel(item.quantity, item.unit)} · ${NutritionMath.nutrientsOf(item).short()}",
                            style = MaterialTheme.typography.bodySmall)
                        item.photoConfidence?.let { conf ->
                            Muted("From photo · ${Confidence.parse(conf).label.lowercase()} confidence" +
                                if (item.foodId == null) " · AI estimate" else "", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    IconButton(onClick = { vm.removeItem(i) }) { Icon(Icons.Filled.Close, "Remove ${item.name}") }
                }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { picker = true }) {
                        Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("Add food")
                    }
                    OutlinedButton(onClick = { onPhoto(d.date, d.type) }) {
                        Icon(Icons.Filled.PhotoCamera, null); Spacer(Modifier.width(6.dp)); Text("From a photo")
                    }
                }
                if (s.templates.isNotEmpty()) {
                    FieldLabel("From saved meals")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        s.templates.take(8).forEach { t -> AssistChip(onClick = { vm.addSaved(t) }, label = { Text(t.name) }) }
                    }
                }
            }
            if (d.items.isNotEmpty()) {
                item {
                    val n = NutritionMath.totalOfDrafts(d.items)
                    AppCard {
                        StatRow(listOf(
                            "kcal" to Units.grouped(n.kcal.roundToInt()), "protein" to "${Units.num(n.proteinG, 0)} g",
                            "carbs" to "${Units.num(n.carbsG, 0)} g", "fat" to "${Units.num(n.fatG, 0)} g",
                        ))
                        Muted("Estimate for this meal.", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            item {
                AppCard {
                    Text("Quick log", style = MaterialTheme.typography.titleMedium)
                    Muted("No counting needed. Optional, and works with or without foods.", style = MaterialTheme.typography.bodySmall)
                    FieldLabel("How was it?")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        qualityLabels.forEach { (v, label) ->
                            FilterChip(selected = d.quality == v, onClick = { vm.update { it.copy(quality = if (it.quality == v) null else v) } },
                                label = { Text(label) })
                        }
                    }
                    Stepper(
                        (d.proteinServings ?: 0).toString(), label = "Protein servings",
                        onMinus = { vm.update { it.copy(proteinServings = (it.proteinServings ?: 0).minus(1).takeIf { v -> v > 0 }) } },
                        onPlus = { vm.update { it.copy(proteinServings = ((it.proteinServings ?: 0) + 1).coerceAtMost(6)) } },
                    )
                    Stepper(
                        (d.fruitVegServings ?: 0).toString(), label = "Fruit & veg servings",
                        onMinus = { vm.update { it.copy(fruitVegServings = (it.fruitVegServings ?: 0).minus(1).takeIf { v -> v > 0 }) } },
                        onPlus = { vm.update { it.copy(fruitVegServings = ((it.fruitVegServings ?: 0) + 1).coerceAtMost(10)) } },
                    )
                    Muted("A protein serving is about a palm: a katori of dal, 2 eggs, a few paneer cubes, a piece of chicken. " +
                        "A fruit or veg serving is about a fist.", style = MaterialTheme.typography.labelSmall)
                }
            }
            item {
                OutlinedTextField(d.notes, { v -> vm.update { it.copy(notes = v) } }, label = { Text("Notes") },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp))
            }
        }
    }

    if (picker) FoodPickerSheet(
        s.foods, s.recentIds,
        onPick = { f -> picker = false; portion = Portion.New(f) },
        onCreate = { name -> picker = false; creating = name },
        onDismiss = { picker = false },
    )
    when (val p = portion) {
        is Portion.New -> PortionDialog(
            p.food, onConfirm = { q, u -> vm.addFood(p.food, q, u) },
            onToggleFavorite = { vm.toggleFavorite(p.food.id) }, onDismiss = { portion = null },
        )
        is Portion.Edit -> if (p.food != null) {
            PortionDialog(
                p.food, p.item.quantity, p.item.unit, confirmLabel = "Update",
                onConfirm = { q, u -> vm.replaceItem(p.index, p.food, q, u) },
                onToggleFavorite = { vm.toggleFavorite(p.food.id) }, onDismiss = { portion = null },
            )
        } else {
            // The food is no longer in the catalog: only the amount can change.
            com.fittrack.ui.components.ValueDialog(
                p.item.name, "Quantity", Units.num(p.item.quantity, 2), suffix = p.item.unit,
                onSave = { vm.replaceItem(p.index, null, it, p.item.unit) }, onDismiss = { portion = null },
            )
        }
        null -> {}
    }
    creating?.let { name ->
        CustomFoodDialog(initialName = name, onSave = { f -> vm.saveCustomFood(f) { saved -> portion = Portion.New(saved) } },
            onDismiss = { creating = null })
    }
    if (pickDate && d != null) DatePickerDialogField(d.date, { v -> vm.update { it.copy(date = v) } }, { pickDate = false })
    if (pickTime && d != null) TimePickerDialog(d.time, { v -> vm.update { it.copy(time = v) } }, { pickTime = false })
    if (askDelete) ConfirmDialog("Delete this meal?", "It will be removed from your food log.", "Delete", onConfirm = { vm.delete(onBack) },
        onDismiss = { askDelete = false }, destructive = true)
    if (naming && d != null) {
        var name by remember { mutableStateOf(if (d.type == MealType.OTHER) d.customName else "Usual ${d.type.label.lowercase()}") }
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text("Save as a saved meal") },
            text = {
                Column {
                    Muted("Saves the foods and amounts so you can log this again in one tap.", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { vm.saveAsTemplate(name); naming = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } },
        )
    }
}
