package com.syll.network

import com.syll.domain.CefrLevel
import com.syll.domain.LearningPreferences
import com.syll.domain.TopicCatalog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** iOS `ScopeAndLevelWireTests`: the scope-and-level wire format (backend FRONTEND_FLOW §3.2). */
class ScopeAndLevelWireTest {
    @Before
    @After
    fun bundledCatalog() {
        TopicCatalog.resetToBundled()
    }

    @Test
    fun aLevelCollectionSendsOnlyPriorityTopics() {
        val plan = LearningPreferences.DEFAULT.togglePriorityTopic("travel")
        assertEquals("""{"collectionId":"everyday","priorityTopicIds":["travel"]}""", LearningScope.of(plan).toJson().toString())
    }

    @Test
    fun aTopicCollectionSendsTopicsInOrderAndTheFlag() {
        val plan = LearningPreferences.DEFAULT.selectCollection("business").toggleTopic("finance").toggleTopic("marketing")
            .copy(sequentialTopics = true, topicOrder = listOf("marketing", "finance"))
        assertEquals(
            """{"collectionId":"business","topicIds":["marketing","finance"],"sequential":true}""",
            LearningScope.of(plan).toJson().toString(),
        )
    }

    @Test
    fun theServersScopeDecodes() {
        val scope = ApiJson.decodeFromString(
            LearningScope.serializer(),
            """{"collectionId":"c","organizedBy":"level","topicIds":[],"priorityTopicIds":["t"],"sequential":false}""",
        )
        assertEquals("level", scope.organizedBy)
        assertEquals(listOf("t"), scope.priorityTopicIds)
    }

    @Test
    fun anOlderPlanWithATopicCapStillDecodes() {
        val plan = ApiJson.decodeFromString(PremiumPlan.serializer(), """{"tier":"free","limits":{"maxTopics":3,"maxNewWords":150,"newWordsUsed":1}}""")
        assertEquals(150, plan.limits?.maxNewWords)
    }

    @Test
    fun aProfileWithAScopeButNoLevelHasFinishedOnboarding() {
        val profile = ApiJson.decodeFromString(
            UserProfile.serializer(),
            """{"id":"u1","proficiencyLevel":null,"settings":{"explanationLocale":"vi","uiLocale":"vi-VN","timeZone":"UTC"},
               "scope":{"collectionId":"c","organizedBy":"topic","topicIds":["t"],"sequential":false}}""",
        )
        assertTrue(profile.hasFinishedOnboarding)
    }

    @Test
    fun theCatalogNamesFeaturedTopicsAndKeepsTheServersRange() {
        val catalog = ApiJson.decodeFromString(
            PublicCatalog.serializer(),
            """{"collections":[{"id":"c","slug":"everyday","title":"Everyday","description":null,"organizedBy":"level",
              "totalWords":3480,"levelRange":{"from":"A1","to":"C1"},
              "levels":[{"level":"B1","totalWords":980,"topicCount":12,"featuredTopicIds":["t1","t2"],
                         "topics":[{"topicId":"t1","totalWords":120,"learnedWords":40}]}],
              "topics":[{"id":"t1","slug":"travel","title":"Travel","description":null,"totalWords":410},
                        {"id":"t2","slug":"shopping","title":"Shopping","description":null}]}]}""",
        )
        TopicCatalog.update(catalog.collections.map { it.toEntry() })
        val collection = TopicCatalog.collection("c")!!
        assertTrue(collection.isByLevel)
        assertEquals("A1–C1", collection.levelRange)
        assertEquals(3480, collection.totalWords)
        val level = collection.levelSummary(CefrLevel.B1)!!
        assertEquals(listOf("Travel", "Shopping"), level.featuredTopics)
        assertEquals(10, level.otherTopicCount)
        assertEquals(40, level.topics.first().learnedWords)
        assertEquals(410, collection.topics.first().totalWords)
    }

    @Test
    fun wordDetailReadsTheMeaningsLevel() {
        val sense = """{"partOfSpeech":"noun","text":"x","cefrLevel":"B2"}"""
        val unknown = """{"partOfSpeech":"noun","text":"y","cefrLevel":"Z9"}"""
        val detail = ApiJson.decodeFromString(
            WordDetail.serializer(),
            """{"wordId":"w","lemma":"l","meanings":[{"meaningId":"m1","meaning":$sense},{"meaningId":"m2","meaning":$unknown}]}""",
        )
        assertEquals(CefrLevel.B2, detail.meanings[0].level)
        assertEquals(null, detail.meanings[1].level)
    }
}
