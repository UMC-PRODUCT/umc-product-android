package com.umc.presentation.notice

import com.umc.domain.model.UDomainFormat.parseDateTime
import com.umc.domain.model.enums.UserChallengerRole
import com.umc.domain.model.enums.UserPart
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.umc.component.R
import com.umc.component.component.UText
import com.umc.component.theme.AppStrings
import com.umc.component.theme.UmcTypographyTokens
import com.umc.component.theme.grey50
import com.umc.component.theme.grey100
import com.umc.component.theme.grey200
import com.umc.component.theme.grey500
import com.umc.component.theme.grey600
import com.umc.component.theme.grey950
import com.umc.component.theme.red500
import com.umc.component.theme.tagYellow50
import com.umc.component.theme.yellow500
import com.umc.component.theme.tagColors
import com.umc.domain.model.notice.NoticeSummary
import com.umc.domain.model.notice.NoticeTarget

/** 공지 목록 카드. 공지 탭·운영진 공지 목록·검색 결과에서 공용으로 사용 */
@Composable
fun NoticeCard(
    notice: NoticeSummary,
    isRead: Boolean = false,
    onClick: () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(grey50())
            .border(1.dp, grey200(), RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NoticeTags(target = notice.targetInfo, mustRead = notice.mustRead)

            Spacer(modifier = Modifier.weight(1f))

            if (notice.shouldSendNotification) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_notice_notification),
                    contentDescription = null,
                    tint = Color.Unspecified,
                )
            }

            if (!isRead) {
                Spacer(modifier = Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(red500()),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        UText(
            text = notice.title,
            style = UmcTypographyTokens.HeadlineBold,
            color = grey950(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.height(6.dp))

        val previewContent = remember(notice.content) { extractNoticePlainText(notice.content) }

        UText(
            text = previewContent,
            style = UmcTypographyTokens.Subheadline,
            color = grey600(),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            UText(
                text = notice.authorNickname.ifEmpty { notice.authorName },
                style = UmcTypographyTokens.Footnote,
                color = grey500(),
            )

            Spacer(modifier = Modifier.weight(1f))

            UText(
                text = "${formatNoticeDate(notice.createdAt)} | ${AppStrings.NOTICE_VIEW_COUNT} ${notice.viewCount}",
                style = UmcTypographyTokens.Footnote,
                color = grey500(),
            )
        }
    }
}

/**
 * 공지 대상 정보에 따라 중앙/지부/학교/파트 태그 노출. 목록 카드·상세 화면 공용
 * [mustRead]가 true이면 대상 태그 앞에 필독을 표시한다.
 *
 * 색은 역할 태그 체계를 따른다 (중앙 = 총괄·중앙 운영진 purple, 지부 = 지부장 brown, 학교 = 교내 역할 blue).
 * 파트 태그는 대상 파트가 하나면 그 파트 색, 여러 파트이거나 지난 기수 파트면 회색을 쓴다
 */
@Composable
fun NoticeTags(target: NoticeTarget, mustRead: Boolean = false) {
    // 중앙 여부는 오직 schoolId로 갈린다 (서버 스펙: schoolId 미입력이면 중앙, 입력이면 교내).
    // 기존 조건은 targetGisuId만 있어도 참이라 사실상 모든 공지에 [중앙]이 붙었다
    val isCentral = target.targetSchoolId == null

    Row(verticalAlignment = Alignment.CenterVertically) {
        if (mustRead) {
            NoticeTag(
                text = AppStrings.NOTICE_MUST_READ,
                backgroundColor = tagYellow50(),
                textColor = yellow500(),
            )
            Spacer(modifier = Modifier.width(6.dp))
        }

        if (isCentral) {
            val colors = UserChallengerRole.CENTRAL_PRESIDENT.tagColors()
            NoticeTag(text = AppStrings.COMMON_CENTRAL, backgroundColor = colors.base, textColor = colors.strong)
            Spacer(modifier = Modifier.width(6.dp))
        }

        if (target.targetChapterId != null) {
            val colors = UserChallengerRole.CHAPTER_PRESIDENT.tagColors()
            NoticeTag(text = AppStrings.COMMON_BRANCH, backgroundColor = colors.base, textColor = colors.strong)
            Spacer(modifier = Modifier.width(6.dp))
        }

        if (target.targetSchoolId != null) {
            val colors = UserChallengerRole.SCHOOL_PRESIDENT.tagColors()
            NoticeTag(text = AppStrings.COMMON_SCHOOL, backgroundColor = colors.base, textColor = colors.strong)
            Spacer(modifier = Modifier.width(6.dp))
        }

        if (target.targetParts.isNotEmpty()) {
            val partColors = target.targetParts.map { UserPart.from(it) }.distinct().singleOrNull()?.tagColors()
            NoticeTag(
                text = AppStrings.COMMON_PART,
                backgroundColor = partColors?.base ?: grey100(),
                textColor = partColors?.strong ?: grey600(),
            )
        }
    }
}

@Composable
private fun NoticeTag(
    text: String,
    backgroundColor: Color,
    textColor: Color,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(backgroundColor)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        UText(
            text = text,
            style = UmcTypographyTokens.Caption1Bold,
            color = textColor,
        )
    }
}

/** 서버 UTC ISO 시각(createdAt)을 기기 시간대 기준 yyyy.MM.dd 형태로 변환 */
fun formatNoticeDate(createdAt: String): String {
    return createdAt.parseDateTime().first
}

@Preview(showBackground = true)
@Composable
internal fun NoticeCardPreview() {
    NoticeCard(
        notice = NoticeSummary(
            id = 1L,
            title = "3월 정기 세션 뒤풀이 장소 안내",
            content = "이번주 토요일 세션 후 뒤풀이가 있습니다. 장소는 강남역 인근 맛있는 고기집입니다.",
            shouldSendNotification = true,
            viewCount = 1000,
            createdAt = "2024-03-01T00:00:00Z",
            targetInfo = NoticeTarget(
                targetGisuId = 1,
                targetChapterId = 1,
                targetSchoolId = 1,
                targetParts = listOf(UserPart.ANDROID.serverValue),
            ),
            authorChallengerId = 1L,
            authorNickname = "중앙대 운영진",
            authorName = "홍길동",
        ),
    )
}

/** 필독 + 안 읽음 + 알림에 태그가 가장 많이 붙는 조합([필독][중앙][지부][파트]) */
@Preview(showBackground = true)
@Composable
internal fun NoticeCardMustReadPreview() {
    NoticeCard(
        notice = NoticeSummary(
            id = 2L,
            title = "11기 데모데이 참가 신청 안내",
            content = "데모데이 참가를 희망하는 팀은 기한 내에 신청서를 제출해주세요.",
            shouldSendNotification = true,
            mustRead = true,
            viewCount = 120,
            createdAt = "2024-02-01T00:00:00Z",
            targetInfo = NoticeTarget(
                targetGisuId = 1,
                targetChapterId = 1,
                targetParts = listOf(UserPart.ANDROID.serverValue, UserPart.IOS.serverValue),
            ),
            authorChallengerId = 1L,
            authorNickname = "중앙운영사무국",
            authorName = "홍길동",
        ),
    )
}

@Preview(showBackground = true)
@Composable
internal fun NoticeTagsCentralPreview() {
    NoticeTags(target = NoticeTarget(targetGisuId = 1))
}
