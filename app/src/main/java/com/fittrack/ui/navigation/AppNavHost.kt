package com.fittrack.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.fittrack.domain.coach.CoachTask
import com.fittrack.domain.model.MealType
import com.fittrack.ui.activity.ActivityScreen
import com.fittrack.ui.nutrition.MealEditorScreen
import com.fittrack.ui.nutrition.NutritionScreen
import com.fittrack.ui.nutrition.NutritionSettingsScreen
import com.fittrack.ui.nutrition.PhotoMealScreen
import java.time.LocalDate
import com.fittrack.ui.coach.CoachHistoryScreen
import com.fittrack.ui.coach.CoachScreen
import com.fittrack.ui.coach.CoachSettingsScreen
import com.fittrack.ui.activity.CheckInScreen
import com.fittrack.ui.activity.HabitsScreen
import com.fittrack.ui.exercise.ExerciseDetailScreen
import com.fittrack.ui.exercise.ExerciseEditScreen
import com.fittrack.ui.exercise.ExerciseLibraryScreen
import com.fittrack.ui.health.HealthConnectScreen
import com.fittrack.ui.home.HomeScreen
import com.fittrack.ui.onboarding.OnboardingScreen
import com.fittrack.ui.profile.DataScreen
import com.fittrack.ui.profile.EditProfileScreen
import com.fittrack.ui.profile.ProfileScreen
import com.fittrack.ui.profile.RemindersScreen
import com.fittrack.ui.profile.SafetyScreen
import com.fittrack.ui.progress.MetricsScreen
import com.fittrack.ui.progress.ProgressScreen
import com.fittrack.ui.progress.WeeklyReviewScreen
import com.fittrack.ui.train.PlannedWorkoutScreen
import com.fittrack.ui.train.TemplateEditorScreen
import com.fittrack.ui.train.TrainScreen
import com.fittrack.ui.workout.ActiveWorkoutScreen
import com.fittrack.ui.workout.HistoryScreen
import com.fittrack.ui.workout.SummaryScreen
import kotlinx.coroutines.flow.MutableStateFlow

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, "Home", Icons.Filled.Home),
    Tab(Routes.TRAIN, "Train", Icons.Filled.FitnessCenter),
    Tab(Routes.ACTIVITY, "Activity", Icons.AutoMirrored.Filled.DirectionsWalk),
    Tab(Routes.PROGRESS, "Progress", Icons.Filled.Insights),
    Tab(Routes.PROFILE, "Profile", Icons.Filled.Person),
)

/** Floating rounded bar; the current tab is a filled pill. */
@Composable
private fun FloatingNavBar(current: String?, onSelect: (String) -> Unit) {
    val cs = androidx.compose.material3.MaterialTheme.colorScheme
    androidx.compose.material3.Surface(
        color = cs.surfaceContainerHigh,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(30.dp),
        shadowElevation = 10.dp,
        modifier = Modifier.navigationBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth(),
    ) {
        Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            tabs.forEach { t ->
                val on = current == t.route
                Column(
                    Modifier.weight(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                        .background(if (on) cs.primary else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { onSelect(t.route) }
                        .padding(vertical = 8.dp)
                        .semantics(mergeDescendants = true) { selected = on },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(t.icon, contentDescription = null, tint = if (on) cs.onPrimary else cs.onSurfaceVariant, modifier = Modifier.size(22.dp))
                    Text(t.label, style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                        color = if (on) cs.onPrimary else cs.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}

private fun NavHostController.tab(route: String) = navigate(route) {
    popUpTo(Routes.HOME) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
fun AppNavHost(startDestination: String, routeRequests: MutableStateFlow<String?>) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route
    val pending by routeRequests.collectAsState()

    LaunchedEffect(pending, current) {
        val r = pending ?: return@LaunchedEffect
        if (current != null && current != Routes.ONBOARDING) {
            routeRequests.value = null
            if (r in Routes.topLevel) nav.tab(r) else nav.navigate(r) { launchSingleTop = true }
        }
    }

    Scaffold(
        bottomBar = {
            if (current in Routes.topLevel) {
                FloatingNavBar(current) { route -> if (current != route) nav.tab(route) }
            }
        },
        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.background,
    ) { pad ->
        NavHost(nav, startDestination, Modifier.padding(pad).consumeWindowInsets(pad)) {
            composable(Routes.ONBOARDING) {
                OnboardingScreen(onFinished = { nav.navigate(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } } })
            }
            composable(Routes.HOME) {
                HomeScreen(
                    onOpenPlanned = { nav.navigate(Routes.planned(it)) },
                    onOpenSession = { nav.navigate(Routes.session(it)) { launchSingleTop = true } },
                    onCheckIn = { nav.navigate(Routes.CHECKIN) },
                    onHabits = { nav.navigate(Routes.HABITS) },
                    onCoach = { prompt, task -> nav.navigate(Routes.coach(prompt = prompt, task = task)) },
                    onLogMeal = { nav.navigate(Routes.meal()) },
                    onPhotoMeal = { nav.navigate(Routes.photoMeal()) },
                    onFood = { nav.navigate(Routes.nutrition()) },
                    onActivity = { nav.tab(Routes.ACTIVITY) },
                    onSleep = { nav.navigate(Routes.SLEEP) },
                )
            }
            composable(Routes.TRAIN) {
                TrainScreen(
                    onOpenPlanned = { nav.navigate(Routes.planned(it)) },
                    onOpenSession = { nav.navigate(Routes.session(it)) { launchSingleTop = true } },
                    onLibrary = { nav.navigate(Routes.library(false)) },
                    onHistory = { nav.navigate(Routes.HISTORY) },
                    onTemplate = { nav.navigate(Routes.template(it)) },
                )
            }
            composable(Routes.ACTIVITY) {
                ActivityScreen(
                    onCheckIn = { nav.navigate(Routes.CHECKIN) },
                    onHabits = { nav.navigate(Routes.HABITS) },
                    onReminders = { nav.navigate(Routes.REMINDERS) },
                    onDescribe = { nav.navigate(Routes.coach(task = CoachTask.PARSE_LOG)) },
                    onFood = { nav.navigate(Routes.nutrition()) },
                    onLogMeal = { nav.navigate(Routes.meal()) },
                    onPhotoMeal = { nav.navigate(Routes.photoMeal()) },
                    onSleep = { nav.navigate(Routes.SLEEP) },
                )
            }
            composable(Routes.PROGRESS) {
                ProgressScreen(
                    onReview = { nav.navigate(Routes.review(it)) },
                    onMetrics = { nav.navigate(Routes.METRICS) },
                    onExercise = { nav.navigate(Routes.exercise(it)) },
                    onMonth = { nav.navigate(Routes.month(it)) },
                    onGoals = { nav.navigate(Routes.GOALS) },
                    onSleep = { nav.navigate(Routes.SLEEP) },
                )
            }
            composable(Routes.PROFILE) {
                ProfileScreen(
                    onEdit = { nav.navigate(Routes.EDIT_PROFILE) },
                    onReminders = { nav.navigate(Routes.REMINDERS) },
                    onHealth = { nav.navigate(Routes.HEALTH) },
                    onCoach = { nav.navigate(Routes.COACH_SETTINGS) },
                    onNutrition = { nav.navigate(Routes.NUTRITION_SETTINGS) },
                    onData = { nav.navigate(Routes.DATA) },
                    onSafety = { nav.navigate(Routes.SAFETY) },
                )
            }
            composable(Routes.PLANNED) { e ->
                PlannedWorkoutScreen(
                    id = e.arguments?.getString("id")!!,
                    onBack = { nav.popBackStack() },
                    onOpenSession = { nav.navigate(Routes.session(it)) { launchSingleTop = true } },
                    onExercise = { nav.navigate(Routes.exercise(it)) },
                )
            }
            composable(Routes.SESSION) { e ->
                val id = e.arguments?.getString("id")!!
                val picked by e.savedStateHandle.getStateFlow<String?>(Routes.PICK_KEY, null).collectAsState()
                ActiveWorkoutScreen(
                    sessionId = id,
                    pickedExerciseId = picked,
                    onPickedConsumed = { e.savedStateHandle[Routes.PICK_KEY] = null },
                    onBack = { if (!nav.popBackStack()) nav.navigate(Routes.HOME) },
                    onAddExercise = { nav.navigate(Routes.library(true)) },
                    onFinished = { sid -> nav.navigate(Routes.summary(sid)) { popUpTo(Routes.SESSION) { inclusive = true } } },
                    onDiscarded = { if (!nav.popBackStack()) nav.navigate(Routes.HOME) },
                    onExercise = { nav.navigate(Routes.exercise(it)) },
                )
            }
            composable(Routes.SUMMARY) { e ->
                SummaryScreen(
                    id = e.arguments?.getString("id")!!,
                    onBack = { nav.popBackStack() },
                    onDone = { if (!nav.popBackStack(Routes.HOME, inclusive = false)) nav.tab(Routes.HOME) },
                    onExercise = { nav.navigate(Routes.exercise(it)) },
                )
            }
            composable(Routes.LIBRARY, arguments = listOf(navArgument("pick") { type = NavType.BoolType; defaultValue = false })) { e ->
                ExerciseLibraryScreen(
                    pickMode = e.arguments?.getBoolean("pick") ?: false,
                    onBack = { nav.popBackStack() },
                    onPick = { id ->
                        nav.previousBackStackEntry?.savedStateHandle?.set(Routes.PICK_KEY, id)
                        nav.popBackStack()
                    },
                    onOpen = { nav.navigate(Routes.exercise(it)) },
                    onCreate = { nav.navigate(Routes.exerciseEdit()) },
                )
            }
            composable(Routes.EXERCISE) { e ->
                ExerciseDetailScreen(
                    id = e.arguments?.getString("id")!!,
                    onBack = { nav.popBackStack() },
                    onOpen = { nav.navigate(Routes.exercise(it)) },
                    onEdit = { nav.navigate(Routes.exerciseEdit(it)) },
                )
            }
            composable(Routes.EXERCISE_EDIT) { e -> ExerciseEditScreen(e.arguments?.getString("id")!!, onBack = { nav.popBackStack() }) }
            composable(Routes.TEMPLATE) { e ->
                val picked by e.savedStateHandle.getStateFlow<String?>(Routes.PICK_KEY, null).collectAsState()
                TemplateEditorScreen(
                    id = e.arguments?.getString("id")!!,
                    pickedExerciseId = picked,
                    onPickedConsumed = { e.savedStateHandle[Routes.PICK_KEY] = null },
                    onBack = { nav.popBackStack() },
                    onAddExercise = { nav.navigate(Routes.library(true)) },
                    onStarted = { sid -> nav.navigate(Routes.session(sid)) { popUpTo(Routes.TEMPLATE) { inclusive = true } } },
                )
            }
            composable(Routes.HISTORY) { HistoryScreen(onBack = { nav.popBackStack() }, onOpen = { nav.navigate(Routes.summary(it)) }) }
            composable(Routes.CHECKIN) { CheckInScreen(onBack = { if (!nav.popBackStack()) nav.tab(Routes.HOME) }) }
            composable(Routes.HABITS) { HabitsScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.METRICS) { MetricsScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.REVIEW) { e ->
                WeeklyReviewScreen(
                    week = e.arguments?.getString("week") ?: "current",
                    onBack = { if (!nav.popBackStack()) nav.tab(Routes.HOME) },
                    onTrain = { nav.tab(Routes.TRAIN) },
                    onAskCoach = { prompt -> nav.navigate(Routes.coach(prompt = prompt, task = CoachTask.EXPLAIN)) },
                )
            }
            composable(
                Routes.COACH,
                arguments = listOf(
                    navArgument("c") { type = NavType.StringType; defaultValue = "" },
                    navArgument("prompt") { type = NavType.StringType; defaultValue = "" },
                    navArgument("task") { type = NavType.StringType; defaultValue = CoachTask.ANSWER.name },
                ),
            ) { e ->
                CoachScreen(
                    conversationId = e.arguments?.getString("c")?.ifBlank { null },
                    prompt = e.arguments?.getString("prompt")?.ifBlank { null },
                    task = runCatching { CoachTask.valueOf(e.arguments?.getString("task").orEmpty()) }.getOrDefault(CoachTask.ANSWER),
                    onBack = { nav.popBackStack() },
                    onSettings = { nav.navigate(Routes.COACH_SETTINGS) },
                    onHistory = { nav.navigate(Routes.COACH_HISTORY) },
                    onOpenPlanned = { nav.navigate(Routes.planned(it)) },
                    onOpenSession = { nav.navigate(Routes.session(it)) { launchSingleTop = true } },
                    onOpenMeal = { nav.navigate(Routes.meal(it)) },
                )
            }
            composable(
                Routes.NUTRITION,
                arguments = listOf(navArgument("date") { type = NavType.StringType; defaultValue = "" }),
            ) { e ->
                NutritionScreen(
                    initialDate = e.arguments?.getString("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                    onBack = { nav.popBackStack() },
                    onMeal = { id, date, type -> nav.navigate(Routes.meal(id, date, type)) },
                    onPhoto = { date -> nav.navigate(Routes.photoMeal(date)) },
                    onSettings = { nav.navigate(Routes.NUTRITION_SETTINGS) },
                    onDescribe = { prompt -> nav.navigate(Routes.coach(prompt = prompt, task = CoachTask.PARSE_LOG)) },
                )
            }
            composable(
                Routes.MEAL,
                arguments = listOf(
                    navArgument("date") { type = NavType.StringType; defaultValue = "" },
                    navArgument("type") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { e ->
                MealEditorScreen(
                    id = e.arguments?.getString("id") ?: "new",
                    date = e.arguments?.getString("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                    type = e.arguments?.getString("type")?.let { runCatching { MealType.valueOf(it) }.getOrNull() },
                    onBack = { nav.popBackStack() },
                    onPhoto = { d, t -> nav.navigate(Routes.photoMeal(d, t, attach = true)) },
                )
            }
            composable(
                Routes.PHOTO_MEAL,
                arguments = listOf(
                    navArgument("date") { type = NavType.StringType; defaultValue = "" },
                    navArgument("type") { type = NavType.StringType; defaultValue = "" },
                    navArgument("attach") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { e ->
                val attach = e.arguments?.getBoolean("attach") ?: false
                PhotoMealScreen(
                    date = e.arguments?.getString("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                    type = e.arguments?.getString("type")?.let { runCatching { MealType.valueOf(it) }.getOrNull() },
                    attach = attach,
                    onBack = { nav.popBackStack() },
                    // The editor picks the estimate up (with the meal type and date chosen here).
                    onReview = { if (attach) nav.popBackStack() else nav.navigate(Routes.meal()) { popUpTo(Routes.PHOTO_MEAL) { inclusive = true } } },
                    onCoachSettings = { nav.navigate(Routes.COACH_SETTINGS) },
                )
            }
            composable(Routes.NUTRITION_SETTINGS) { NutritionSettingsScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.SLEEP) { com.fittrack.ui.activity.SleepScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.GOALS) { com.fittrack.ui.progress.GoalsScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.MONTH) { e ->
                com.fittrack.ui.progress.MonthlyReviewScreen(
                    month = e.arguments?.getString("month") ?: "current",
                    onBack = { nav.popBackStack() },
                    onAskCoach = { prompt -> nav.navigate(Routes.coach(prompt = prompt, task = CoachTask.EXPLAIN)) },
                )
            }
            composable(Routes.COACH_SETTINGS) { CoachSettingsScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.COACH_HISTORY) {
                // Opening a chat replaces the coach screen underneath, so Back returns to where the coach was opened from.
                CoachHistoryScreen(
                    onBack = { nav.popBackStack() },
                    onOpen = { id -> nav.navigate(Routes.coach(id)) { popUpTo(Routes.COACH) { inclusive = true } } },
                    onNew = { nav.navigate(Routes.coach()) { popUpTo(Routes.COACH) { inclusive = true } } },
                )
            }
            composable(Routes.EDIT_PROFILE) { EditProfileScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.REMINDERS) { RemindersScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.HEALTH) { HealthConnectScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.SAFETY) { SafetyScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.DATA) {
                DataScreen(
                    onBack = { nav.popBackStack() },
                    onReset = { nav.navigate(Routes.ONBOARDING) { popUpTo(nav.graph.id) { inclusive = true } } },
                )
            }
        }
    }
}
