package com.syll.features.yearreview

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.syll.app.UserMessage
import com.syll.domain.yearreview.YearReview
import com.syll.domain.yearreview.YearReviewResponse
import com.syll.network.VocabApi
import com.syll.network.asApiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * iOS `YearReviewStore`: Year in Review (backend FRONTEND_FLOW §20). History only: nothing here plans, commits or
 * changes progress. The server caches a year until the learner's midnight, so one load per shell appearance is plenty.
 * A failed load keeps what was shown; Home simply has no card then, never zeros.
 */
class YearReviewStore(private val api: VocabApi) {
    sealed interface Load {
        data object Idle : Load
        data object Loading : Load
        data object Loaded : Load
        data class Failed(val message: UserMessage) : Load
    }

    /** The season's year, from 1/12 to 31/1; null out of season. */
    var season by mutableStateOf<Int?>(null)
        private set
    /** Every year with a stamp set, newest first (the stamp album). */
    var years by mutableStateOf<List<YearReviewResponse.YearEntry>>(emptyList())
        private set
    var reviews by mutableStateOf<Map<Int, YearReview>>(emptyMap())
        private set
    var seasonLoad by mutableStateOf<Load>(Load.Idle)
        private set
    var yearLoads by mutableStateOf<Map<Int, Load>>(emptyMap())
        private set

    /** Bumped by [reset], so an answer for the previous account is dropped. */
    private var generation = 0

    /** Home's card: in season, and only when the season's year has a set. */
    val seasonEntry: YearReviewResponse.YearEntry?
        get() = season?.let { year -> years.firstOrNull { it.year == year } }

    val seasonReview: YearReview? get() = season?.let { reviews[it] }

    /** Season, album and the season's year in one call. */
    suspend fun refreshSeason() {
        val started = generation
        seasonLoad = Load.Loading
        try {
            val response = api.yearReview(null)
            if (started != generation) return
            apply(response)
            seasonLoad = Load.Loaded
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (started == generation) seasonLoad = Load.Failed(UserMessage.Api(e.asApiError))
        }
    }

    /** One year of the album (or the season's, again). */
    suspend fun load(year: Int): YearReview? {
        val started = generation
        yearLoads = yearLoads + (year to Load.Loading)
        return try {
            val response = api.yearReview(year)
            if (started != generation) return null
            apply(response)
            yearLoads = yearLoads + (year to Load.Loaded)
            reviews[year]
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (started == generation) yearLoads = yearLoads + (year to Load.Failed(UserMessage.Api(e.asApiError)))
            null
        }
    }

    /**
     * The album's years not loaded yet (its shelf and page draw each year's own stamps). One call per year; the server
     * caches them until midnight.
     */
    suspend fun loadMissing(years: List<Int>) = coroutineScope {
        for (year in years) {
            if (reviews[year] == null && yearLoads[year] != Load.Loading) launch { load(year) }
        }
    }

    fun reset() {
        generation += 1
        season = null
        years = emptyList()
        reviews = emptyMap()
        seasonLoad = Load.Idle
        yearLoads = emptyMap()
    }

    private fun apply(response: YearReviewResponse) {
        season = response.season?.year
        years = response.years
        val review = response.review?.let(YearReview::from) ?: return
        reviews = reviews + (review.year to review)
    }
}
