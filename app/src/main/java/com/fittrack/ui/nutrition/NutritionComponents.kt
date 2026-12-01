package com.fittrack.ui.nutrition

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.fittrack.ui.navigation.appContainer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fittrack.data.db.FoodItemEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.domain.Units
import com.fittrack.domain.model.DataSource
import com.fittrack.domain.nutrition.DayNutrition
import com.fittrack.domain.nutrition.MealWithItems
import com.fittrack.domain.nutrition.NutritionMath
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.ProgressLine
import com.fittrack.ui.components.StatRow
import com.fittrack.ui.components.Tag
import com.fittrack.ui.profile.formatTime
import kotlin.math.roundToInt

val qualityLabels = mapOf(1 to "Could be better", 2 to "Okay", 3 to "Good")

/** Day totals with optional targets. Says plainly when there's nothing to count. */
@Composable
fun DayTotalsCard(day: DayNutrition, profile: ProfileEntity, title: String = "Totals") {
    AppCard {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        val t = day.totals
        if (day.itemCount == 0) {
            Muted(if (day.meals == 0) "Nothing logged yet." else "No foods counted, just quick logs. That's fine.",
                style = MaterialTheme.typography.bodySmall)
        } else {
            StatRow(listOf(
                "kcal" to Units.grouped(t.kcal.roundToInt()),
                "protein" to "${Units.num(t.proteinG, 0)} g",
                "carbs" to "${Units.num(t.carbsG, 0)} g",
                "fat" to "${Units.num(t.fatG, 0)} g",
            ))
            profile.proteinGoalG?.let { goal ->
                Spacer(Modifier.height(10.dp))
                ProgressLine("Protein", (t.proteinG / goal).toFloat(), "${Units.num(t.proteinG, 0)} / $goal g")
            }
            profile.calorieGoal?.let { goal ->
                Spacer(Modifier.height(10.dp))
                ProgressLine("Calories", (t.kcal / goal).toFloat(), "${Units.grouped(t.kcal.roundToInt())} / ${Units.grouped(goal)} kcal")
            }
            t.fiberG?.let { Muted("Fiber ${Units.num(it, 0)} g", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp)) }
        }
        val fv = day.fruitVegServings
        val fvGoal = profile.fruitVegGoal
        if (fv != null || fvGoal != null) {
            Spacer(Modifier.height(10.dp))
            if (fvGoal != null) ProgressLine("Fruit & veg servings", (fv ?: 0) / fvGoal.toFloat(), "${fv ?: 0} / $fvGoal")
            else Muted("Fruit & veg servings: $fv", style = MaterialTheme.typography.bodySmall)
        }
        day.proteinServings?.let { Muted("Protein servings: $it", style = MaterialTheme.typography.bodySmall) }
        if (day.itemCount > 0) {
            Muted("Estimates. Home recipes vary, mostly in oil and ghee.", style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
fun MealCard(m: MealWithItems, onClick: () -> Unit) {
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${m.title} · ${formatTime(m.meal.time)}", style = MaterialTheme.typography.titleSmall)
                if (m.items.isNotEmpty()) {
                    MutedLines(m.items.joinToString(", ") { NutritionMath.itemLabel(it.name, it.quantity, it.unit) },
                        style = MaterialTheme.typography.bodySmall, maxLines = 2)
                    Muted("≈ ${m.totals.short()}", style = MaterialTheme.typography.labelMedium)
                } else if (m.meal.notes.isNotBlank()) {
                    MutedLines(m.meal.notes, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                }
            }
            m.meal.photoPath?.let { MealThumb(it) }
        }
        val tags = listOfNotNull(
            if (m.items.any { it.photoConfidence != null }) "Photo estimate" else null,
            m.meal.quality?.let { qualityLabels[it] },
            m.meal.proteinServings?.takeIf { it > 0 }?.let { "$it protein" },
            m.meal.fruitVegServings?.takeIf { it > 0 }?.let { "$it fruit/veg" },
            if (m.meal.source == DataSource.AI) "Coach" else null,
        )
        if (tags.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) { tags.forEach { Tag(it) } }
        }
    }
}

@Composable
fun MealThumb(path: String, size: androidx.compose.ui.unit.Dp = 56.dp) {
    val photos = appContainer().nutrition.photos
    val bmp by produceState<android.graphics.Bitmap?>(null, path) { value = photos.thumbnail(path, 240) }
    bmp?.let {
        Image(it.asImageBitmap(), "Meal photo", contentScale = ContentScale.Crop,
            modifier = Modifier.padding(start = 10.dp).size(size).clip(RoundedCornerShape(10.dp)))
    }
}

/** "1 roti (40 g) · 104 kcal · 3 g protein" */
fun foodSubtitle(f: FoodItemEntity): String {
    val unit = NutritionMath.defaultUnit(f)
    val qty = if (unit == "g" || unit == "ml") 100.0 else 1.0
    val d = NutritionMath.draft(f, qty, unit) ?: return ""
    val grams = d.grams?.takeIf { unit != "g" && unit != "ml" }?.let { " (${Units.num(it, 0)} ${NutritionMath.baseUnit(f)})" } ?: ""
    return "${NutritionMath.quantityLabel(qty, unit)}$grams · ${NutritionMath.nutrientsOf(d).short()}"
}

@Composable
private fun MutedLines(text: String, style: androidx.compose.ui.text.TextStyle, maxLines: Int, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}
