package com.umc.data.repository.challenger

import com.umc.data.dataSource.remote.challenger.ChallengerRemoteDataSource
import com.umc.data.response.challenger.ChallengerCursorResponse
import com.umc.data.response.challenger.ChallengerResponse.Companion.toManageModel
import com.umc.data.response.challenger.ChallengerResponse.Companion.toModel
import com.umc.domain.model.act.challenger.AdminChallengerList
import com.umc.domain.model.act.challenger.ChallengerInfoDialogModel
import com.umc.domain.model.act.challenger.ChallengerList
import com.umc.domain.model.act.challenger.ChallengerManageDialogModel
import com.umc.domain.model.base.ApiState
import com.umc.domain.model.base.FailState
import com.umc.domain.model.base.map
import com.umc.domain.model.home.ParticipantSearchPage
import com.umc.domain.model.request.challenger.ChallengerPointRequest
import com.umc.domain.model.request.challenger.ChallengerRecordMemberRequest
import com.umc.domain.repository.ChallengerRepository
import javax.inject.Inject

class ChallengerRepositoryImpl @Inject constructor(
    private val challengerRemoteDataSource: ChallengerRemoteDataSource,
    private val searchScopeProvider: ChallengerSearchScopeProvider,
) : ChallengerRepository {

    // 일반 챌린저·일정 검색의 범위. 최고 관리자·현재 기수 중앙운영사무국은 전 학교를 보고,
    // 나머지는 회원 검색에 본인 학교를 넣어 부른다.
    private suspend fun searchInScope(
        cursor: Long?,
        size: Int,
        schoolId: Long? = null,
        gisuId: Long? = null,
        part: String? = null,
        keyword: String? = null,
    ): ApiState<ChallengerCursorResponse> {
        val scope = when (val result = searchScopeProvider.current()) {
            is ApiState.Success -> result.data
            is ApiState.Fail -> return result
        }
        return when (scope) {
            ChallengerSearchScope.AllSchools -> challengerRemoteDataSource.getChallengerList(
                cursor = cursor, size = size,
                schoolId = schoolId, gisuId = gisuId,
                part = part, keyword = keyword
            )

            is ChallengerSearchScope.OwnSchool -> searchOwnSchool(scope, cursor, size, gisuId, part, keyword)
        }
    }

    // 본인 학교 범위는 학교를 바꿀 수 없으므로 호출부가 넘긴 학교·지부 조건을 쓰지 않고 회원 검색에 본인 학교를 넣는다.
    private suspend fun searchOwnSchool(
        scope: ChallengerSearchScope.OwnSchool,
        cursor: Long?,
        size: Int,
        gisuId: Long?,
        part: String?,
        keyword: String?,
    ): ApiState<ChallengerCursorResponse> = challengerRemoteDataSource.searchMembers(
        cursor = cursor, size = size,
        schoolId = scope.schoolId, gisuId = gisuId ?: scope.activeGisuId,
        part = part, keyword = keyword
    )
    override suspend fun getChallengerInfo(id: Long): ApiState<ChallengerInfoDialogModel> {
        return challengerRemoteDataSource.getChallengerDetail(id).map {
            it.toModel()
        }
    }

    override suspend fun getAdminChallengerInfo(id: Long): ApiState<ChallengerManageDialogModel> {
        return challengerRemoteDataSource.getAdminChallengerDetail(id).map {
            it.toManageModel()
        }
    }

    override suspend fun grantChallengerPoint(
        id: Long,
        request: ChallengerPointRequest
    ): ApiState<ChallengerManageDialogModel> {
        return challengerRemoteDataSource.grantChallengerPoint(id, request).map {
            it.toManageModel()
        }
    }

    //일정 생성용 유저 검색

    override suspend fun searchChallengerSchedule(
        cursor: Long?,
        size: Int,
        keyword: String?
    ): ApiState<ParticipantSearchPage> {
        return searchInScope(
            cursor = cursor,
            size = size,
            keyword = keyword
        ).map {
            it.toParticipantSearchPage()
        }
    }

    // 활동 탭 일반 모드 멤버 목록. 두 범위 모두 기수가 필수다.
    // - 전 학교 범위: 선택 기수의 권한을 서버가 검사하는 관리자 검색. 일반 검색은 챌린저 기록이 없는 최고 관리자를 거부한다.
    // - 본인 학교 범위: v2 일반 검색에 본인 학교와 활성 기수를 넣는다. 서버는 학교·기수를 강제하지 않아서
    //   학교를 빼면 전 학교가, 기수를 빼면 지난 기수까지 섞여 오므로 둘 다 반드시 보낸다.
    override suspend fun getChallengerList(
        cursor: Long?, size: Int,
        schoolId: Long?, gisuId: Long?,
        keyword: String?, part: String?,
        chapterId: Long?,
    ): ApiState<ChallengerList> {
        val scope = when (val result = searchScopeProvider.current()) {
            is ApiState.Success -> result.data
            is ApiState.Fail -> return result
        }
        val response = when (scope) {
            ChallengerSearchScope.AllSchools -> {
                if (gisuId == null || gisuId <= 0) return gisuRequired()
                challengerRemoteDataSource.getAdminChallengerList(
                    cursor = cursor, size = size,
                    schoolId = schoolId, chapterId = chapterId, gisuId = gisuId,
                    part = part, keyword = keyword,
                )
            }

            is ChallengerSearchScope.OwnSchool -> {
                val activeGisuId = gisuId ?: scope.activeGisuId
                if (activeGisuId == null || activeGisuId <= 0) return gisuRequired()
                challengerRemoteDataSource.getChallengerList(
                    cursor = cursor, size = size,
                    schoolId = scope.schoolId, gisuId = activeGisuId,
                    part = part, keyword = keyword,
                )
            }
        }
        return response.map { it.toModel() }
    }

    private fun gisuRequired(): ApiState.Fail =
        ApiState.Fail(FailState(code = "GISU_REQUIRED", message = "조회할 기수를 확인하지 못했어요. 다시 시도해 주세요."))

    override suspend fun getAdminChallengerList(
        cursor: Long?, size: Int,
        schoolId: Long?, gisuId: Long?,
        keyword: String?, part: String?, chapterId: Long?,
    ): ApiState<AdminChallengerList> {
        if (gisuId == null || gisuId <= 0) {
            return ApiState.Fail(FailState(code = "GISU_REQUIRED", message = "조회할 기수를 선택해 주세요."))
        }
        // 관리 목록은 회원 검색으로 우회하지 않고 대상 기수의 권한을 검증하는 관리자 API를 사용한다.
        return challengerRemoteDataSource.getAdminChallengerList(
            cursor = cursor, size = size,
            schoolId = schoolId, gisuId = gisuId,
            keyword = keyword, part = part, chapterId = chapterId,
        ).map { it.toAdminList() }
    }

    override suspend fun deleteChallengerPoint(challengerPointId: Long): ApiState<Unit> {
        return challengerRemoteDataSource.deleteChallengerPoint(challengerPointId)
    }

    override suspend fun addChallengerRecordMember(request: ChallengerRecordMemberRequest): ApiState<Unit> {
        return challengerRemoteDataSource.addChallengerRecordMember(request)
    }

    override suspend fun searchChallengerCursor(
        cursor: Long?,
        size: Int,
        schoolId: Long?,
        gisuId: Long?,
        part: String?,
        keyword: String?
    ): ApiState<ChallengerList> {
        return searchInScope(
            cursor = cursor,
            size = size,
            schoolId = schoolId,
            gisuId = gisuId,
            part = part,
            keyword = keyword
        ).map { it.toModel() }
    }
}
