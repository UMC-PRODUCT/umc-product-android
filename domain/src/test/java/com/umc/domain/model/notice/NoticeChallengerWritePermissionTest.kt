package com.umc.domain.model.notice

import com.umc.domain.model.UserInfo
import com.umc.domain.model.UserRole
import com.umc.domain.model.enums.NoticeWriterRole
import com.umc.domain.model.enums.UserChallengerRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeChallengerWritePermissionTest {
    @Test
    fun `총괄단과 운영국원만 과거 기수 파트 권한을 얻는다`() {
        NoticeWriterRole.entries.forEach { role ->
            listOf(false, true).forEach { operating ->
                val permission = NoticeChallengerWritePermission.of(role, operating)
                val expanded = role == NoticeWriterRole.CENTRAL_CORE ||
                    (role == NoticeWriterRole.CENTRAL_STAFF && operating)
                assertEquals(expanded, permission.canSelectPastPart)
                assertEquals(expanded || role == NoticeWriterRole.SUPER_ADMIN, permission.canWriteAllGisu)
                assertEquals(permission.canWriteAllGisu, permission.canSelectOrganization)
                assertEquals(permission.canWriteAllGisu, permission.canSelectOtherGisu)
            }
        }
        assertFalse(NoticeChallengerWritePermission.of(null, true).canWriteAllGisu)
    }

    @Test
    fun `운영국과 교육국 그룹은 유지하고 활성 기수의 실제 역할로 확대한다`() {
        val operating = role(UserChallengerRole.CENTRAL_OPERATING_TEAM_MEMBER, 12)
        val education = role(UserChallengerRole.CENTRAL_EDUCATION_TEAM_MEMBER, 12)
        val user = UserInfo(roles = listOf(education, operating))
        assertEquals(NoticeWriterRole.CENTRAL_STAFF, user.noticeWriterRole(12))
        assertTrue(user.isCentralOperatingNoticeMember(12))
        assertFalse(user.copy(roles = listOf(education)).isCentralOperatingNoticeMember(12))
        assertFalse(user.copy(roles = listOf(education, operating.copy(gisuId = 9))).isCentralOperatingNoticeMember(12))
        assertFalse(user.isCentralOperatingNoticeMember(0))
        assertFalse(UserInfo().isCentralOperatingNoticeMember(12))
    }

    private fun role(type: UserChallengerRole, gisuId: Long) = UserRole(
        id = 1, challengerId = 1, roleType = type.name, chapterId = null, chapterName = null,
        organizationType = "CENTRAL", organizationId = null, responsiblePart = null,
        gisuId = gisuId, gisu = gisuId,
    )
}
