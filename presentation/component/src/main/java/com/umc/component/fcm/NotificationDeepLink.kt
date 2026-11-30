package com.umc.component.fcm

/** 기존 스레드 payload의 우선순위를 유지하고, launcher extra의 공지 주소를 data보다 먼저 해석한다. */
fun resolveNotificationLink(
    data: Map<String, String>,
    communityLink: String?,
    intentData: String? = null,
): String? {
    val link = communityLink
        ?: NoticeNotification.parse(data)?.let { "umc://notice/${it.noticeId}" }
        ?: intentData
    return link?.takeIf(::isSupportedAppLink)
}
