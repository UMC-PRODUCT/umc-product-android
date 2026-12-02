package com.umc.presentation.notice

import com.umc.domain.model.ChallengerRecord
import com.umc.domain.model.CurrentGisuMemberInfo
import com.umc.domain.model.UserInfo
import com.umc.domain.model.UserRole
import com.umc.domain.model.organization.GisuItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeGisuOptionsTest {
    private val currentGisu = CurrentGisuMemberInfo(11, 11, null, false, emptyList())

    @Test
    fun `10기 이력만 있으면 참여하지 않은 활성 11기는 제외한다`() {
        val user = UserInfo(challengerRecords = listOf(record(10)), currentGisuMemberInfo = currentGisu)

        assertEquals(listOf(GisuItem(10, 10)), buildNoticeGisuOptions(user, listOf(GisuItem(11, 11, true))))
    }

    @Test
    fun `현재 기수 정보만으로는 조회 기수를 추가하지 않는다`() {
        listOf(currentGisu, currentGisu.copy(isAdmin = true, roleTypes = listOf("SCHOOL_PRESIDENT"))).forEach {
            assertTrue(buildNoticeGisuOptions(UserInfo(currentGisuMemberInfo = it), emptyList()).isEmpty())
        }
    }

    @Test
    fun `활성 기수의 참여 이력이 있으면 포함한다`() {
        val user = UserInfo(challengerRecords = listOf(record(10), record(11)), currentGisuMemberInfo = currentGisu)

        assertEquals(listOf(GisuItem(11, 11), GisuItem(10, 10)), buildNoticeGisuOptions(user, emptyList()))
    }

    @Test
    fun `참여 이력 없이 역할만 있는 기수도 포함한다`() {
        val user = UserInfo(roles = listOf(role(11)), currentGisuMemberInfo = currentGisu)

        assertEquals(listOf(GisuItem(11, 11)), buildNoticeGisuOptions(user, emptyList()))
    }

    @Test
    fun `휴지기에도 본인의 참여 이력과 역할 기수는 유지한다`() {
        val user = UserInfo(challengerRecords = listOf(record(10)), roles = listOf(role(9)))

        assertEquals(listOf(GisuItem(10, 10), GisuItem(9, 9)), buildNoticeGisuOptions(user, emptyList()))
    }

    @Test
    fun `Super Admin은 이력 없이도 비활성 기수를 포함한 전체 기수를 본다`() {
        val active = GisuItem(11, 11, true)
        val past = GisuItem(10, 10)

        assertEquals(listOf(active, past),
            buildNoticeGisuOptions(UserInfo(isSuperAdmin = true), listOf(past, active)))
    }

    @Test
    fun `Super Admin은 전체 목록 로딩 전에도 본인 이력을 사용한다`() {
        val user = UserInfo(isSuperAdmin = true, challengerRecords = listOf(record(10)), roles = listOf(role(9)))

        assertEquals(listOf(GisuItem(10, 10), GisuItem(9, 9)), buildNoticeGisuOptions(user, emptyList()))
    }

    @Test
    fun `중복과 잘못된 기수는 제거하고 서버 활성 정보를 보존한다`() {
        val active = GisuItem(11, 11, true)
        val user = UserInfo(isSuperAdmin = true,
            challengerRecords = listOf(record(11), record(10), record(0)),
            roles = listOf(role(11), role(-1)))

        assertEquals(listOf(active, GisuItem(10, 10)),
            buildNoticeGisuOptions(user, listOf(GisuItem(3, 0), active)))
    }

    private fun record(gisu: Long) = ChallengerRecord(
        challengerId = gisu, memberId = 1, gisuId = gisu, gisu = gisu,
        chapterId = null, chapterName = null, part = null, challengerStatus = "ACTIVE",
        totalPoint = null, name = "", nickname = "", email = "",
        schoolId = 1, schoolName = "", profileImageLink = "", status = "ACTIVE",
    )

    private fun role(gisu: Long) = UserRole(
        id = 1, challengerId = gisu, roleType = "SCHOOL_PRESIDENT",
        chapterId = null, chapterName = null, organizationType = "SCHOOL",
        organizationId = 1, responsiblePart = null, gisuId = gisu, gisu = gisu,
    )
}
