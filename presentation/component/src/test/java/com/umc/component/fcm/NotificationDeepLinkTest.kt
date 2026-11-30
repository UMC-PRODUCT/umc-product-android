package com.umc.component.fcm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationDeepLinkTest {
    @Test
    fun opensNoticeFromExtrasBeforeConsideringIntentData() {
        assertEquals(
            "umc://notice/42",
            resolveNotificationLink(
                data = mapOf("deepLink" to "umc://notice/42"),
                communityLink = null,
                intentData = "umc://card?memberId=7",
            ),
        )
    }

    @Test
    fun keepsTheExistingCommunityDestinationWhenExtrasConflict() {
        assertEquals(
            "umc://thread?threadId=7",
            resolveNotificationLink(
                data = mapOf("deepLink" to "umc://notice/42"),
                communityLink = "umc://thread?threadId=7",
                intentData = "umc://notice/43",
            ),
        )
        assertNull(
            resolveNotificationLink(
                data = mapOf("deepLink" to "umc://notice/42"),
                communityLink = "umc://thread?threadId=invalid",
                intentData = "umc://notice/43",
            ),
        )
    }

    @Test
    fun fallsBackToSupportedIntentDataWhenThereIsNoParsedNotification() {
        listOf("umc://notice/42", "umc://card?memberId=7", "umc://thread/7").forEach { link ->
            assertEquals(
                link,
                resolveNotificationLink(
                    data = mapOf("deepLink" to "umc://notice/0"),
                    communityLink = null,
                    intentData = link,
                ),
            )
        }
    }

    @Test
    fun discardsUnsupportedLinksAndMissingDestinations() {
        assertNull(resolveNotificationLink(emptyMap(), communityLink = null))
        assertNull(
            resolveNotificationLink(
                data = mapOf("deepLink" to "umc://notice/42/43"),
                communityLink = null,
                intentData = "https://example.com/notice/42",
            ),
        )
    }
}
