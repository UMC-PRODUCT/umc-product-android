package com.umc.presentation.notice.write

import com.umc.domain.model.enums.BoardChipType
import com.umc.domain.model.enums.NoticeWriterRole
import com.umc.domain.model.enums.UserPart
import com.umc.domain.model.enums.WriteCategoryType
import com.umc.domain.model.notice.WriteCategory
import com.umc.domain.model.organization.GisuItem
import com.umc.domain.model.organization.Chapter
import com.umc.domain.model.school.SchoolInfo
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeWritePartPolicyTest {
    private val active = GisuItem(120, 12, true)
    private val past = GisuItem(90, 9)
    private val category = WriteCategory(WriteCategoryType.GISU, "특정 기수")

    private fun state(target: GisuItem) = NoticeWriteUiState(
        writerRole = NoticeWriterRole.CENTRAL_STAFF, isCentralOperatingMember = true,
        targetGisuId = target.gisuId, authorityGisuId = active.gisuId,
        availableGisus = persistentListOf(active, past),
        selectedCategory = category, availableCategories = persistentListOf(category),
        boardChips = persistentListOf(BoardChipType.ALL, BoardChipType.CHAPTER, BoardChipType.SCHOOL, BoardChipType.PART),
    )

    @Test
    fun `9기는 이전 파트와 12기는 현재 파트 목록을 제공하고 기수 ID와 번호를 구분한다`() {
        assertEquals(listOf(UserPart.PLAN, UserPart.DESIGN, UserPart.WEB, UserPart.ANDROID,
            UserPart.IOS, UserPart.NODEJS, UserPart.SPRINGBOOT), state(past).selectableParts)
        assertEquals(listOf(UserPart.PLAN, UserPart.DESIGN, UserPart.WEB_PRODUCT_ENGINEER,
            UserPart.MOBILE_PRODUCT_ENGINEER), state(active).selectableParts)
    }

    @Test
    fun `과거 기수는 Android를 선택하고 요청하며 Web PE는 거절한다`() {
        val before = state(past).copy(isAllSelected = true)
        val after = selectNoticePart(before, UserPart.ANDROID)
        assertEquals(UserPart.ANDROID, after.selectedPart)
        assertFalse(after.isAllSelected)
        assertEquals(listOf("ANDROID"), buildNoticeTargetRequest(after)?.targetParts)
        assertSame(before, selectNoticePart(before, UserPart.WEB_PRODUCT_ENGINEER))
        assertNull(buildNoticeTargetRequest(before.copy(isAllSelected = false, selectedPart = UserPart.WEB_PRODUCT_ENGINEER)))
    }

    @Test
    fun `현재 기수는 Web PE를 선택하고 요청하며 Android는 거절한다`() {
        val before = state(active)
        val after = selectNoticePart(before, UserPart.WEB_PRODUCT_ENGINEER)
        assertEquals(UserPart.WEB_PRODUCT_ENGINEER, after.selectedPart)
        assertEquals(listOf("WEB_PRODUCT_ENGINEER"), buildNoticeTargetRequest(after)?.targetParts)
        assertSame(before, selectNoticePart(before, UserPart.ANDROID))
        assertNull(buildNoticeTargetRequest(before.copy(selectedPart = UserPart.ANDROID)))
    }

    @Test
    fun `기수별로 다른 파트는 세 확대 역할의 선택과 요청에서 모두 거절한다`() {
        listOf(NoticeWriterRole.CENTRAL_CORE, NoticeWriterRole.CENTRAL_STAFF).forEach { role ->
            listOf(active, past).forEach { target ->
                val before = state(target).copy(writerRole = role)
                val allowed = if (target == past) UserPart.legacy else UserPart.current
                UserPart.entries.forEach { part ->
                    val after = selectNoticePart(before, part)
                    val request = buildNoticeTargetRequest(before.copy(selectedPart = part))
                    if (part in allowed) {
                        assertEquals(part, after.selectedPart)
                        assertNotNull(request)
                    } else {
                        assertSame(before, after)
                        assertNull(request)
                    }
                }
            }
        }
    }

    @Test
    fun `기수 전환은 기존 조직과 파트를 해제하고 이전 시트 콜백을 거절한다`() {
        val before = state(active).copy(
            selectedPart = UserPart.WEB_PRODUCT_ENGINEER, selectedChapter = Chapter(5, "현재 기수 지부"),
            selectedSchool = SchoolInfo(7, "현재 기수 학교"),
        )
        val after = selectTargetGisu(before, past).state
        assertEquals(past.gisuId, after.targetGisuId)
        assertNull(after.selectedPart)
        assertNull(after.selectedChapter)
        assertNull(after.selectedSchool)
        assertSame(after, selectNoticePart(after, UserPart.PLAN, active.gisuId))
        assertSame(after, selectNoticePart(after, UserPart.WEB_PRODUCT_ENGINEER))
        assertEquals(UserPart.ANDROID, selectNoticePart(after, UserPart.ANDROID).selectedPart)
        val back = selectTargetGisu(after.copy(selectedPart = UserPart.ANDROID), active).state
        assertNull(back.selectedPart)
        assertSame(back, selectNoticePart(back, UserPart.ANDROID))
    }

    @Test
    fun `기수 미확인과 전체 기수에는 파트를 제공하거나 발행하지 않는다`() {
        val base = state(active)
        listOf(
            base.copy(targetGisuId = null),
            base.copy(targetGisuId = 999),
            base.copy(availableGisus = persistentListOf(GisuItem(120, 0))),
            base.copy(selectedCategory = WriteCategory(WriteCategoryType.ALL_GISU, "전체 기수")),
        ).forEach { before ->
            assertTrue(before.selectableParts.isEmpty())
            assertFalse(before.canSelectPart)
            assertSame(before, selectNoticePart(before, UserPart.PLAN))
            assertNull(buildNoticeTargetRequest(before.copy(selectedPart = UserPart.PLAN)))
        }
    }

    @Test
    fun `파트 체계 수정이 대상 잠금과 기존 교육국 및 Super Admin의 과거 기수 제한을 풀지 않는다`() {
        val before = state(past)
        listOf(
            before.copy(isEditMode = true), before.copy(createdNoticeId = 42),
            before.copy(isCentralOperatingMember = false),
            before.copy(writerRole = NoticeWriterRole.SUPER_ADMIN),
        ).forEach { assertSame(it, selectNoticePart(it, UserPart.ANDROID)) }
        assertNull(buildNoticeTargetRequest(before.copy(isCentralOperatingMember = false, selectedPart = UserPart.ANDROID)))
        assertNull(buildNoticeTargetRequest(before.copy(writerRole = NoticeWriterRole.SUPER_ADMIN, selectedPart = UserPart.ANDROID)))
    }
}
