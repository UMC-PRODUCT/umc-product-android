package com.umc.presentation.notice.write

import com.umc.component.theme.AppStrings
import com.umc.domain.model.UserInfo
import com.umc.domain.model.UserRole
import com.umc.domain.model.enums.BoardChipType
import com.umc.domain.model.enums.NoticeWriterRole
import com.umc.domain.model.enums.UserChallengerRole
import com.umc.domain.model.enums.UserPart
import com.umc.domain.model.enums.WriteCategoryType
import com.umc.domain.model.notice.WriteCategory
import com.umc.domain.model.organization.Chapter
import com.umc.domain.model.organization.GisuItem
import com.umc.domain.model.school.SchoolInfo
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
import org.junit.Test

class NoticeWriteExpandedPermissionTest {
    private val active = GisuItem(12, 12, true)
    private val past = GisuItem(9, 9)
    private val chapter = Chapter(5, "지부")
    private val school = SchoolInfo(7, "학교")
    private val gisu = WriteCategory(WriteCategoryType.GISU, "특정 기수")
    private val all = WriteCategory(WriteCategoryType.ALL_GISU, "전체 기수")
    private val expandedRoles = listOf(
        UserChallengerRole.CENTRAL_PRESIDENT,
        UserChallengerRole.CENTRAL_VICE_PRESIDENT,
        UserChallengerRole.CENTRAL_OPERATING_TEAM_MEMBER,
    )

    private fun user(vararg types: UserChallengerRole) = UserInfo(roles = types.mapIndexed { index, type ->
        UserRole(index.toLong(), 1, type.name, null, null, "CENTRAL", null, null, 12, 12)
    })

    private fun profile(user: UserInfo) = applyProfileTarget(NoticeWriteUiState(
        availableGisus = persistentListOf(active, past), title = "제목",
    ), user, active, false, false).state

    private fun specific(type: UserChallengerRole, target: GisuItem): NoticeWriteUiState {
        val initial = profile(user(type))
        val selected = selectTargetCategory(initial, initial.availableCategories.first { it.type == gisu.type }).state
        val state = selectTargetGisu(selected, target).state
        return state.copy(
            organizationGisuId = target.gisuId,
            chapterList = persistentListOf(chapter), schoolList = persistentListOf(school),
        )
    }

    @Test
    fun `확대된 세 역할은 현재와 과거 기수의 전국 지부 학교에 선택적 파트를 보낸다`() {
        expandedRoles.forEach { role ->
            listOf(active, past).forEach { target ->
                val state = specific(role, target)
                assertEquals(target.gisuId, state.targetGisuId)
                assertEquals(listOf(BoardChipType.ALL, BoardChipType.CHAPTER, BoardChipType.SCHOOL, BoardChipType.PART), state.visibleBoardChips)
                assertTrue(state.showTargetGisuSelector)
                assertTrue(state.canSelectPart)
                assertEquals(AppStrings.NOTICE_WRITE_GISU_CLASS_HINT, state.displayBoardHint)
                listOf<UserPart?>(null, *UserPart.filtersOf(target.generation).toTypedArray()).forEach { part ->
                    val nationwide = buildNoticeTargetRequest(state.copy(isAllSelected = part == null, selectedPart = part))
                    val chapterTarget = buildNoticeTargetRequest(state.copy(selectedChapter = chapter, selectedPart = part))
                    val schoolTarget = buildNoticeTargetRequest(state.copy(selectedSchool = school, selectedPart = part))
                    listOf(nationwide, chapterTarget, schoolTarget).forEach { request ->
                        assertNotNull(request)
                        assertEquals(target.gisuId, request?.targetGisuId)
                        assertEquals(listOfNotNull(part?.name), request?.targetParts)
                        assertEquals("CHALLENGER", request?.targetNoticeTab)
                    }
                    assertNull(nationwide?.targetSchoolId)
                    assertNull(nationwide?.targetChapterId)
                    assertEquals(5, chapterTarget?.targetChapterId)
                    assertNull(chapterTarget?.targetSchoolId)
                    assertEquals(7, schoolTarget?.targetSchoolId)
                    assertNull(schoolTarget?.targetChapterId)
                }
                assertNotNull(state.copy(selectedChapter = chapter, selectedPart = UserPart.PLAN).categoryHint)
            }
        }
    }

    @Test
    fun `확대 역할의 전체 기수는 필터 없이 보내고 잔류 필터는 거절한다`() {
        expandedRoles.forEach { role ->
            val selected = specific(role, past).copy(selectedChapter = chapter, selectedPart = UserPart.PLAN)
            val after = selectTargetCategory(selected, selected.availableCategories.first { it.type == all.type }).state
            assertNull(after.selectedChapter)
            assertNull(after.selectedPart)
            assertTrue(after.visibleBoardChips.isEmpty())
            assertFalse(after.showTargetGisuSelector)
            val request = requireNotNull(buildNoticeTargetRequest(after))
            assertNull(request.targetGisuId)
            assertNull(request.targetChapterId)
            assertNull(request.targetSchoolId)
            assertTrue(request.targetParts.isEmpty())
            assertEquals("CHALLENGER", request.targetNoticeTab)
            listOf(after.copy(selectedChapter = chapter), after.copy(selectedSchool = school),
                after.copy(selectedPart = UserPart.PLAN), after.copy(isStaffSelected = true),
                after.copy(isAllSelected = true)).forEach { assertNull(buildNoticeTargetRequest(it)) }
        }
    }

    @Test
    fun `교육국원은 전국과 활성 기수 파트만 유지하고 확대 요청은 거절한다`() {
        val initial = profile(user(UserChallengerRole.CENTRAL_EDUCATION_TEAM_MEMBER))
        assertEquals(NoticeWriterRole.CENTRAL_STAFF, initial.writerRole)
        assertFalse(initial.availableCategories.any { it.type == all.type })
        val state = initial.copy(selectedCategory = gisu,
            chapterList = persistentListOf(chapter), schoolList = persistentListOf(school), organizationGisuId = 12)
        assertEquals(listOf(BoardChipType.ALL, BoardChipType.PART), state.visibleBoardChips)
        assertFalse(state.showTargetGisuSelector)
        assertFalse(selectTargetGisu(state, past).accepted)
        assertNotNull(buildNoticeTargetRequest(state.copy(selectedPart = UserPart.PLAN)))
        listOf(state.copy(selectedCategory = all), state.copy(selectedChapter = chapter),
            state.copy(selectedSchool = school), state.copy(targetGisuId = 9, isAllSelected = true),
            state.copy(targetGisuId = 9, selectedPart = UserPart.PLAN)).forEach {
            assertNull(buildNoticeTargetRequest(it))
        }
    }

    @Test
    fun `조직은 현재 대상 기수 목록에서만 허용하고 지부 학교 동시 지정과 잘못된 ID를 거절한다`() {
        val state = specific(UserChallengerRole.CENTRAL_OPERATING_TEAM_MEMBER, past)
        val invalid = Chapter(0, "잘못된 지부")
        listOf(state.copy(selectedChapter = chapter, selectedSchool = school),
            state.copy(selectedChapter = chapter, organizationGisuId = 12),
            state.copy(selectedSchool = school, organizationGisuId = null),
            state.copy(selectedChapter = Chapter(99, "없는 지부")),
            state.copy(selectedSchool = SchoolInfo(99, "없는 학교")),
            state.copy(selectedChapter = invalid, chapterList = persistentListOf(invalid)),
            state.copy(isStaffSelected = true, selectedPart = UserPart.PLAN),
            state.copy(targetGisuId = 999, isAllSelected = true)).forEach {
            assertNull(buildNoticeTargetRequest(it))
        }
    }

    @Test
    fun `같은 중앙 그룹 안에서 운영국 권한을 잃으면 기수 카테고리 필터와 직접 선택을 초기화한다`() {
        val before = specific(UserChallengerRole.CENTRAL_OPERATING_TEAM_MEMBER, past)
            .copy(selectedChapter = chapter, selectedPart = UserPart.PLAN)
        val result = applyProfileTarget(before, user(UserChallengerRole.CENTRAL_EDUCATION_TEAM_MEMBER), active, true, true)
        assertEquals(before.writerRole, result.state.writerRole)
        assertFalse(result.state.isCentralOperatingMember)
        assertTrue(result.resetUserSelection)
        assertEquals(12, result.state.targetGisuId)
        assertEquals(gisu.type, result.state.selectedCategory?.type)
        assertNull(result.state.selectedChapter)
        assertNull(result.state.selectedPart)
        assertEquals(before.title, result.state.title)
        assertFalse(result.state.availableCategories.any { it.type == all.type })
    }

    @Test
    fun `겸임은 운영국 권한을 얻고 과거 운영국 이력과 권한 없음은 확대하지 않는다`() {
        val dual = user(UserChallengerRole.CENTRAL_EDUCATION_TEAM_MEMBER, UserChallengerRole.CENTRAL_OPERATING_TEAM_MEMBER)
        assertTrue(profile(dual).challengerPermission.canWriteAllGisu)
        val historic = dual.copy(roles = dual.roles.map {
            if (it.roleType == UserChallengerRole.CENTRAL_OPERATING_TEAM_MEMBER.name) it.copy(gisuId = 9) else it
        })
        assertFalse(profile(historic).challengerPermission.canWriteAllGisu)
        val state = specific(UserChallengerRole.CENTRAL_OPERATING_TEAM_MEMBER, active)
        val removed = applyProfileTarget(state, UserInfo(), active, true, true).state
        assertNull(removed.writerRole)
        assertFalse(removed.isCentralOperatingMember)
        assertNull(buildNoticeTargetRequest(removed))
    }

    @Test
    fun `운영국 확대는 운영진 대상과 대상 잠금에 전파하지 않는다`() {
        val state = specific(UserChallengerRole.CENTRAL_OPERATING_TEAM_MEMBER, past)
        val staff = state.availableCategories.first { it.type == WriteCategoryType.SCHOOL_CORE }
        val after = selectTargetCategory(state, staff).state
        assertEquals(12, after.targetGisuId)
        assertFalse(after.showTargetGisuSelector)
        assertEquals("SCHOOL_CORE", buildNoticeTargetRequest(after)?.targetNoticeTab)
        assertNull(buildNoticeTargetRequest(after.copy(targetGisuId = 9)))
        assertNull(buildNoticeTargetRequest(after.copy(selectedSchool = school)))
        assertNull(buildNoticeTargetRequest(after.copy(selectedCategory = WriteCategory(WriteCategoryType.CENTRAL_STAFF, "중앙"))))
        listOf(state.copy(isEditMode = true), state.copy(createdNoticeId = 42)).forEach { locked ->
            assertFalse(selectTargetGisu(locked, active).accepted)
            assertFalse(selectTargetCategory(locked, all).accepted)
        }
    }
}
