package com.umc.presentation.act.normal.challenger

import androidx.lifecycle.viewModelScope
import com.umc.component.base.BaseViewModel
import com.umc.component.base.UiEvent
import com.umc.component.base.UiState
import com.umc.component.theme.AppStrings
import com.umc.domain.model.UserInfo
import com.umc.domain.model.enums.UserChallengerRole
import com.umc.domain.model.act.challenger.ChallengerInfoDialogModel
import com.umc.domain.model.act.challenger.ChallengerManagementFilters
import com.umc.domain.model.act.challenger.UserChallenger
import com.umc.domain.model.act.challenger.canSearchAllSchools
import com.umc.domain.model.base.ApiState
import com.umc.domain.model.enums.UserPart
import com.umc.domain.usecase.appDataStore.GetUserInfoUseCase
import com.umc.domain.usecase.challenger.GetChallengerDetailUseCase
import com.umc.domain.usecase.challenger.GetChallengerListUseCase
import com.umc.domain.usecase.member.GetMyProfileUseCase
import com.umc.domain.usecase.organization.GetActiveGisuUseCase
import com.umc.domain.usecase.organization.GetChapterWithSchoolUseCase
import com.umc.presentation.act.admin.challenger.AdminChallengerFilterOption
import com.umc.presentation.act.admin.challenger.AdminChallengerFilterType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val PAGE_SIZE = 100
private const val MAX_PAGES = 20

@HiltViewModel
class NormalChallengerViewModel @Inject constructor(
    private val getNormalChallengerListUseCase: GetChallengerListUseCase,
    private val getNormalChallengerDetailUseCase: GetChallengerDetailUseCase,
    private val getUserInfoUseCase: GetUserInfoUseCase,
    private val getMyProfileUseCase: GetMyProfileUseCase,
    private val getActiveGisuUseCase: GetActiveGisuUseCase,
    private val getChapterWithSchoolUseCase: GetChapterWithSchoolUseCase,
) : BaseViewModel<NormalChallengerUiState, NormalChallengerEvent>(
    NormalChallengerUiState()
) {
    private var challengerListJob: Job? = null
    private var filterScopeJob: Job? = null

    // 목록을 한 번이라도 요청했는지와, 마지막으로 시작한 목록 요청의 조건(null은 조건 없음)
    private var hasRequestedList = false
    private var requestedCondition: ListCondition? = null

    fun onSearchKeywordChanged(keyword: String) {
        updateState { copy(searchKeyword = keyword) }
        getChallengers(
            keyword = keyword.trim().takeIf { it.isNotEmpty() },
            debounce = true
        )
    }

    fun refresh() {
        loadFilterScope()
        // 범위를 아직 모르면(첫 진입) 조건 없이 먼저 받지 않고, 범위를 정한 뒤 그 조건으로 받는다.
        // 그사이 검색·파트 선택으로 보낸 요청이 실패한 뒤 다시 시도한 경우에도 범위를 정하면 반드시 다시 받는다.
        if (uiState.value.filterScope == NormalChallengerFilterScope.Loading) {
            hasRequestedList = false
            return
        }
        // 이미 목록이 있으면 탭 재진입 때 깜빡임 없이 조용히 갱신하고, 비었거나 오류였으면 로딩을 보인다.
        getChallengers(showLoading = uiState.value.sections.isEmpty())
    }

    /**
     * 탭에 들어올 때마다 내 정보로 필터 칩의 범위를 다시 정한다.
     * 전 학교 범위의 지부·학교 목록은 기수가 같으면 다시 받지 않고 고른 값도 유지한다.
     * 범위를 정할 때마다 칩의 조건과 마지막 목록 요청의 조건을 맞춘다([syncListWithFilterScope]).
     */
    private fun loadFilterScope() {
        filterScopeJob?.cancel()
        filterScopeJob = viewModelScope.launch {
            val user = loadSearchUser()
            currentCoroutineContext().ensureActive()
            if (user == null) {
                updateState { copy(filterScope = NormalChallengerFilterScope.Unavailable) }
                syncListWithFilterScope()
                return@launch
            }
            if (!user.canSearchAllSchools()) {
                updateState { copy(filterScope = NormalChallengerFilterScope.OwnSchool) }
                syncListWithFilterScope()
                return@launch
            }
            val gisu = user.activeGisuOrNull()
                ?: (getActiveGisuUseCase() as? ApiState.Success)?.data?.takeIf { it.gisuId > 0 && it.generation > 0 }
            currentCoroutineContext().ensureActive()
            // 활성 기수를 받는 사이에 사용자가 지부·학교를 골랐을 수 있으므로 지금 상태로 판단한다.
            // 같은 기수의 지부·학교 목록이 이미 있으면 고른 값과 함께 그대로 쓰고,
            // 활성 기수만 확인하지 못했을 때도 쓰던 범위를 지우지 않는다.
            val current = uiState.value.filterScope.organizationFilters
            if (current != null && (gisu == null || current.gisu.gisuId == gisu.gisuId)) {
                syncListWithFilterScope()
                return@launch
            }

            updateState {
                copy(filterScope = NormalChallengerFilterScope.AllSchools(gisu))
            }
            syncListWithFilterScope()
            if (gisu == null) return@launch

            val organization = getChapterWithSchoolUseCase(gisu.gisuId)
            currentCoroutineContext().ensureActive()
            // 지부·학교 목록을 받지 못해도 목록은 전체로 보이고, 두 칩만 숨긴다.
            updateState {
                copy(
                    filterScope = NormalChallengerFilterScope.AllSchools(
                        gisu = gisu,
                        filters = (organization as? ApiState.Success)?.data
                            ?.let { ChallengerManagementFilters.allSchools(gisu, it) },
                    )
                )
            }
            syncListWithFilterScope()
        }
    }

    // 아직 목록을 받지 않았거나, 칩이 보여 주는 조건과 마지막 목록 요청의 조건이 다르면 다시 조회한다.
    // 범위를 확인하는 사이에 사용자가 지부·학교를 골랐거나 범위가 바뀌어도 칩과 다른 조건의 목록이 남지 않는다.
    private fun syncListWithFilterScope() {
        if (!hasRequestedList || uiState.value.filterScope.listCondition != requestedCondition) getChallengers()
    }

    // data 계층의 검색 범위와 같은 정보로 판단하도록, 저장된 내 정보를 먼저 쓰고 없으면 서버에서 받는다.
    private suspend fun loadSearchUser(): UserInfo? {
        val cached = getUserInfoUseCase().first()
        if (cached.id > 0 && cached.schoolId > 0) return cached
        return (getMyProfileUseCase() as? ApiState.Success)?.data?.takeIf { it.id > 0 }
    }

    /** 전 학교 범위에서만 지부·학교를 바꿀 수 있다. 기수는 활성 기수로 고정이라 바꾸지 않는다. */
    fun selectFilter(type: AdminChallengerFilterType, option: AdminChallengerFilterOption?) {
        val scope = uiState.value.filterScope as? NormalChallengerFilterScope.AllSchools ?: return
        val current = scope.filters ?: return
        val next = when (type) {
            AdminChallengerFilterType.CHAPTER -> current.selectChapter(option?.id)
            AdminChallengerFilterType.SCHOOL -> current.selectSchool(option?.id)
            AdminChallengerFilterType.GISU -> return
        }
        if (next == current) return
        updateState { copy(filterScope = scope.copy(filters = next)) }
        getChallengers()
    }

    fun openPartFilter() {
        updateState { copy(isPartFilterVisible = true) }
    }

    fun dismissPartFilter() {
        updateState { copy(isPartFilterVisible = false) }
    }

    fun selectPartFilter(part: UserPart) {
        val nextPart = part.takeUnless { uiState.value.selectedPart == it }
        updateState { copy(selectedPart = nextPart, isPartFilterVisible = false) }
        getChallengers(selectedPart = nextPart)
    }

    // 기수·지부·학교 조건은 요청을 시작할 때 캡처해 페이지 사이에 조건이 섞이지 않게 한다.
    private fun getChallengers(
        keyword: String? = uiState.value.searchKeyword.trim().takeIf { it.isNotEmpty() },
        debounce: Boolean = false,
        selectedPart: UserPart? = uiState.value.selectedPart,
        showLoading: Boolean = true,
        condition: ListCondition? = uiState.value.filterScope.listCondition,
    ) {
        challengerListJob?.cancel()
        hasRequestedList = true
        requestedCondition = condition
        // 전 학교 범위는 관리자 검색이라 기수가 필수다. 활성 기수를 확인하지 못했으면 요청하지 않고 다시 시도를 안내한다.
        if (uiState.value.filterScope.isMissingActiveGisu) {
            updateState {
                copy(
                    loadState = NormalChallengerLoadState.ERROR,
                    sections = persistentListOf(),
                    loadErrorMessage = AppStrings.STUDY_SCHEDULE_GISU_LOAD_ERROR,
                )
            }
            return
        }
        challengerListJob = viewModelScope.launch {
            if (debounce) delay(300)
            // 이전 검색 결과가 로딩·오류 화면 뒤에 남지 않도록 비운다. 조용한 갱신(탭 재진입)은 목록을 그대로 둔다.
            if (showLoading) {
                updateState { copy(loadState = NormalChallengerLoadState.LOADING, sections = persistentListOf()) }
            }
            startLoading()

            val response = fetchChallengers(keyword, selectedPart, condition)
            // apiCall 이 CancellationException 을 Fail 로 삼키므로, 취소된 조회가 상태를 덮어쓰지 않게 한다.
            currentCoroutineContext().ensureActive()

            resultResponse(
                response = response,
                successCallback = { challengers ->
                    updateState {
                        copy(
                            sections = challengers.toSections(),
                            loadState = NormalChallengerLoadState.SUCCESS,
                            loadErrorMessage = null,
                        )
                    }
                },
                errorCallback = { failState ->
                    // 조용한 갱신이 실패하면 보이던 목록은 유지하고 토스트로 알린다.
                    // 보여줄 목록이 없을 때만 실패 원인(네트워크/서버)을 담아 오류 화면을 띄운다.
                    if (uiState.value.sections.isEmpty()) {
                        updateState {
                            copy(
                                loadState = NormalChallengerLoadState.ERROR,
                                loadErrorMessage = failState.message.takeIf { it.isNotBlank() },
                            )
                        }
                    } else {
                        emitEvent(NormalChallengerEvent.ShowToast(failState.message))
                    }
                }
            )
        }
    }

    /**
     * 파트를 고르지 않으면 part 를 보내지 않는다. 서버가 part 를 주면 그 파트 행만 돌려주므로
     * 파트가 없는 챌린저(회장·부회장 등)는 part 없이 조회해야 목록에 나온다.
     * 기수·지부·학교는 전 학교 범위에서만 보내고([listCondition], data 계층이 관리자 검색으로 조회),
     * 본인 학교 범위는 data 계층이 본인 학교와 활성 기수로 고정한다.
     */
    private suspend fun fetchChallengers(
        keyword: String?,
        selectedPart: UserPart?,
        condition: ListCondition?,
    ): ApiState<List<UserChallenger>> {
        val challengers = mutableListOf<UserChallenger>()
        var cursor: Long? = null
        repeat(MAX_PAGES) {
            val response = getNormalChallengerListUseCase(
                cursor = cursor,
                size = PAGE_SIZE,
                schoolId = condition?.schoolId,
                gisuId = condition?.gisuId,
                keyword = keyword,
                part = selectedPart?.name,
                chapterId = condition?.chapterId,
            )
            when (response) {
                is ApiState.Fail -> return response
                is ApiState.Success -> {
                    challengers += response.data.challengers
                    cursor = response.data.nextCursor
                    if (!response.data.hasNext || cursor == null) return ApiState.Success(challengers.distinctBy { it.id })
                }
            }
        }
        return ApiState.Success(challengers.distinctBy { it.id })
    }

    fun getChallengerDetail(challengerId: Long) {
        viewModelScope.launch {
            startLoading()

            resultResponse(
                response = getNormalChallengerDetailUseCase(challengerId),
                successCallback = { detail ->
                    updateState { copy(selectedChallenger = detail) }
                },
                errorCallback = { failState ->
                    emitEvent(NormalChallengerEvent.ShowToast(failState.message))
                }
            )
        }
    }

    fun dismissChallengerDetail() {
        updateState { copy(selectedChallenger = null) }
    }
}

data class NormalChallengerUiState(
    val searchKeyword: String = "",
    val selectedPart: UserPart? = null,
    val isPartFilterVisible: Boolean = false,
    // 기수·지부·학교 칩으로 보여 줄 조회 범위
    val filterScope: NormalChallengerFilterScope = NormalChallengerFilterScope.Loading,
    val sections: ImmutableList<NormalChallengerSectionUi> = persistentListOf(),
    val selectedChallenger: ChallengerInfoDialogModel? = null,
    val loadState: NormalChallengerLoadState = NormalChallengerLoadState.LOADING,
    //목록 조회 실패 원인 문구(없으면 기본 안내)
    val loadErrorMessage: String? = null,
) : UiState

enum class NormalChallengerLoadState { LOADING, SUCCESS, ERROR }

data class NormalChallengerSectionUi(
    val partName: String,
    val members: ImmutableList<NormalChallengerMemberUi>,
)

data class NormalChallengerMemberUi(
    val id: Long,
    val nicknameWithName: String,
    val generation: String,
    val roleBadge: UserChallengerRole? = null, //역할 배지로 보여줄 역할 (교내 회장 · 부회장 · 파트장)
)

sealed interface NormalChallengerEvent : UiEvent {
    data class ShowToast(val message: String) : NormalChallengerEvent
}

private fun UserChallenger.toMemberUi(): NormalChallengerMemberUi {
    return NormalChallengerMemberUi(
        id = id,
        nicknameWithName = AppStrings.CHALLENGER_NAME_NICKNAME_FORMAT.format(nickname, name),
        generation = AppStrings.CHALLENGER_INFO_FORMAT_GENERATION.format(generation),
        roleBadge = role.takeIf { it.isVisible }
    )
}

private fun List<UserChallenger>.toSections(): ImmutableList<NormalChallengerSectionUi> {
    return groupBy { it.part }
        .toSortedMap(compareBy<UserPart> { UserPart.entries.indexOf(it) })
        .map { (part, members) ->
            NormalChallengerSectionUi(
                partName = part.label,
                members = members.map { it.toMemberUi() }.toImmutableList()
            )
        }
        .toImmutableList()
}
