package com.umc.presentation.act.normal.challenger

import com.umc.domain.model.UserInfo
import com.umc.domain.model.act.challenger.ChallengerManagementFilters
import com.umc.domain.model.organization.GisuItem
import com.umc.presentation.act.admin.challenger.AdminChallengerFilterUi
import com.umc.presentation.act.admin.challenger.AdminChallengerFiltersUi
import com.umc.presentation.act.admin.challenger.toFiltersUi

/**
 * 일반 멤버 목록의 조회 범위. 필터 칩과 목록 조회 조건을 정한다.
 *
 * 어드민 목록(#410)과 같이 고를 수 있는 칩만 보인다. 고를 수 없는 칩은 고정으로 넘기고, 칩 줄이 고정 칩을 그리지 않는다.
 * 기수는 늘 활성 기수로 고정이라 보이지 않고, 지부·학교 칩은 전 학교 범위에서 지부·학교 목록을 받은 뒤에만 보인다.
 * 파트 칩은 늘 고를 수 있어 보인다.
 * 실제 학교 범위는 data 계층이 같은 규칙([com.umc.domain.model.act.challenger.canSearchAllSchools])으로 정한다.
 */
sealed interface NormalChallengerFilterScope {
    /** 내 정보를 확인하는 중 */
    data object Loading : NormalChallengerFilterScope

    /** 내 정보를 불러오지 못했다. 다음 탭 진입이나 다시 시도 때 다시 확인한다. */
    data object Unavailable : NormalChallengerFilterScope

    /** 본인 학교만 본다. 학교와 기수는 data 계층이 고정하므로 바꿀 수 있는 조건이 없다. */
    data object OwnSchool : NormalChallengerFilterScope

    /**
     * 전 학교를 본다(최고 관리자·활성 기수 중앙운영사무국). [gisu]는 조회할 활성 기수다.
     * [filters]가 있으면 지부·학교를 고를 수 있고, 없으면 목록을 받는 중이거나 받지 못한 것이라 전체를 조회한다.
     */
    data class AllSchools(
        val gisu: GisuItem?,
        val filters: ChallengerManagementFilters? = null,
    ) : NormalChallengerFilterScope
}

/** 전 학교 범위의 지부·학교 선택 상태. 본인 학교 범위나 목록을 받기 전에는 null이다. */
internal val NormalChallengerFilterScope.organizationFilters: ChallengerManagementFilters?
    get() = (this as? NormalChallengerFilterScope.AllSchools)?.filters

/** 전 학교 범위인데 조회할 활성 기수를 확인하지 못했다. 관리자 검색은 기수가 필수라 목록을 요청하지 않는다. */
internal val NormalChallengerFilterScope.isMissingActiveGisu: Boolean
    get() = this is NormalChallengerFilterScope.AllSchools && gisu == null

/** 목록 조회에 직접 넣는 기수·지부·학교 조건. */
internal data class ListCondition(val gisuId: Long?, val chapterId: Long?, val schoolId: Long?)

/**
 * 지금 범위의 조회 조건. 마지막 목록 요청의 조건과 다르면 목록을 다시 받아야 한다.
 *
 * 전 학교 범위는 관리자 검색으로 조회하며 기수가 필수라 활성 기수를 명시한다.
 * 본인 학교 범위는 data 계층이 본인 학교와 활성 기수로 고정하므로 조건을 넣지 않는다(null).
 */
internal val NormalChallengerFilterScope.listCondition: ListCondition?
    get() {
        val scope = this as? NormalChallengerFilterScope.AllSchools ?: return null
        val condition = ListCondition(
            gisuId = scope.gisu?.gisuId?.toLong(),
            chapterId = scope.filters?.chapterId,
            schoolId = scope.filters?.schoolId,
        )
        return condition.takeUnless { it.gisuId == null && it.chapterId == null && it.schoolId == null }
    }

/** 지부·학교를 고를 수 있는 전 학교 범위가 아니면 기수·지부·학교 칩을 모두 고정(보이지 않음)으로 둔다. */
internal fun NormalChallengerFilterScope.toFiltersUi(): AdminChallengerFiltersUi =
    organizationFilters?.toFiltersUi(gisu = unselectableChip)
        ?: AdminChallengerFiltersUi(gisu = unselectableChip, chapter = unselectableChip, school = unselectableChip)

internal fun NormalChallengerUiState.filterUi(): AdminChallengerFiltersUi = filterScope.toFiltersUi()

/** 프로필의 활성 기수. 전 학교 범위에서 조회하고 지부·학교 목록을 받을 기수로 쓴다. */
internal fun UserInfo.activeGisuOrNull(): GisuItem? = currentGisuMemberInfo
    ?.takeIf { it.gisuId > 0 && it.generation > 0 }
    ?.let { GisuItem(gisuId = it.gisuId.toInt(), generation = it.generation.toInt(), isActive = true) }

// 고를 수 없는 칩. 칩 줄은 고정 칩을 그리지 않는다.
private val unselectableChip = AdminChallengerFilterUi(isFixed = true)
