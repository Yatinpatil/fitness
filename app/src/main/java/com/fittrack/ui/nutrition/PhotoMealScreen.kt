package com.fittrack.ui.nutrition

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Opacity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fittrack.AppContainer
import com.fittrack.data.repo.PhotoDraft
import com.fittrack.domain.Units
import com.fittrack.domain.model.MealType
import com.fittrack.domain.nutrition.Confidence
import com.fittrack.domain.nutrition.NutritionMath
import com.fittrack.domain.nutrition.PhotoEstimate
import com.fittrack.data.coach.PhotoOutcome
import com.fittrack.ui.components.AppCard
import com.fittrack.ui.components.AppScaffold
import com.fittrack.ui.components.Banner
import com.fittrack.ui.components.ChipSelector
import com.fittrack.ui.components.Muted
import com.fittrack.ui.components.StatRow
import com.fittrack.ui.components.Tag
import com.fittrack.ui.components.Tone
import com.fittrack.ui.navigation.appViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import kotlin.math.roundToInt

data class PhotoMealState(
    val coachReady: Boolean = true,
    val providerLabel: String? = null,
    val provider: com.fittrack.data.coach.LlmProvider? = null,
    val consented: Boolean = true,
    val photoPath: String? = null,
    val bytes: ByteArray? = null,
    val preview: Bitmap? = null,
    val type: MealType = MealType.forHour(LocalTime.now().hour),
    val note: String = "",
    val busy: Boolean = false,
    val result: PhotoEstimate? = null,
    val problem: String? = null,
    val needsSetup: Boolean = false,
    val costUsd: Double? = null,
)

class PhotoMealViewModel(private val c: AppContainer, private val date: LocalDate?, type: MealType?) : ViewModel() {
    val state = MutableStateFlow(PhotoMealState(type = type ?: MealType.forHour(LocalTime.now().hour)))
    /** True once the photo was handed to the editor; otherwise it's deleted when the screen closes. */
    private var handedOver = false

    init { viewModelScope.launch { val st = c.coach.status.first()
        state.update { it.copy(coachReady = st.ready, providerLabel = st.provider.label, provider = st.provider, consented = st.consented) }  } }

    fun picked(uri: Uri) = viewModelScope.launch {
        state.update { it.copy(busy = true, problem = null) }
        val imported = c.nutrition.photos.importPhoto(uri)
        if (imported == null) {
            state.update { it.copy(busy = false, problem = "That image couldn't be read. Try another one.") }
            return@launch
        }
        val (path, bytes) = imported
        c.nutrition.photos.delete(state.value.photoPath)
        val preview = c.nutrition.photos.thumbnail(path, 1080)
        state.update { it.copy(busy = false, photoPath = path, bytes = bytes, preview = preview, result = null, costUsd = null) }
    }

    fun setType(t: MealType) = state.update { it.copy(type = t) }
    fun setNote(n: String) = state.update { it.copy(note = n) }

    fun consentAndAnalyze() = viewModelScope.launch {
        state.value.provider?.let { c.coach.consent(it) }
        state.update { it.copy(consented = true) }
        analyze()
    }

    fun analyze() = viewModelScope.launch {
        val s = state.value
        val bytes = s.bytes ?: return@launch
        state.update { it.copy(busy = true, problem = null) }
        when (val o = c.coach.analyzeMealPhoto(bytes, s.type.label, s.note)) {
            is PhotoOutcome.Ready -> state.update {
                it.copy(busy = false, result = o.estimate, costUsd = o.costUsd,
                    problem = if (!o.estimate.isFood) "This doesn't look like food or drink. Try another photo." else null)
            }
            is PhotoOutcome.Problem -> state.update { it.copy(busy = false, problem = o.message, needsSetup = o.needsSetup) }
        }
    }

    /** Hands the estimate to the meal editor for review. */
    fun handOver() {
        val s = state.value
        val r = s.result ?: return
        handedOver = true
        c.nutrition.offerPhoto(PhotoDraft(r.items, s.photoPath, s.type, date, r.kcalLow, r.kcalHigh, r.uncertainty))
    }

    override fun onCleared() {
        if (!handedOver) c.nutrition.photos.delete(state.value.photoPath)
    }
}

@Composable
fun PhotoMealScreen(
    date: LocalDate?,
    type: MealType?,
    attach: Boolean,
    onBack: () -> Unit,
    onReview: () -> Unit,
    onCoachSettings: () -> Unit,
) {
    val vm = appViewModel(key = "photo-$date-$type-$attach") { PhotoMealViewModel(it, date, type) }
    val s by vm.state.collectAsState()
    val context = LocalContext.current
    val captureUri = remember {
        val c = (context.applicationContext as com.fittrack.FitTrackApp).container
        FileProvider.getUriForFile(context, "${context.packageName}.files", c.nutrition.photos.captureFile())
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) vm.picked(captureUri) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(vm::picked) }
    val pickPhoto = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    val takePhoto = { runCatching { camera.launch(captureUri) } }

    var askConsent by remember { mutableStateOf(false) }
    if (askConsent) s.provider?.let { pr ->
        com.fittrack.ui.coach.CoachConsentDialog(pr, photo = true, onAgree = vm::consentAndAnalyze, onDismiss = { askConsent = false })
    }

    AppScaffold("Meal from a photo", onBack = onBack) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!s.coachReady || s.needsSetup) {
                Banner(s.problem?.takeIf { s.needsSetup } ?: "Photo estimates use the AI coach. Pick a provider and add your API key in coach settings.", Tone.WARNING, Icons.Filled.Info,
                    onClick = onCoachSettings)
            }
            val preview = s.preview
            if (preview == null) {
                AppCard {
                    Icon(Icons.Filled.PhotoCamera, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("Snap your plate", style = MaterialTheme.typography.titleMedium)
                    Muted("From above, in good light, with everything on the plate in view. A spoon or your hand in the frame helps with size.",
                        style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { takePhoto() }, enabled = !s.busy) {
                            Icon(Icons.Filled.PhotoCamera, null); Spacer(Modifier.width(6.dp)); Text("Take photo")
                        }
                        OutlinedButton(onClick = pickPhoto, enabled = !s.busy) {
                            Icon(Icons.Filled.PhotoLibrary, null); Spacer(Modifier.width(6.dp)); Text("Gallery")
                        }
                    }
                }
            } else {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().height(260.dp)) {
                    Image(preview.asImageBitmap(), "Meal photo", contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(24.dp)))
                    ScanFrame(MaterialTheme.colorScheme.tertiary, Modifier.fillMaxWidth().height(260.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { takePhoto() }, enabled = !s.busy) { Text("Retake") }
                    TextButton(onClick = pickPhoto, enabled = !s.busy) { Text("Choose another") }
                }
                ChipSelector(MealType.entries, setOf(s.type), { it.label }, vm::setType)
                OutlinedTextField(
                    s.note, vm::setNote, label = { Text("Anything the photo can't show? (optional)") },
                    placeholder = { Text("e.g. 2 rotis under the sabzi, cooked in ghee") },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (s.busy) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Looking at your photo…")
                    }
                } else {
                    Button(onClick = { if (s.consented) vm.analyze() else askConsent = true }, enabled = s.bytes != null, modifier = Modifier.fillMaxWidth()) {
                        Text(if (s.result == null) "Estimate nutrition" else "Estimate again")
                    }
                    if (s.result == null) {
                        Muted("The photo and your food list go to your coach's AI provider${s.providerLabel?.let { " ($it)" } ?: ""} using your key. " +
                            "Usually a few US cents per photo; it counts toward your coach limits.", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            s.problem?.takeIf { !s.needsSetup }?.let { Banner(it, Tone.WARNING, Icons.Filled.Info) }
            s.result?.takeIf { it.isFood && it.items.isNotEmpty() }?.let { r -> EstimateCard(r, s.costUsd, attach, onReview = { vm.handOver(); onReview() }) }
        }
    }
}

/** Corner brackets over the photo, like a camera's focus frame. */
@Composable
private fun ScanFrame(color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val inset = 18.dp.toPx()
        val len = 34.dp.toPx()
        val w = 3.dp.toPx()
        val l = inset; val t = inset; val r = size.width - inset; val b = size.height - inset
        listOf(
            Triple(androidx.compose.ui.geometry.Offset(l, t), 1f, 1f), Triple(androidx.compose.ui.geometry.Offset(r, t), -1f, 1f),
            Triple(androidx.compose.ui.geometry.Offset(l, b), 1f, -1f), Triple(androidx.compose.ui.geometry.Offset(r, b), -1f, -1f),
        ).forEach { (o, dx, dy) ->
            drawLine(color, o, o.copy(x = o.x + dx * len), strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(color, o, o.copy(y = o.y + dy * len), strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}

@Composable
private fun NutrientTile(icon: androidx.compose.ui.graphics.vector.ImageVector, value: String, label: String,
                         tint: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(6.dp))
        Text(value, style = MaterialTheme.typography.titleMedium)
        Muted(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun EstimateCard(r: PhotoEstimate, cost: Double?, attach: Boolean, onReview: () -> Unit) {
    val t = r.totals
    val chart = com.fittrack.ui.theme.LocalChartColors.current
    AppCard(brush = com.fittrack.ui.components.heroBrush()) {
        Text("New meal", style = MaterialTheme.typography.titleMedium)
        if (r.description.isNotBlank()) Muted(r.description, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NutrientTile(androidx.compose.material.icons.Icons.Filled.LocalFireDepartment, Units.grouped(t.kcal.roundToInt()), "Calories",
                MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
            NutrientTile(androidx.compose.material.icons.Icons.Filled.FitnessCenter, Units.num(t.proteinG, 0), "Protein", chart.violet, Modifier.weight(1f))
            NutrientTile(androidx.compose.material.icons.Icons.Filled.Opacity, Units.num(t.fatG, 0), "Fat", chart.amber, Modifier.weight(1f))
            NutrientTile(androidx.compose.material.icons.Icons.Filled.Grain, Units.num(t.carbsG, 0), "Carbs", chart.green, Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Text("Likely ${Units.grouped(r.kcalLow)}–${Units.grouped(r.kcalHigh)} kcal", style = MaterialTheme.typography.titleSmall)
        Muted("Protein, fat and carbs in grams" + (t.fiberG?.let { " · fiber ${Units.num(it, 0)} g" } ?: ""), style = MaterialTheme.typography.labelSmall)
    }
    AppCard {
        Text("What it saw", style = MaterialTheme.typography.titleMedium)
        r.items.forEach { i ->
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(i.name, style = MaterialTheme.typography.bodyLarge)
                    Muted("${NutritionMath.quantityLabel(i.quantity, i.unit)} · ${NutritionMath.nutrientsOf(i).short()}" +
                        if (i.foodId != null) " · food list" else " · photo estimate", style = MaterialTheme.typography.bodySmall)
                }
                val conf = Confidence.parse(i.photoConfidence)
                com.fittrack.ui.components.Pill("${conf.label} confidence", when (conf) {
                    Confidence.HIGH -> com.fittrack.ui.components.Tone.POSITIVE
                    Confidence.MEDIUM -> com.fittrack.ui.components.Tone.INFO
                    Confidence.LOW -> com.fittrack.ui.components.Tone.WARNING
                })
            }
        }
        if (r.uncertainty.isNotBlank()) {
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Filled.Info, null, Modifier.size(18.dp).padding(top = 2.dp), tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(6.dp))
                Muted(r.uncertainty, style = MaterialTheme.typography.bodySmall)
            }
        }
        r.notes.forEach { Muted(it, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp)) }
    }
    if (r.followUp.isNotBlank()) {
        Banner("${r.followUp} Answer in the note above and tap “Estimate again” for a closer number.", Tone.INFO)
    }
    Muted("Estimates from a photo are rough, especially for oil, ghee and portion size. Check the amounts on the next screen; you can change any of them.",
        style = MaterialTheme.typography.labelSmall)
    com.fittrack.ui.components.BigButton(if (attach) "Add to meal" else "Review & save", onReview)
    cost?.takeIf { it > 0 }?.let { Muted("This estimate cost about $" + String.format(Locale.US, "%.3f", it) + ".", style = MaterialTheme.typography.labelSmall) }
}
