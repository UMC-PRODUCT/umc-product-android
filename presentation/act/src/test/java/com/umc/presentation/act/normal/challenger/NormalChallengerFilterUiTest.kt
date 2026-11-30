package com.umc.presentation.act.normal.challenger

import com.umc.domain.model.CurrentGisuMemberInfo
import com.umc.domain.model.UserInfo
import com.umc.domain.model.act.challenger.ChallengerManagementFilters
import com.umc.domain.model.organization.Chapter
import com.umc.domain.model.organization.ChapterWithSchool
import com.umc.domain.model.organization.GisuItem
import com.umc.domain.model.school.SchoolInfo
import com.umc.presentation.act.admin.challenger.AdminChallengerFiltersUi
import org.junit.Assert.*
import org.junit.Test

class NormalChallengerFilterUiTest {
    private val gisu = GisuItem(2, 12, isActive = true)
    private val organization = ChapterWithSchool(
        listOf(Chapter(4, "서울"), Chapter(5, "경기")),
        listOf(SchoolInfo(10, "가대학교"), SchoolInfo(20, "나대학교"), SchoolInfo(30, "다대학교")),
        mapOf(4 to listOf(10, 30), 5 to listOf(20)),
    )

    private val AdminChallengerFiltersUi.allHidden get() = gisu.isHidden && chapter.isHidden && school.isHidden

    @Test fun `바꿀 수 있는 칩이 없는 범위는 기수 지부 학교 칩을 모두 숨긴다`() {
        assertTrue(NormalChallengerFilterScope.Loading.toFiltersUi().allHidden)
        assertTrue(NormalChallengerFilterScope.Unavailable.toFiltersUi().allHidden)
        // 본인 학교 범위는 기수·지부·학교가 모두 고정이라 파트 칩만 남는다.
        assertTrue(NormalChallengerFilterScope.OwnSchool.toFiltersUi().allHidden)
        // 전 학교 범위라도 지부·학교 목록을 받는 중이거나 받지 못했으면 고를 수 없으니 숨긴다.
        assertTrue(NormalChallengerFilterScope.AllSchools(gisu).toFiltersUi().allHidden)
        assertTrue(NormalChallengerFilterScope.AllSchools(gisu = null).toFiltersUi().allHidden)
    }

    @Test fun `전 학교 범위는 고를 수 있는 지부와 학교 칩만 보이고 기수는 숨긴다`() {
        val filters = ChallengerManagementFilters.allSchools(gisu, organization).selectChapter(4)
        val ui = NormalChallengerFilterScope.AllSchools(gisu, filters).toFiltersUi()
        assertTrue(ui.gisu.isHidden)
        listOf(ui.chapter, ui.school).forEach {
            assertFalse(it.isHidden)
            assertFalse(it.isFixed)
        }
        assertEquals("서울", ui.chapter.selectedOption?.label)
        assertEquals(listOf(4L, 5L), ui.chapter.options.map { it.id })
        // 고른 지부에 속한 학교만 선택지로 보인다.
        assertEquals(listOf(10L, 30L), ui.school.options.map { it.id })
        assertNull(ui.school.selectedOption)
    }

    @Test fun `전 학교 범위는 활성 기수와 고른 지부 학교로 목록을 조회한다`() {
        val all = ChallengerManagementFilters.allSchools(gisu, organization)
        // 기수를 생략하면 서버가 지난 기수까지 돌려주므로, 지부·학교를 고르지 않아도 활성 기수는 보낸다.
        assertEquals(ListCondition(gisuId = 2, chapterId = null, schoolId = null), NormalChallengerFilterScope.AllSchools(gisu, all).listCondition)
        assertEquals(ListCondition(gisuId = 2, chapterId = null, schoolId = null), NormalChallengerFilterScope.AllSchools(gisu).listCondition)
        assertEquals(
            ListCondition(gisuId = 2, chapterId = 5, schoolId = null),
            NormalChallengerFilterScope.AllSchools(gisu, all.selectChapter(5)).listCondition,
        )
        assertEquals(
            ListCondition(gisuId = 2, chapterId = 5, schoolId = 20),
            NormalChallengerFilterScope.AllSchools(gisu, all.selectChapter(5).selectSchool(20)).listCondition,
        )
        assertEquals(
            ListCondition(gisuId = 2, chapterId = null, schoolId = 20),
            NormalChallengerFilterScope.AllSchools(gisu, all.selectSchool(20)).listCondition,
        )
        assertEquals(all, NormalChallengerFilterScope.AllSchools(gisu, all).organizationFilters)
        // 활성 기수를 모르면 조건을 넣지 않는다.
        assertNull(NormalChallengerFilterScope.AllSchools(gisu = null).listCondition)
    }

    @Test fun `본인 학교 범위와 확인 중에는 조회 조건을 넣지 않는다`() {
        // 본인 학교 범위는 data 계층이 본인 학교와 활성 기수로 고정한다.
        assertNull(NormalChallengerFilterScope.OwnSchool.organizationFilters)
        assertNull(NormalChallengerFilterScope.OwnSchool.listCondition)
        assertNull(NormalChallengerFilterScope.Loading.listCondition)
        assertNull(NormalChallengerFilterScope.Unavailable.listCondition)
    }

    @Test fun `프로필의 활성 기수는 값이 올바를 때만 쓴다`() {
        fun user(info: CurrentGisuMemberInfo?) = UserInfo(id = 1, schoolId = 10, currentGisuMemberInfo = info)
        assertEquals(
            GisuItem(2, 12, isActive = true),
            user(CurrentGisuMemberInfo(2, 12, null, isAdmin = false, roleTypes = emptyList())).activeGisuOrNull(),
        )
        assertNull(user(null).activeGisuOrNull())
        assertNull(user(CurrentGisuMemberInfo(0, 12, null, isAdmin = false, roleTypes = emptyList())).activeGisuOrNull())
    }
}
