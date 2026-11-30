package com.umc.component.fcm

import java.net.URI

/** 공지 생성·재알림은 별도 ID 필드 없이 deepLink 경로로 목적지를 전달한다. */
data class NoticeNotification(val noticeId: Long, val eventId: String?) {
    companion object {
        fun parse(data: Map<String, String>): NoticeNotification? =
            sequenceOf(data["deepLink"], data["deeplink"])
                .filterNotNull()
                .mapNotNull(::fromLink)
                .firstOrNull()
                ?.copy(eventId = data["notificationEventId"]?.takeIf { it.isNotBlank() })

        fun fromLink(value: String): NoticeNotification? = runCatching {
            val uri = URI(value)
            if (uri.scheme != "umc" || uri.rawAuthority != "notice" ||
                uri.rawQuery != null || uri.rawFragment != null
            ) return null
            // rawPath로 검사해 인코딩된 구분자나 숫자가 다른 경로로 해석되지 않게 한다.
            val id = Regex("/[1-9][0-9]*").matchEntire(uri.rawPath.orEmpty())
                ?.value?.drop(1)?.toLongOrNull() ?: return null
            NoticeNotification(id, null)
        }.getOrNull()
    }
}
