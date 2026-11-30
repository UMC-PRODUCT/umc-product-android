package com.umc.component.fcm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NoticeNotificationTest {
    @Test
    fun acceptsPositiveLongNoticeIds() {
        listOf(1L, 42L, Long.MAX_VALUE).forEach { noticeId ->
            assertEquals(NoticeNotification(noticeId, null), NoticeNotification.fromLink("umc://notice/$noticeId"))
        }
    }

    @Test
    fun rejectsMalformedOrUnsupportedNoticeLinks() {
        listOf(
            "",
            "umc://notice",
            "umc://notice/",
            "umc://notice/0",
            "umc://notice/-1",
            "umc://notice/+1",
            "umc://notice/01",
            "umc://notice/9223372036854775808",
            "umc://notice/abc",
            "umc://notice/ 42",
            "umc://notice/%34%32",
            "umc://notice//42",
            "umc://notice/42/",
            "umc://notice/42/43",
            "umc://notice/42?noticeId=43",
            "umc://notice/42#43",
            "umc://notice:123/42",
            "umc://user@notice/42",
            "umc://notice.other/42",
            "https://notice/42",
        ).forEach { link ->
            assertNull(link, NoticeNotification.fromLink(link))
        }
    }

    @Test
    fun needsOnlyDeepLinkAndDoesNotDeriveAnEventIdFromTheNoticeId() {
        val route = NoticeNotification.parse(mapOf("deepLink" to "umc://notice/42"))
        assertEquals(NoticeNotification(42L, null), route)
        assertEquals(
            route,
            NoticeNotification.parse(
                mapOf("deepLink" to "umc://notice/42", "notificationEventId" to " "),
            ),
        )
        assertNull(NoticeNotification.parse(mapOf("noticeId" to "42")))
    }

    @Test
    fun usesTheFirstValidLinkAndPreservesDistinctEventIdsForOneNotice() {
        assertEquals(
            NoticeNotification(42L, "created-42"),
            NoticeNotification.parse(
                mapOf(
                    "deepLink" to "umc://notice/42",
                    "deeplink" to "umc://notice/43",
                    "notificationEventId" to "created-42",
                ),
            ),
        )
        assertEquals(
            NoticeNotification(42L, "reminded-42"),
            NoticeNotification.parse(
                mapOf(
                    "deepLink" to "umc://notice/0",
                    "deeplink" to "umc://notice/42",
                    "notificationEventId" to "reminded-42",
                ),
            ),
        )
    }
}
