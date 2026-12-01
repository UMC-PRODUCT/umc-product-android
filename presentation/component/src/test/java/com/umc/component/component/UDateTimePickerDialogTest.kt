package com.umc.component.component

import com.umc.domain.model.DateTimePickerInitial
import com.umc.domain.model.UDomainFormat
import com.umc.domain.model.notice.NoticeVoteForm
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.TimeZone

class UDateTimePickerDialogTest {
    private lateinit var originalTimeZone: TimeZone

    @Before
    fun setUp() {
        originalTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Seoul"))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(originalTimeZone)
    }

    @Test
    fun `같은 입력을 확인하면 초와 소수초 및 원래 표기를 보존한다`() {
        val originals = listOf(
            "2026-11-28T07:00:30Z",
            "2026-11-28T07:00:00.123456Z",
            "2026-11-28T16:00:30.123456+09:00",
            "2026-11-29T14:59:59.999Z",
        )

        originals.forEach { original ->
            val selection = requireNotNull(UDomainFormat.parseDateTimePickerInitial(original))

            assertEquals(
                original,
                resolveDateTimePickerResult(original, selection, false, "minute-truncated-result"),
            )
        }
    }

    @Test
    fun `기존 투표의 시작과 종료를 그대로 확인해도 폼이 달라지지 않는다`() {
        val serverVote = NoticeVoteForm(
            options = listOf("치킨", "피자"),
            startsAt = UDomainFormat.normalizeUtcDateTime("2026-11-28T07:00:30.123456Z"),
            endsAt = UDomainFormat.normalizeUtcDateTime("2026-11-29T14:59:59.999Z"),
        )
        val startsAt = requireNotNull(serverVote.startsAt)
        val endsAt = requireNotNull(serverVote.endsAt)

        val confirmedVote = serverVote.copy(
            startsAt = resolveDateTimePickerResult(
                startsAt,
                requireNotNull(UDomainFormat.parseDateTimePickerInitial(startsAt)),
                false,
                "2026-11-28T07:00:00.000Z",
            ),
            endsAt = resolveDateTimePickerResult(
                endsAt,
                requireNotNull(UDomainFormat.parseDateTimePickerInitial(endsAt)),
                false,
                "2026-11-29T14:59:00.000Z",
            ),
        )

        assertEquals(serverVote, confirmedVote)
    }

    @Test
    fun `날짜나 시간 또는 오전오후를 바꾸면 새로 계산한 시각을 반환한다`() {
        val original = "2026-11-28T07:00:30.123Z"
        val initial = requireNotNull(UDomainFormat.parseDateTimePickerInitial(original))
        val changes = listOf(
            initial.copy(dateDigits = "20261129") to "2026-11-29T07:00:00.000Z",
            initial.copy(timeDigits12h = "0401") to "2026-11-28T07:01:00.000Z",
            initial.copy(isAm = true) to "2026-11-27T19:00:00.000Z",
        )

        changes.forEach { (selection, calculated) ->
            assertEquals(calculated, resolveDateTimePickerResult(original, selection, false, calculated))
        }
    }

    @Test
    fun `종일 모드는 같은 날짜라도 계산된 시작과 종료 경계를 사용한다`() {
        val original = "2026-11-28T07:00:30.123Z"
        val selection = requireNotNull(UDomainFormat.parseDateTimePickerInitial(original))

        listOf("2026-11-27T15:00:00.000Z", "2026-11-28T14:59:59.999Z").forEach { boundary ->
            assertEquals(boundary, resolveDateTimePickerResult(original, selection, true, boundary))
        }
    }

    @Test
    fun `초기값이 없거나 잘못되면 새로 계산한 시각을 사용한다`() {
        val selection = DateTimePickerInitial("20261128", "0400", false)
        val calculated = "2026-11-28T07:00:00.000Z"

        listOf(null, "", "invalid").forEach { original ->
            assertEquals(calculated, resolveDateTimePickerResult(original, selection, false, calculated))
        }
    }
}
