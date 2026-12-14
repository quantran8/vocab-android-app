package com.syll.features.placement

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.syll.app.UserMessage
import com.syll.domain.AppLanguage
import com.syll.domain.CefrLevel
import com.syll.network.PlacementQuestion
import com.syll.network.PlacementResult
import com.syll.network.VocabApi
import com.syll.network.asApiError
import com.syll.platform.FeedbackProviding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * iOS `PlacementTestStore`: runs one placement test, graded here and never shown as right or wrong. It stops at
 * the first level failed and saves the result, except in onboarding, which runs before the account exists
 * (`savesLevel = false`).
 */
class PlacementTestStore(
    private val api: VocabApi,
    private val haptics: FeedbackProviding,
    /** Where [start] loads the questions (the app's main scope; a test's own scope in tests). */
    private val scope: CoroutineScope,
    /** The app's interface language, which the public test's meanings follow. */
    private val language: () -> AppLanguage = { AppLanguage.ENGLISH },
) {
    sealed interface Stage {
        data object Idle : Stage
        data object Loading : Stage
        /** Not enough content for a test yet; the learner picks a level by hand. */
        data object NoContent : Stage
        data class LoadFailed(val message: UserMessage) : Stage
        data object Answering : Stage
        data object Saving : Stage
        data class SaveFailed(val message: UserMessage, val canRetry: Boolean) : Stage
        data class Finished(val result: PlacementResult) : Stage
    }

    var stage by mutableStateOf<Stage>(Stage.Idle)
        private set
    var questions by mutableStateOf<List<PlacementQuestion>>(emptyList())
        private set
    var index by mutableIntStateOf(0)
        private set
    var selectedOptionId by mutableStateOf<String?>(null)
        private set
    /** Runs once the backend has saved a level, so anything showing the level can catch up. */
    var onPlaced: suspend () -> Unit = {}
    private var savesLevel = true

    private var minCorrectRatio = 1.0
    private var passedLevel = CefrLevel.A1
    private var correctCount = 0
    private var wrongInLevel = 0
    private var result: PlacementResult? = null
    /** Bumped by every start and cancel, so an answer for an abandoned test is ignored. */
    private var generation = 0

    val currentQuestion: PlacementQuestion? get() = questions.getOrNull(index)
    val isOnLastQuestion: Boolean get() = index == questions.size - 1

    /** Clears the previous run before returning, so a screen opened right after never shows it. */
    fun start(savesLevel: Boolean = true): Job {
        this.savesLevel = savesLevel
        generation += 1
        val generation = generation
        questions = emptyList()
        passedLevel = CefrLevel.A1
        correctCount = 0
        wrongInLevel = 0
        result = null
        index = 0
        selectedOptionId = null
        stage = Stage.Loading
        return scope.launch {
            try {
                val loaded = if (savesLevel) api.placementTest() else api.publicPlacementTest(language().uiLocale)
                if (generation != this@PlacementTestStore.generation) return@launch
                questions = loaded.questions
                minCorrectRatio = loaded.minCorrectRatio
                stage = if (loaded.questions.isEmpty()) Stage.NoContent else Stage.Answering
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation != this@PlacementTestStore.generation) return@launch
                stage = Stage.LoadFailed(UserMessage.Api(e.asApiError))
            }
        }
    }

    /** Loads the test again after a failure, on the same route: onboarding has no account to load it with. */
    fun retryLoad(): Job = start(savesLevel)

    /** Leaves the on-screen stage alone: this runs while the test is animating away. */
    fun cancel() {
        generation += 1
    }

    fun select(optionId: String) {
        if (stage != Stage.Answering || optionId == selectedOptionId) return
        selectedOptionId = optionId
        haptics.selectionChanged()
    }

    /** Locks in the selected option. Each question is answered once, with no going back. */
    suspend fun confirmAnswer() {
        val selected = selectedOptionId ?: return
        record(selected)
    }

    /** Counts as wrong, which keeps a guess from placing the learner too high. */
    suspend fun skipQuestion() {
        haptics.selectionChanged()
        record(null)
    }

    private suspend fun record(optionId: String?) {
        val question = currentQuestion
        if (stage != Stage.Answering || question == null) return
        selectedOptionId = null
        if (optionId == question.correctOptionId) correctCount += 1 else wrongInLevel += 1
        val levelSize = questions.count { it.level == question.level }
        val hasFailed = (levelSize - wrongInLevel).toDouble() / levelSize < minCorrectRatio
        if (!hasFailed && (isOnLastQuestion || questions[index + 1].level != question.level)) {
            passedLevel = question.level
            wrongInLevel = 0
        }
        if (hasFailed || isOnLastQuestion) {
            finish(PlacementResult(passedLevel, correctCount, totalCount = index + 1))
        } else {
            index += 1
        }
    }

    suspend fun retrySave() {
        if ((stage as? Stage.SaveFailed)?.canRetry != true) return
        finish(result ?: return)
    }

    private suspend fun finish(result: PlacementResult) {
        this.result = result
        val generation = generation
        try {
            if (savesLevel) {
                stage = Stage.Saving
                api.updateLevels(result.proficiencyLevel)
                if (generation != this.generation) return
            }
            stage = Stage.Finished(result)
            haptics.success()
            if (savesLevel) onPlaced()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (generation != this.generation) return
            val failure = e.asApiError
            stage = Stage.SaveFailed(UserMessage.Api(failure), failure.isRetryable)
        }
    }
}
