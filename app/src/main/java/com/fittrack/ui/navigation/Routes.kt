package com.fittrack.ui.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import com.fittrack.domain.coach.CoachTask
import com.fittrack.domain.model.MealType
import java.time.LocalDate
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fittrack.AppContainer
import com.fittrack.FitTrackApp

object Routes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val TRAIN = "train"
    const val ACTIVITY = "activity"
    const val PROGRESS = "progress"
    const val PROFILE = "profile"

    const val PLANNED = "planned/{id}"
    const val SESSION = "session/{id}"
    const val SUMMARY = "summary/{id}"
    const val LIBRARY = "library?pick={pick}"
    const val EXERCISE = "exercise/{id}"
    const val EXERCISE_EDIT = "exercise_edit/{id}"
    const val TEMPLATE = "template/{id}"
    const val HISTORY = "history"
    const val CHECKIN = "checkin"
    const val HABITS = "habits"
    const val METRICS = "metrics"
    const val REVIEW = "review/{week}"
    const val EDIT_PROFILE = "edit_profile"
    const val REMINDERS = "reminders"
    const val DATA = "data"
    const val HEALTH = "health"
    const val SAFETY = "safety"
    const val COACH = "coach?c={c}&prompt={prompt}&task={task}"
    const val COACH_SETTINGS = "coach_settings"
    const val COACH_HISTORY = "coach_history"
    const val NUTRITION = "nutrition?date={date}"
    const val MEAL = "meal/{id}?date={date}&type={type}"
    const val NUTRITION_SETTINGS = "nutrition_settings"
    const val PHOTO_MEAL = "photo_meal?date={date}&type={type}&attach={attach}"
    const val SLEEP = "sleep"
    const val MONTH = "month/{month}"
    const val GOALS = "goals"

    /** [attach] = add the estimate to the meal being edited instead of starting a new one. */
    fun photoMeal(date: LocalDate? = null, type: MealType? = null, attach: Boolean = false) =
        "photo_meal?date=${date ?: ""}&type=${type?.name ?: ""}&attach=$attach"
    fun month(month: String = "current") = "month/$month"

    fun nutrition(date: LocalDate? = null) = "nutrition?date=${date ?: ""}"

    /** A meal to edit, or "new" with an optional day and occasion. */
    fun meal(id: String = "new", date: LocalDate? = null, type: MealType? = null) = "meal/$id?date=${date ?: ""}&type=${type?.name ?: ""}"

    fun planned(id: String) = "planned/$id"
    fun session(id: String) = "session/$id"
    fun summary(id: String) = "summary/$id"
    fun library(pick: Boolean = false) = "library?pick=$pick"
    fun exercise(id: String) = "exercise/$id"
    fun exerciseEdit(id: String = "new") = "exercise_edit/$id"
    fun template(id: String = "new") = "template/$id"
    fun review(week: String) = "review/$week"
    fun reviewRouteForToday() = review("current")

    /** Opens the coach, optionally on an existing chat or with a message prefilled (never auto-sent). */
    fun coach(conversationId: String? = null, prompt: String? = null, task: CoachTask = CoachTask.ANSWER) =
        "coach?c=${conversationId.orEmpty()}&prompt=${Uri.encode(prompt.orEmpty())}&task=${task.name}"

    val topLevel = listOf(HOME, TRAIN, ACTIVITY, PROGRESS, PROFILE)

    const val PICK_KEY = "picked_exercise"
}

/** ViewModel creation with the app's manual DI container. */
@Composable
inline fun <reified VM : ViewModel> appViewModel(key: String? = null, crossinline create: (AppContainer) -> VM): VM {
    val container = (LocalContext.current.applicationContext as FitTrackApp).container
    return viewModel(key = key, factory = viewModelFactory { initializer { create(container) } })
}

@Composable
fun appContainer(): AppContainer = (LocalContext.current.applicationContext as FitTrackApp).container
