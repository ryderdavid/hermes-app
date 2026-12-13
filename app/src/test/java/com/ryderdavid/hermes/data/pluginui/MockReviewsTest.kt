package com.ryderdavid.hermes.data.pluginui

import com.ryderdavid.hermes.core.json.HermesJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MockReviewsTest {
    private val list = HermesJson.parseToJsonElement(
        """{"reviews":[
          {"review_id":"landing-0123456789abcdef","title":"Landing page","mode":"web","status":"open","rounds":2,
           "origin":{"platform":"local","chat_id":"sess-1","thread_id":null,"session_key":null},
           "board_url":"http://127.0.0.1:8790/r/landing-0123456789abcdef/"},
          {"review_id":"other-1111222233334444","title":"Other","rounds":1,"origin":{"platform":"telegram","chat_id":"999"}},
          {"title":"no id"}
        ]}""",
    )

    @Test fun parsesTheList() {
        val reviews = MockReviews.parse(list)
        assertEquals(2, reviews.size)
        assertEquals("sess-1", reviews[0].chatId)
        assertEquals(2, reviews[0].rounds)
    }

    @Test fun boardsForThisChatOnly() {
        val reviews = MockReviews.parse(list)
        assertEquals(listOf("landing-0123456789abcdef"), MockReviews.forChat(reviews, "sess-1").map { it.reviewId })
        assertEquals(emptyList<MockReview>(), MockReviews.forChat(reviews, null))
    }

    @Test fun theLinkInTheMessageWins() {
        val review = MockReviews.parse(list)[0]
        val link = TranscriptMarkers.mockReviewLinks("http://192.168.1.5:8790/r/landing-0123456789abcdef/").single()
        assertEquals("http://192.168.1.5:8790/r/landing-0123456789abcdef/", MockReviews.boardUrl(link, review))
        assertEquals("http://127.0.0.1:8790/r/landing-0123456789abcdef/", MockReviews.boardUrl(null, review))
        assertNull(MockReviews.boardUrl(null, MockReviews.parse(list)[1]))
    }
}
