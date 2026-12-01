package com.fittrack.ui.nutrition

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BakeryDining
import androidx.compose.material.icons.filled.DinnerDining
import androidx.compose.material.icons.filled.FreeBreakfast
import androidx.compose.material.icons.filled.LunchDining
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fittrack.data.db.FoodItemEntity
import com.fittrack.data.db.ProfileEntity
import com.fittrack.domain.Units
import com.fittrack.domain.model.DataSource
import com.fittrack.domain.model.MealType
import com.fittrack.domain.nutrition.DayNutrition
import com.fittrack.domain.nutrition.MealWithItems
import com.fittrack.domain.nutrition.NutritionMath
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.DonutRing
import com.fittrack.ui.components.IconBubble
import com.fittrack.ui.components.LegendDot
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.ProgressLine
import com.fittrack.ui.components.Tag
import com.fittrack.ui.components.heroBrush
import com.fittrack.ui.navigation.appContainer
import com.fittrack.ui.profile.formatTime
import com.fittrack.ui.theme.LocalChartColors
import kotlin.math.roundToInt

val qualityLabels = mapOf(1 to "Could be better", 2 to "Okay", 3 to "Good")

fun mealIcon(t: MealType): ImageVector = when (t) {
    MealType.BREAKFAST -> Icons.Filled.FreeBreakfast
    MealType.LUNCH -> Icons.Filled.LunchDining
    MealType.SNACK -> Icons.Filled.BakeryDining
    MealType.DINNER -> Icons.Filled.DinnerDining
    MealType.OTHER -> Icons.Filled.Restaurant
}

/**
 * Day totals: calories in the middle of a donut split by where they come from (protein, carbs, fat), with a legend,
 * then any targets. Says plainly when there's nothing to count.
 */
@Composable
fun DayTotalsCard(day: DayNutrition, profile: ProfileEntity, title: String = "Totals") {
    val chart = LocalChartColors.current
    AppCard(brush = heroBrush()) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        val t = day.totals
        if (day.itemCount == 0) {
            Muted(if (day.meals == 0) "Nothing logged yet." else "No foods counted, just quick logs. That's fine.",
                style = MaterialTheme.typography.bodySmall)
        } else {
            val kcal = t.kcal.roundToInt()
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Energy share: protein and carbs 4 kcal/g, fat 9 kcal/g.
                DonutRing(
                    listOf((t.proteinG * 4).toFloat() to chart.violet, (t.carbsG * 4).toFloat() to chart.green, (t.fatG * 9).toFloat() to chart.amber),
                    size = 150.dp, stroke = 14.dp,
                    modifier = Modifier.semantics {
                        contentDescription = "$kcal kcal: protein ${t.proteinG.roundToInt()} g, carbs ${t.carbsG.roundToInt()} g, fat ${t.fatG.roundToInt()} g"
                    },
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(Units.grouped(kcal), style = MaterialTheme.typography.headlineMedium)
                        Muted(profile.calorieGoal?.let { "/ ${Units.grouped(it)} kcal" } ?: "kcal", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Spacer(Modifier.width(18.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LegendDot(chart.violet, "Protein", "${Units.num(t.proteinG, 0)} g")
                    LegendDot(chart.green, "Carbs", "${Units.num(t.carbsG, 0)} g")
                    LegendDot(chart.amber, "Fat", "${Units.num(t.fatG, 0)} g")
                }
            }
            profile.proteinGoalG?.let { goal ->
                Spacer(Modifier.height(12.dp))
                ProgressLine("Protein", (t.proteinG / goal).toFloat(), "${Units.num(t.proteinG, 0)} / $goal g", color = chart.violet)
            }
            profile.calorieGoal?.let { goal ->
                Spacer(Modifier.height(10.dp))
                ProgressLine("Calories", (t.kcal / goal).toFloat(), "${Units.grouped(kcal)} / ${Units.grouped(goal)} kcal")
            }
            t.fiberG?.let { Muted("Fiber ${Units.num(it, 0)} g", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp)) }
        }
        val fv = day.fruitVegServings
        val fvGoal = profile.fruitVegGoal
        if (fv != null || fvGoal != null) {
            Spacer(Modifier.height(10.dp))
            if (fvGoal != null) ProgressLine("Fruit & veg servings", (fv ?: 0) / fvGoal.toFloat(), "${fv ?: 0} / $fvGoal", color = chart.green)
            else Muted("Fruit & veg servings: $fv", style = MaterialTheme.typography.bodySmall)
        }
        day.proteinServings?.let { Muted("Protein servings: $it", style = MaterialTheme.typography.bodySmall) }
        if (day.itemCount > 0) {
            Muted("Estimates. Home recipes vary, mostly in oil and ghee.", style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** A meal row: photo or meal icon, what was eaten, calories on the right. */
@Composable
fun MealCard(m: MealWithItems, onClick: () -> Unit) {
    AppCard(onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val photo = m.meal.photoPath
            if (photo != null) MealThumb(photo, 56.dp, start = 0.dp) else IconBubble(mealIcon(m.meal.type), MaterialTheme.colorScheme.tertiary, size = 56.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("${m.title} · ${formatTime(m.meal.time)}", style = MaterialTheme.typography.titleSmall)
                if (m.items.isNotEmpty()) {
                    MutedLines(m.items.joinToString(", ") { NutritionMath.itemLabel(it.name, it.quantity, it.unit) },
                        style = MaterialTheme.typography.bodySmall, maxLines = 2)
                } else if (m.meal.notes.isNotBlank()) {
                    MutedLines(m.meal.notes, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                } else {
                    MutedLines("Quick log", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
            }
            if (m.items.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text("${m.totals.kcal.roundToInt()}", style = MaterialTheme.typography.titleMedium)
                    Muted("kcal", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        val tags = listOfNotNull(
            if (m.items.isNotEmpty()) "${Units.num(m.totals.proteinG, 0)} g protein" else null,
            if (m.items.any { it.photoConfidence != null }) "Photo estimate" else null,
            m.meal.quality?.let { qualityLabels[it] },
            m.meal.proteinServings?.takeIf { it > 0 }?.let { "$it protein" },
            m.meal.fruitVegServings?.takeIf { it > 0 }?.let { "$it fruit/veg" },
            if (m.meal.source == DataSource.AI) "Coach" else null,
        )
        if (tags.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp, start = 68.dp)) { tags.forEach { Tag(it) } }
        }
    }
}

@Composable
fun MealThumb(path: String, size: Dp = 56.dp, start: Dp = 10.dp) {
    val photos = appContainer().nutrition.photos
    val bmp by produceState<android.graphics.Bitmap?>(null, path) { value = photos.thumbnail(path, 240) }
    val b = bmp
    if (b != null) {
        Image(b.asImageBitmap(), "Meal photo", contentScale = ContentScale.Crop,
            modifier = Modifier.padding(start = start).size(size).clip(RoundedCornerShape(16.dp)))
    } else {
        IconBubble(Icons.Filled.Restaurant, MaterialTheme.colorScheme.tertiary, size = size, modifier = Modifier.padding(start = start))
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
