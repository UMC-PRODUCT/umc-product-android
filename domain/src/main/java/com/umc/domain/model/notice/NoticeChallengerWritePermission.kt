package com.umc.domain.model.notice

import com.umc.domain.model.UserInfo
import com.umc.domain.model.enums.NoticeWriterRole
import com.umc.domain.model.enums.UserChallengerRole

/** CHALLENGER 공지에만 적용한다. 중앙 운영국과 교육국의 기존 작성자 그룹은 유지한다. */
data class NoticeChallengerWritePermission(
    val canWriteAllGisu: Boolean,
    val canSelectOrganization: Boolean,
    val canSelectOtherGisu: Boolean,
    val canSelectPastPart: Boolean,
) {
    companion object {
        fun of(role: NoticeWriterRole?, isCentralOperatingMember: Boolean = false): NoticeChallengerWritePermission {
            val expanded = role == NoticeWriterRole.CENTRAL_CORE ||
                (role == NoticeWriterRole.CENTRAL_STAFF && isCentralOperatingMember)
            val central = expanded || role == NoticeWriterRole.SUPER_ADMIN
            return NoticeChallengerWritePermission(central, central, central, expanded)
        }
    }
}

/** 과거 기수의 운영국 이력은 현재 작성 권한을 확대하지 않는다. */
fun UserInfo.isCentralOperatingNoticeMember(authorityGisuId: Long): Boolean =
    authorityGisuId > 0 && UserChallengerRole.CENTRAL_OPERATING_TEAM_MEMBER in noticeRolesForGisu(authorityGisuId)
