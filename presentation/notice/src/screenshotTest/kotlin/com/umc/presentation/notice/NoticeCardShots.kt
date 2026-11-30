package com.umc.presentation.notice

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import com.umc.component.theme.UmcTheme
import com.umc.domain.model.enums.UserPart
import com.umc.domain.model.notice.NoticeSummary
import com.umc.domain.model.notice.NoticeTarget

// 기존 미리보기와 필독·비필독 상태별 데이터를 검증한다.

@PreviewTest
@Preview(showBackground = true)
@Composable
fun NoticeCardShot() {
    UmcTheme { NoticeCardPreview() }
}

@PreviewTest
@Preview(showBackground = true)
@Composable
fun NoticeTagsCentralShot() {
    UmcTheme { NoticeTagsCentralPreview() }
}

@PreviewTest
@Preview(name = "Compact", showBackground = true, widthDp = 320)
@Composable
fun NoticeCardMustReadMaxTagsShot() {
    UmcTheme {
        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
            NoticeCard(
                notice = mustReadPreviewNotice.copy(
                    shouldSendNotification = true,
                    targetInfo = NoticeTarget(
                        targetGisuId = 1,
                        targetChapterId = 1,
                        targetParts = listOf(UserPart.ANDROID.serverValue),
                    ),
                ),
            )
        }
    }
}

private val mustReadPreviewNotice = NoticeSummary(
    id = 414L,
    title = "데모데이 필독 안내",
    content = "데모데이 참여 전 안내 사항을 확인해주세요.",
    shouldSendNotification = false,
    mustRead = true,
    viewCount = 1000,
    createdAt = "2024-03-01T00:00:00Z",
    targetInfo = NoticeTarget(targetGisuId = 1),
    authorChallengerId = 1L,
    authorNickname = "운영진",
    authorName = "홍길동",
)

@PreviewTest
@Preview(showBackground = true, widthDp = 360)
@Composable
fun NoticeCardRegularShot() {
    UmcTheme {
        NoticeCard(notice = mustReadPreviewNotice.copy(mustRead = false))
    }
}
