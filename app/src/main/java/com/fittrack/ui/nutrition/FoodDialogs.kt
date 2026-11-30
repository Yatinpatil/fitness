package com.fittrack.ui.nutrition

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fittrack.data.db.FoodItemEntity
import com.fittrack.data.db.FoodUnit
import com.fittrack.data.db.newId
import com.fittrack.domain.Units
import com.fittrack.domain.model.FoodCategory
import com.fittrack.domain.nutrition.NutritionMath
import com.fittrack.ui.components.ChipSelector
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.NumberField
import com.fittrack.ui.components.Tag
import com.fittrack.ui.profile.FieldLabel
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.roundToInt

private val commonIds = listOf(
    "roti", "rice", "dal", "curd", "mixed_veg", "egg_boiled", "paneer", "chicken_curry", "idli", "dosa", "poha",
    "banana", "apple", "milk_toned", "chai", "salad",
)

private const val RECENT = "Recent"
private const val FAVOURITES = "Favourites"
private const val COMMON = "Common"
private const val MINE = "My foods"

/** Searchable food list. Picking a food hands it to [onPick]; the portion is chosen afterwards. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoodPickerSheet(
    foods: List<FoodItemEntity>,
    recentIds: List<String>,
    onPick: (FoodItemEntity) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    val byId = remember(foods) { foods.associateBy { it.id } }
    val tabs = buildList {
        if (recentIds.isNotEmpty()) add(RECENT)
        if (foods.any { it.isFavorite }) add(FAVOURITES)
        add(COMMON)
        if (foods.any { it.isCustom }) add(MINE)
        addAll(FoodCategory.entries.filter { c -> foods.any { it.category == c && !it.isCustom } }.map { it.label })
    }
    var tab by remember { mutableStateOf(tabs.first()) }
    val shown = if (query.isNotBlank()) NutritionMath.search(foods, query, recentIds) else when (tab) {
        RECENT -> recentIds.mapNotNull(byId::get)
        FAVOURITES -> foods.filter { it.isFavorite }
        COMMON -> commonIds.mapNotNull(byId::get)
        MINE -> foods.filter { it.isCustom }
        else -> foods.filter { it.category.label == tab && !it.isCustom }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(horizontal = 16.dp)) {
            Text("Add food", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                query, { query = it }, singleLine = true,
                placeholder = { Text("Search: roti, dal, paneer, chai…") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Clear") } },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            if (query.isBlank()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    items(tabs) { t -> FilterChip(selected = t == tab, onClick = { tab = t }, label = { Text(t) }) }
                }
            } else {
                Spacer(Modifier.height(8.dp))
            }
            LazyColumn(Modifier.weight(1f)) {
                items(shown, key = { it.id }) { f ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(f) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(f.name, style = MaterialTheme.typography.bodyLarge)
                            Muted(foodSubtitle(f), style = MaterialTheme.typography.bodySmall)
                        }
                        if (f.isCustom) Tag("Mine")
                        if (f.isFavorite) Icon(Icons.Filled.Star, "Favourite", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 6.dp))
                    }
                    HorizontalDivider()
                }
                item {
                    if (query.isNotBlank() && shown.isEmpty()) Muted("No match for “${query.trim()}”.", modifier = Modifier.padding(vertical = 12.dp))
                    TextButton(onClick = { onCreate(query.trim()) }, modifier = Modifier.padding(vertical = 8.dp)) {
                        Icon(Icons.Filled.Add, null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (query.isBlank()) "Add your own food" else "Add “${query.trim()}” as your own food")
                    }
                }
            }
        }
    }
}

/** Keeps the same amount of food when switching between units ("2 roti" → "80 g"). */
private fun convertQuantity(f: FoodItemEntity, qty: Double, from: String, to: String): Double {
    val g = NutritionMath.grams(f, qty, from) ?: return qty
    val per = NutritionMath.grams(f, 1.0, to) ?: return qty
    val raw = g / per
    return if (to == "g" || to == "ml") max(5.0, (raw / 5).roundToInt() * 5.0) else max(0.5, (raw * 2).roundToInt() / 2.0)
}

/** Quantity + unit for one food, with a live estimate. */
@Composable
fun PortionDialog(
    food: FoodItemEntity,
    initialQuantity: Double? = null,
    initialUnit: String? = null,
    confirmLabel: String = "Add",
    onConfirm: (quantity: Double, unit: String) -> Unit,
    onToggleFavorite: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val units = NutritionMath.unitsFor(food)
    var unit by remember { mutableStateOf(initialUnit?.takeIf { it in units } ?: NutritionMath.defaultUnit(food)) }
    var qty by remember {
        mutableStateOf(Units.num(initialQuantity ?: if (unit == "g" || unit == "ml") 100.0 else 1.0, 2))
    }
    var favorite by remember { mutableStateOf(food.isFavorite) }
    val q = qty.toDoubleOrNull() ?: 0.0
    val draft = NutritionMath.draft(food, q, unit)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(food.name, modifier = Modifier.weight(1f))
                if (onToggleFavorite != null) IconButton(onClick = { favorite = !favorite; onToggleFavorite() }) {
                    Icon(if (favorite) Icons.Filled.Star else Icons.Filled.StarBorder, if (favorite) "Remove favourite" else "Add favourite")
                }
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (food.note.isNotBlank()) Muted(food.note, style = MaterialTheme.typography.bodySmall)
                FieldLabel("Unit")
                ChipSelector(units, setOf(unit), { u ->
                    food.units.firstOrNull { it.name == u }?.takeIf { food.weightKnown }
                        ?.let { "$u (${Units.num(it.grams, 0)} ${NutritionMath.baseUnit(food)})" } ?: u
                }, { u ->
                    if (u != unit) { qty = Units.num(convertQuantity(food, q.takeIf { it > 0 } ?: 1.0, unit, u), 2); unit = u }
                })
                FieldLabel("Amount")
                NumberField(qty, { qty = it }, "Quantity", Modifier.fillMaxWidth(), suffix = unit)
                val quick = if (unit == "g" || unit == "ml") listOf(50.0, 100.0, 150.0, 200.0, 250.0) else listOf(0.5, 1.0, 1.5, 2.0, 3.0, 4.0)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    quick.forEach { v ->
                        FilterChip(selected = q == v, onClick = { qty = Units.num(v, 2) }, label = { Text(NutritionMath.quantityText(v)) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (draft != null) {
                    val n = NutritionMath.nutrientsOf(draft)
                    Text("≈ ${n.kcal.roundToInt()} kcal", style = MaterialTheme.typography.titleMedium)
                    Muted(
                        "Protein ${Units.num(n.proteinG)} g · carbs ${Units.num(n.carbsG)} g · fat ${Units.num(n.fatG)} g" +
                            (n.fiberG?.let { " · fiber ${Units.num(it)} g" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    draft.grams?.takeIf { unit != "g" && unit != "ml" }?.let {
                        Muted("About ${Units.num(it, 0)} ${NutritionMath.baseUnit(food)}", style = MaterialTheme.typography.labelSmall)
                    }
                } else {
                    Muted("Enter an amount.", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(enabled = draft != null, onClick = { onConfirm(q, unit); onDismiss() }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private enum class Basis(val label: String) { PER_100G("100 g"), PER_100ML("100 ml"), PER_SERVING("Serving") }

/** Create or edit one of the user's own foods, from a label or a recipe estimate. */
@Composable
fun CustomFoodDialog(
    initialName: String = "",
    existing: FoodItemEntity? = null,
    onSave: (FoodItemEntity) -> Unit,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val e = existing
    val startBasis = when {
        e == null -> Basis.PER_SERVING
        !e.weightKnown || e.units.isNotEmpty() -> Basis.PER_SERVING
        e.liquid -> Basis.PER_100ML
        else -> Basis.PER_100G
    }
    // Values are shown per serving when the food has one, otherwise per 100.
    val servingFactor = e?.units?.firstOrNull()?.takeIf { e.weightKnown }?.grams?.div(100.0) ?: 1.0
    fun shown(v: Double?) = v?.let { Units.num(it * servingFactor, 1) } ?: ""
    var name by remember { mutableStateOf(e?.name ?: initialName) }
    var basis by remember { mutableStateOf(startBasis) }
    var servingName by remember { mutableStateOf(e?.units?.firstOrNull()?.name ?: "serving") }
    var servingGrams by remember { mutableStateOf(e?.units?.firstOrNull()?.takeIf { e.weightKnown }?.grams?.let { Units.num(it, 0) } ?: "") }
    var kcal by remember { mutableStateOf(shown(e?.kcal)) }
    var protein by remember { mutableStateOf(shown(e?.proteinG)) }
    var carbs by remember { mutableStateOf(shown(e?.carbsG)) }
    var fat by remember { mutableStateOf(shown(e?.fatG)) }
    var fiber by remember { mutableStateOf(shown(e?.fiberG)) }
    val valid = name.isNotBlank() && (kcal.toDoubleOrNull() ?: -1.0) >= 0 &&
        (basis != Basis.PER_SERVING || servingName.isNotBlank())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (e == null) "Your own food" else "Edit food") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                FieldLabel("Values are per")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Basis.entries.forEachIndexed { i, b ->
                        SegmentedButton(selected = basis == b, onClick = { basis = b }, shape = SegmentedButtonDefaults.itemShape(i, Basis.entries.size)) {
                            Text(b.label, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                if (basis == Basis.PER_SERVING) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        OutlinedTextField(servingName, { servingName = it }, label = { Text("Serving") }, singleLine = true, modifier = Modifier.weight(1f))
                        NumberField(servingGrams, { servingGrams = it }, "Weight", Modifier.weight(1f), decimal = false, suffix = "g")
                    }
                    Muted("Weight is optional. With it, you can also log this food in grams.", style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(kcal, { kcal = it }, "kcal", Modifier.weight(1f))
                    NumberField(protein, { protein = it }, "Protein", Modifier.weight(1f), suffix = "g")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(carbs, { carbs = it }, "Carbs", Modifier.weight(1f), suffix = "g")
                    NumberField(fat, { fat = it }, "Fat", Modifier.weight(1f), suffix = "g")
                }
                NumberField(fiber, { fiber = it }, "Fiber (optional)", Modifier.fillMaxWidth(), suffix = "g")
                if (onDelete != null) TextButton(onClick = { onDelete(); onDismiss() }) { Text("Delete this food", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                val grams = servingGrams.toDoubleOrNull()?.takeIf { it > 0 }
                val perServing = basis == Basis.PER_SERVING
                // Stored per 100 g/ml when the weight is known; otherwise per serving (unit = 100 "g").
                val k = if (perServing && grams != null) 100.0 / grams else 1.0
                fun v(s: String) = (s.toDoubleOrNull() ?: 0.0) * k
                val food = (e ?: FoodItemEntity(id = "custom_" + newId(), name = name, kcal = 0.0, proteinG = 0.0, carbsG = 0.0, fatG = 0.0)).copy(
                    name = name.trim(), kcal = v(kcal), proteinG = v(protein), carbsG = v(carbs), fatG = v(fat),
                    fiberG = fiber.toDoubleOrNull()?.let { it * k },
                    liquid = basis == Basis.PER_100ML,
                    weightKnown = !perServing || grams != null,
                    units = if (perServing) listOf(FoodUnit(servingName.trim(), grams ?: 100.0)) else emptyList(),
                    category = FoodCategory.OTHER, source = "You", sourceUpdatedAt = LocalDate.now(), isCustom = true,
                )
                onSave(food)
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
