package com.fittrack.data.coach

import com.fittrack.data.db.ActivityLogEntity
import com.fittrack.data.db.AppDatabase
import com.fittrack.data.db.AppJson
import com.fittrack.data.db.CoachActionEntity
import com.fittrack.data.db.CoachConversationEntity
import com.fittrack.data.db.CoachMessageEntity
import com.fittrack.data.db.CoachUsageEntity
import com.fittrack.data.prefs.AppSettings
import com.fittrack.data.prefs.CoachKeyStore
import com.fittrack.data.prefs.SettingsRepository
import com.fittrack.data.repo.ActivityRepository
import com.fittrack.data.repo.CatalogRepository
import com.fittrack.data.repo.NutritionRepository
import com.fittrack.data.repo.PlanRepository
import com.fittrack.data.repo.ProfileRepository
import com.fittrack.data.repo.WorkoutRepository
import com.fittrack.domain.coach.ActivityProposal
import com.fittrack.domain.coach.Checked
import com.fittrack.domain.coach.CoachContext
import com.fittrack.domain.coach.CoachContextFormatter
import com.fittrack.domain.coach.CoachPrompt
import com.fittrack.domain.coach.CoachReply
import com.fittrack.domain.coach.CoachResult
import com.fittrack.domain.coach.CoachRole
import com.fittrack.domain.coach.CoachSnapshot
import com.fittrack.domain.coach.CoachTask
import com.fittrack.domain.coach.CoachTurn
import com.fittrack.domain.coach.FailureKind
import com.fittrack.domain.coach.MealProposal
import com.fittrack.domain.coach.MoveProposal
import com.fittrack.domain.coach.PhotoCall
import com.fittrack.domain.goals.GoalData
import com.fittrack.domain.goals.GoalMath
import com.fittrack.domain.nutrition.PhotoEstimate
import com.fittrack.domain.nutrition.PhotoEstimator
import com.fittrack.domain.coach.ProposalStatus
import com.fittrack.domain.coach.ProposalValidator
import com.fittrack.domain.coach.TargetsProposal
import com.fittrack.domain.coach.ValidationContext
import com.fittrack.domain.coach.WaterProposal
import com.fittrack.domain.coach.WeightProposal
import com.fittrack.domain.coach.WorkoutProposal
import com.fittrack.domain.model.DataSource
import com.fittrack.domain.model.MetricType
import com.fittrack.notifications.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** [configured] = key (where needed), server address and model are all set for the selected [provider]. */
data class CoachStatus(
    val enabled: Boolean, val configured: Boolean, val model: String, val provider: LlmProvider = LlmProvider.ANTHROPIC,
    /** The person agreed to send their data to [provider]. */
    val consented: Boolean = false,
) {
    val ready get() = enabled && configured

    /** "Claude Opus 5.5", "OpenAI · gpt-…", or just the model for a self-hosted server. */
    val modelLabel: String get() = when {
        model.isBlank() -> provider.label
        provider == LlmProvider.ANTHROPIC -> CoachModels.label(model)
        provider == LlmProvider.CUSTOM -> model
        else -> "${provider.label} · $model"
    }
}

sealed interface PhotoOutcome {
    data class Ready(val estimate: PhotoEstimate, val costUsd: Double, val model: String) : PhotoOutcome
    data class Problem(val message: String, val needsSetup: Boolean = false) : PhotoOutcome
}

data class ApplyOutcome(
    val message: String, val plannedId: String? = null, val sessionId: String? = null, val ok: Boolean = true, val mealId: String? = null,
)

class CoachRepository(
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val keys: CoachKeyStore,
    private val profiles: ProfileRepository,
    private val catalog: CatalogRepository,
    private val plans: PlanRepository,
    private val workouts: WorkoutRepository,
    private val activity: ActivityRepository,
    private val nutrition: NutritionRepository,
    private val reminders: ReminderScheduler,
    private val scope: CoroutineScope,
) {
    private val dao = db.coachDao()
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

    private val claude = ClaudeCoachProvider {
        val key = keys.get(LlmProvider.ANTHROPIC.id) ?: return@ClaudeCoachProvider null
        val s = settings.get()
        ClaudeConfig(key, s.coachModel.ifBlank { CoachModels.DEFAULT }, s.coachEffort, s.coachBaseUrl)
    }

    private val openAi = OpenAiCoachProvider {
        val s = settings.get()
        val p = s.llmProvider
        if (!p.openAiCompatible) return@OpenAiCoachProvider null
        val e = s.endpoint(p)
        val key = keys.get(p.id)
        val base = e.baseUrlFor(p)
        if ((p.keyRequired && key == null) || base.isBlank()) return@OpenAiCoachProvider null
        OpenAiConfig(p, key, base, e.model.trim(), s.coachEffort, e.priceInPerM, e.priceOutPerM)
    }

    /** Claude through Anthropic's SDK, everything else through the OpenAI-compatible client; chosen per request. */
    val provider: CoachBackend = SwitchingCoachProvider(claude, openAi) { settings.get().llmProvider }

    private val _busy = MutableStateFlow<Set<String>>(emptySet())
    /** Conversations with a request in flight. */
    val busy: StateFlow<Set<String>> = _busy

    @OptIn(ExperimentalCoroutinesApi::class)
    val status: Flow<CoachStatus> = settings.settings.flatMapLatest { s ->
        val p = s.llmProvider
        keys.apiKey(p.id).map { k ->
            val e = s.endpoint(p)
            CoachStatus(s.coachEnabled, (k != null || !p.keyRequired) && e.model.isNotBlank() && e.baseUrlFor(p).isNotBlank(), e.model, p,
                consented = p.id in s.coachConsents)
        }
    }

    fun apiKey(p: LlmProvider): Flow<String?> = keys.apiKey(p.id)

    /** Removes every provider's API key (used by "Delete all data"). */
    suspend fun clearAllKeys() = LlmProvider.entries.forEach { keys.set(it.id, null) }

    /** Records that the person agreed to send their data to [p]. */
    suspend fun consent(p: LlmProvider) = settings.update { it.copy(coachConsents = it.coachConsents + p.id) }
    suspend fun setApiKey(p: LlmProvider, k: String?) = keys.set(p.id, k)

    /** Why the coach can't run yet, in words, or null when it's set up. */
    private suspend fun setupProblem(s: AppSettings): String? {
        val p = s.llmProvider
        val e = s.endpoint(p)
        return when {
            p.keyRequired && keys.get(p.id) == null -> "Add your ${p.label} API key in coach settings."
            e.baseUrlFor(p).isBlank() -> "Add your server's address in coach settings."
            e.model.isBlank() -> "Pick a ${p.label} model in coach settings."
            else -> null
        }
    }

    val conversations: Flow<List<CoachConversationEntity>> = dao.observeConversations()
    fun messages(conversationId: String): Flow<List<CoachMessageEntity>> = dao.observeMessages(conversationId)

    private fun dayStart() = LocalDate.now().atStartOfDay(zone).toInstant()
    private fun monthStart() = LocalDate.now().withDayOfMonth(1).atStartOfDay(zone).toInstant()
    fun requestsToday(): Flow<Int> = dao.observeRequestsSince(dayStart())
    fun costThisMonth(): Flow<Double> = dao.observeCostSince(monthStart())

    // ------------------------------------------------------------------------------------------ chat

    /** Saves the person's message and starts the request in the app scope (it finishes even if they leave the screen). */
    suspend fun send(conversationId: String?, text: String, task: CoachTask): String {
        val now = Instant.now().truncatedTo(ChronoUnit.MILLIS)
        val convId = conversationId ?: CoachConversationEntity(title = titleFrom(text), createdAt = now, updatedAt = now)
            .also { dao.upsertConversation(it) }.id
        val user = CoachMessageEntity(conversationId = convId, role = CoachRole.USER, task = task, text = text.trim(), createdAt = now)
        dao.insertMessage(user)
        touch(convId)
        scope.launch { respond(convId, user) }
        return convId
    }

    /** Drops an error notice and asks again with the message before it. */
    fun retry(noticeId: String) = scope.launch {
        val notice = dao.getMessage(noticeId) ?: return@launch
        val user = dao.getMessages(notice.conversationId).lastOrNull { it.role == CoachRole.USER && !it.createdAt.isAfter(notice.createdAt) } ?: return@launch
        dao.deleteMessage(noticeId)
        respond(notice.conversationId, user)
    }

    private suspend fun respond(convId: String, user: CoachMessageEntity) {
        if (convId in _busy.value) return
        _busy.update { it + convId }
        try {
            val s = settings.get()
            val problem = when {
                !s.coachEnabled -> FailureKind.NOT_CONFIGURED to "The coach is turned off. Turn it on in coach settings."
                else -> setupProblem(s)?.let { FailureKind.NOT_CONFIGURED to it } ?: limitProblem(s)?.let { FailureKind.LIMIT_REACHED to it }
            }
            if (problem != null) { notice(convId, problem.first, problem.second); return }

            val context = buildContext() ?: run { notice(convId, FailureKind.OTHER, "Finish setting up your profile first."); return }
            // Everything before this message, by position: stored timestamps are millisecond-precision, so comparing
            // them with an in-memory Instant would count the message itself as "earlier".
            val all = dao.getMessages(convId)
            val idx = all.indexOfFirst { it.id == user.id }
            val history = turnsFrom(if (idx >= 0) all.subList(0, idx) else all.filter { it.id != user.id && it.createdAt.isBefore(user.createdAt) })
            val p = provider
            val result = when (user.task) {
                CoachTask.ANSWER, CoachTask.PHOTO_MEAL -> p.answerQuestion(context, history, user.text)
                CoachTask.PLAN_WORKOUT -> p.generatePlan(context, history, user.text)
                CoachTask.EXPLAIN -> p.explainInsight(context, history, user.text)
                CoachTask.PARSE_LOG -> p.parseNaturalLog(context, history, user.text)
            }
            when (result) {
                is CoachResult.Reply -> {
                    val u = result.usage
                    val n = result.reply.proposals.size.coerceAtMost(ProposalValidator.MAX_PROPOSALS)
                    dao.insertMessage(
                        CoachMessageEntity(
                            conversationId = convId, role = CoachRole.COACH, task = user.task, text = result.reply.reply.trim(),
                            rawJson = result.rawJson, plannedRefsJson = AppJson.encodeToString(context.plannedRefs),
                            proposalStatus = List(n) { ProposalStatus.PENDING.name },
                            model = u.model, promptVersion = CoachPrompt.VERSION, inputTokens = u.inputTokens, outputTokens = u.outputTokens,
                            cacheReadTokens = u.cacheReadTokens, cacheWriteTokens = u.cacheWriteTokens, costUsd = u.costUsd,
                        ),
                    )
                    logUsage(user.task, u.model, true, u.inputTokens, u.outputTokens, u.cacheReadTokens, u.cacheWriteTokens, u.costUsd)
                }
                is CoachResult.Failure -> {
                    result.usage?.let { u -> logUsage(user.task, u.model, false, u.inputTokens, u.outputTokens, u.cacheReadTokens, u.cacheWriteTokens, u.costUsd) }
                    notice(convId, result.kind, result.message)
                }
            }
            touch(convId)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            runCatching { notice(convId, FailureKind.OTHER, "Something went wrong: ${e.message ?: e.javaClass.simpleName}") }
        } finally {
            _busy.update { it - convId }
        }
    }

    // ------------------------------------------------------------------------------------------ photo estimates

    /** Estimates a meal from a JPEG. Uses the coach's key, model, limits and budget, and records usage like a chat message. */
    suspend fun analyzeMealPhoto(jpeg: ByteArray, mealLabel: String?, note: String): PhotoOutcome {
        val s = settings.get()
        val setup = setupProblem(s)
        val p = s.llmProvider
        val problem = when {
            !s.coachEnabled -> "Photo estimates use the AI coach, which is turned off. Turn it on in coach settings."
            setup != null -> "Photo estimates use the AI coach. $setup"
            !p.photos -> "${p.label} can't read photos. Pick another provider for photo estimates in coach settings."
            else -> limitProblem(s)
        }
        if (problem != null) return PhotoOutcome.Problem(problem, needsSetup = setup != null || !s.coachEnabled || !p.photos)
        return try {
            val foods = nutrition.foodsOnce()
            val list = CoachContextFormatter.foodList(foods, "For photo estimates, use these ids and units exactly.")
            when (val r = provider.estimateMealFromPhoto(list, jpeg, mealLabel, note)) {
                is PhotoCall.Ok -> {
                    val u = r.usage
                    logUsage(CoachTask.PHOTO_MEAL, u.model, true, u.inputTokens, u.outputTokens, u.cacheReadTokens, u.cacheWriteTokens, u.costUsd)
                    PhotoOutcome.Ready(PhotoEstimator.build(r.reply, foods.associateBy { it.id }), u.costUsd, u.model)
                }
                is PhotoCall.Failed -> {
                    r.failure.usage?.let { u -> logUsage(CoachTask.PHOTO_MEAL, u.model, false, u.inputTokens, u.outputTokens, u.cacheReadTokens, u.cacheWriteTokens, u.costUsd) }
                    PhotoOutcome.Problem(r.failure.message, needsSetup = r.failure.kind == FailureKind.AUTH || r.failure.kind == FailureKind.NOT_CONFIGURED)
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            PhotoOutcome.Problem("Something went wrong: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private suspend fun limitProblem(s: AppSettings): String? {
        if (dao.requestsSince(dayStart()) >= s.coachDailyLimit) {
            return "You've reached today's limit of ${s.coachDailyLimit} coach messages. You can change it in coach settings."
        }
        val spent = dao.costSince(monthStart())
        if (spent >= s.coachMonthlyBudgetUsd) {
            return "This month's coach budget of ${usd(s.coachMonthlyBudgetUsd)} is used up (estimated ${usd(spent)}). You can raise it in coach settings."
        }
        return null
    }

    private suspend fun notice(convId: String, kind: FailureKind, text: String) {
        dao.insertMessage(CoachMessageEntity(conversationId = convId, role = CoachRole.NOTICE, text = text, failure = kind))
    }

    private suspend fun logUsage(task: CoachTask, model: String, ok: Boolean, input: Long, output: Long, cr: Long, cw: Long, cost: Double) {
        dao.insertUsage(CoachUsageEntity(model = model, task = task, ok = ok, inputTokens = input, outputTokens = output,
            cacheReadTokens = cr, cacheWriteTokens = cw, costUsd = cost))
    }

    private suspend fun touch(convId: String) {
        dao.getConversation(convId)?.let { dao.upsertConversation(it.copy(updatedAt = Instant.now())) }
    }

    private fun titleFrom(text: String): String {
        val t = text.trim().replace(Regex("\\s+"), " ")
        return if (t.length <= 48) t else t.take(47).trimEnd() + "…"
    }

    /** Earlier turns as plain text; coach turns note what was proposed and what the person did with it. */
    private fun turnsFrom(messages: List<CoachMessageEntity>): List<CoachTurn> = messages.mapNotNull { m ->
        when (m.role) {
            CoachRole.USER -> CoachTurn(true, m.text)
            CoachRole.COACH -> {
                val props = parse(m.rawJson)?.proposals.orEmpty().take(m.proposalStatus.size)
                val note = if (props.isEmpty()) "" else " [Proposed: " + props.mapIndexed { i, p ->
                    val what = p.kind.replace('_', ' ') + (p.title?.let { " \"$it\"" } ?: "")
                    val st = when (m.proposalStatus.getOrNull(i)) {
                        ProposalStatus.APPLIED.name -> "accepted"
                        ProposalStatus.DISMISSED.name -> "declined"
                        else -> "not answered yet"
                    }
                    "$what ($st)"
                }.joinToString("; ") + "]"
                CoachTurn(false, m.text + note)
            }
            CoachRole.NOTICE -> null
        }
    }

    fun parse(raw: String?): CoachReply? = raw?.let { runCatching { AppJson.decodeFromString(CoachReply.serializer(), it) }.getOrNull() }

    fun refs(m: CoachMessageEntity): Map<String, String> =
        runCatching { AppJson.decodeFromString<Map<String, String>>(m.plannedRefsJson) }.getOrDefault(emptyMap())

    suspend fun deleteConversation(id: String) = dao.deleteConversation(id)
    suspend fun deleteAllConversations() = dao.deleteAllConversations()
    suspend fun conversation(id: String) = dao.getConversation(id)

    // ------------------------------------------------------------------------------------------ context & validation

    suspend fun buildContext(): CoachContext? {
        val p = profiles.get() ?: return null
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val ws = plans.weekStart(today, p)
        val sessions28 = workouts.completedInRangeOnce(today.minusDays(27), today)
        val sessions = sessions28.filter { !it.date.isBefore(today.minusDays(13)) }
        val ids = sessions.map { it.id }.toSet()
        val acts28 = activity.activitiesOnce(today.minusDays(27), today)
        val food = settings.get().nutritionEnabled
        return CoachContextFormatter.build(
            CoachSnapshot(
                now = now, zone = zone, profile = p, catalog = catalog.all(),
                planned = plans.getRange(ws, ws.plusDays(13)),
                sessions = sessions,
                history = if (ids.isEmpty()) emptyList() else workouts.allHistoryOnce().filter { it.sessionId in ids },
                activities = acts28.filter { !it.date.isBefore(today.minusDays(13)) },
                steps = activity.stepsOnce(today.minusDays(27), today),
                sessions28 = sessions28, activities28 = acts28,
                checkIns = activity.checkInsOnce(today.minusDays(6), today),
                weights = activity.metricsOnce(MetricType.WEIGHT, today.minusDays(59), today),
                habits = activity.habitsOnce(),
                habitLogs = activity.habitLogsOnce(ws, ws.plusDays(6)),
                waterTodayMl = activity.waterTotal(today),
                nutritionEnabled = food,
                foods = if (food) nutrition.foodsOnce() else emptyList(),
                meals = if (food) nutrition.mealsOnce(today.minusDays(6), today) else emptyList(),
                sleep = activity.sleepOnce(today.minusDays(6), today),
                goals = goalLines(p, today, sessions28),
            ),
        )
    }

    private suspend fun goalLines(p: com.fittrack.data.db.ProfileEntity, today: LocalDate, sessions28: List<com.fittrack.data.db.WorkoutSessionEntity>): List<String> {
        val goals = db.goalDao().active()
        if (goals.isEmpty()) return emptyList()
        val data = GoalData(
            today = today,
            weights = activity.metricsOnce(MetricType.WEIGHT, today.minusDays(60), today),
            waists = activity.metricsOnce(MetricType.WAIST, today.minusDays(365), today),
            sessions28 = sessions28, steps = activity.stepsOnce(today.minusDays(6), today),
            history = workouts.allHistoryOnce(),
        )
        val names = catalog.map()
        return goals.map { g ->
            val v = GoalMath.evaluate(g, data, p.unitSystem)
            "${GoalMath.title(g, p.unitSystem, g.exerciseId?.let { names[it]?.name })}: ${v.headline}" + (v.detail?.let { " $it" } ?: "")
        }
    }

    suspend fun validationContext(refs: Map<String, String>): ValidationContext? {
        val p = profiles.get() ?: return null
        val planned = refs.values.distinct().mapNotNull { plans.get(it) }.associateBy { it.id }
        val food = settings.get().nutritionEnabled
        return ValidationContext(
            LocalDate.now(), LocalTime.now(), p, catalog.map(), refs, planned,
            foods = if (food) nutrition.foodMap() else emptyMap(), nutritionEnabled = food,
        )
    }

    /** Proposals of a coach message, re-validated against current data. */
    suspend fun checked(m: CoachMessageEntity): List<Checked> {
        val reply = parse(m.rawJson) ?: return emptyList()
        val ctx = validationContext(refs(m)) ?: return emptyList()
        return ProposalValidator.checkAll(reply.proposals, ctx)
    }

    // ------------------------------------------------------------------------------------------ applying proposals

    suspend fun dismiss(messageId: String, index: Int) = setStatus(messageId, index, ProposalStatus.DISMISSED)

    private suspend fun setStatus(messageId: String, index: Int, status: ProposalStatus) {
        val m = dao.getMessage(messageId) ?: return
        val list = m.proposalStatus.toMutableList()
        if (index !in list.indices) return
        list[index] = status.name
        dao.updateMessage(m.copy(proposalStatus = list))
    }

    fun draftActivity(p: ActivityProposal): ActivityLogEntity {
        val start = p.start ?: if (p.date == LocalDate.now()) LocalTime.now().minusMinutes(p.minutes.toLong()) else LocalTime.NOON
        return ActivityLogEntity(
            type = p.type, date = p.date, startAt = LocalDateTime.of(p.date, start).atZone(zone).toInstant(),
            durationSec = p.minutes * 60, distanceM = p.distanceKm?.times(1000.0), notes = p.note, source = DataSource.AI,
        )
    }

    /**
     * Applies proposal [index] of [messageId] after re-validating it. Activity logs pass the [activity] the person
     * reviewed and possibly edited; workouts can start right away with [startNow].
     */
    suspend fun apply(messageId: String, index: Int, startNow: Boolean = false, activity: ActivityLogEntity? = null): ApplyOutcome {
        val m = dao.getMessage(messageId) ?: return ApplyOutcome("That message is gone.", ok = false)
        if (m.proposalStatus.getOrNull(index) != ProposalStatus.PENDING.name) return ApplyOutcome("Already handled.", ok = false)
        val checked = checked(m).getOrNull(index)
        val proposal = (checked as? Checked.Ok)?.proposal
            ?: return ApplyOutcome((checked as? Checked.Rejected)?.reason ?: "This suggestion no longer applies.", ok = false)

        val outcome: ApplyOutcome
        val recordId: String?
        val summary: String
        when (proposal) {
            is WorkoutProposal -> {
                val id = plans.createFromCoach(proposal.date, proposal.title, proposal.kind, proposal.items, proposal.targetMinutes, proposal.estimatedMinutes)
                var sessionId: String? = null
                if (startNow) {
                    val active = workouts.getActive()
                    sessionId = active?.id ?: plans.get(id)?.let { workouts.startFromPlanned(it, plans.getExercises(id), catalog.map()) }
                }
                recordId = id
                summary = "Added workout \"${proposal.title}\" on ${proposal.date}"
                outcome = ApplyOutcome(
                    if (startNow) "Workout started" else "Added to your plan for ${proposal.date.format(dayFmt)}",
                    plannedId = id, sessionId = sessionId,
                )
            }
            is ActivityProposal -> {
                val a = (activity ?: draftActivity(proposal)).copy(source = DataSource.AI)
                this.activity.saveActivity(a)
                recordId = a.id
                summary = "Logged ${a.type.name.lowercase()} ${a.durationSec / 60} min on ${a.date}"
                outcome = ApplyOutcome("Activity saved")
            }
            is WaterProposal -> {
                recordId = this.activity.addWaterOn(proposal.date, proposal.ml)
                summary = "Logged ${proposal.ml} ml water on ${proposal.date}"
                outcome = ApplyOutcome("Water logged")
            }
            is WeightProposal -> {
                val at = if (proposal.date == LocalDate.now()) Instant.now() else proposal.date.atTime(LocalTime.of(8, 0)).atZone(zone).toInstant()
                this.activity.addMetric(MetricType.WEIGHT, proposal.kg, at = at, notes = "via coach")
                recordId = null
                summary = "Logged weight ${proposal.kg} kg on ${proposal.date}"
                outcome = ApplyOutcome("Weight saved")
            }
            is MoveProposal -> {
                val warning = plans.move(proposal.plannedId, proposal.to)
                recordId = proposal.plannedId
                summary = "Moved \"${proposal.title}\" from ${proposal.from} to ${proposal.to}"
                outcome = ApplyOutcome(warning ?: "Moved to ${proposal.to.format(dayFmt)}", plannedId = proposal.plannedId)
            }
            is TargetsProposal -> {
                profiles.update { p ->
                    p.copy(
                        stepGoal = proposal.stepGoal ?: p.stepGoal,
                        activeMinutesGoal = proposal.activeMinutesGoal ?: p.activeMinutesGoal,
                        waterGoalMl = proposal.waterGoalMl ?: p.waterGoalMl,
                        proteinGoalG = proposal.proteinGoalG ?: p.proteinGoalG,
                    )
                }
                runCatching { reminders.rescheduleAll() }
                recordId = null
                summary = "Targets: " + listOfNotNull(
                    proposal.stepGoal?.let { "steps $it" }, proposal.activeMinutesGoal?.let { "active $it min" }, proposal.waterGoalMl?.let { "water $it ml" },
                    proposal.proteinGoalG?.let { "protein $it g" },
                ).joinToString(", ")
                outcome = ApplyOutcome("Targets updated")
            }
            is MealProposal -> {
                val id = nutrition.saveFromCoach(proposal.date, proposal.time, proposal.type, proposal.name, proposal.items, proposal.note)
                recordId = id
                summary = "Logged ${proposal.title.lowercase()} (${proposal.items.size} item${if (proposal.items.size == 1) "" else "s"}) on ${proposal.date}"
                outcome = ApplyOutcome("${proposal.title} logged", mealId = id)
            }
        }
        dao.insertAction(
            CoachActionEntity(messageId = m.id, proposalIndex = index, kind = parse(m.rawJson)?.proposals?.getOrNull(index)?.kind ?: "",
                summary = summary, recordId = recordId, model = m.model, promptVersion = m.promptVersion),
        )
        setStatus(m.id, index, ProposalStatus.APPLIED)
        return outcome
    }

    private fun usd(v: Double) = "$" + String.format(Locale.US, "%.2f", v)
}
