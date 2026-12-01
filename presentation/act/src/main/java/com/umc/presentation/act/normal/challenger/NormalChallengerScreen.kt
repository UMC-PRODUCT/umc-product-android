package com.umc.presentation.act.normal.challenger

import com.umc.presentation.act.normal.challenger.dialog.NormalChallengerInfoDialog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.umc.component.R
import com.umc.component.base.CollectUiEvents
import com.umc.component.component.LocalUToast
import com.umc.component.component.UButton
import com.umc.component.component.UText
import com.umc.component.component.UTextField
import com.umc.component.component.UToastOverlay
import com.umc.component.component.UToastState
import com.umc.component.theme.AppStrings
import com.umc.component.theme.UmcTheme
import com.umc.component.theme.UmcTypographyTokens.Body
import com.umc.component.theme.UmcTypographyTokens.BodyBold
import com.umc.component.theme.UmcTypographyTokens.Caption1Bold
import com.umc.component.theme.UmcTypographyTokens.Footnote
import com.umc.component.theme.UmcTypographyTokens.HeadlineBold
import com.umc.component.theme.UmcTypographyTokens.Subheadline
import com.umc.component.theme.UmcTypographyTokens.Title3Bold
import com.umc.component.theme.grey50
import com.umc.component.theme.grey100
import com.umc.component.theme.grey200
import com.umc.component.theme.grey400
import com.umc.component.theme.grey500
import com.umc.component.theme.grey600
import com.umc.component.theme.grey800
import com.umc.component.theme.grey900
import com.umc.component.theme.main500
import com.umc.component.theme.tagColors
import com.umc.domain.model.act.challenger.ChallengerManagementFilters
import com.umc.domain.model.enums.UserChallengerRole
import com.umc.domain.model.enums.UserPart
import com.umc.domain.model.organization.Chapter
import com.umc.domain.model.organization.ChapterWithSchool
import com.umc.domain.model.organization.GisuItem
import com.umc.domain.model.school.SchoolInfo
import com.umc.presentation.act.admin.challenger.AdminChallengerFilterBar
import com.umc.presentation.act.admin.challenger.AdminChallengerFilterOption
import com.umc.presentation.act.admin.challenger.AdminChallengerFilterType
import com.umc.presentation.act.admin.challenger.AdminChallengerFiltersUi
import kotlinx.collections.immutable.persistentListOf

private val challengerPartFilters = UserPart.filters

@Composable
fun NormalChallengerRoute(
    isActive: Boolean = true,
    viewModel: NormalChallengerViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val toast = LocalUToast.current

    LaunchedEffect(isActive) {
        if (isActive) viewModel.refresh()
    }

    // 상세 조회가 실패하면 상세 다이얼로그가 열리지 않으므로 화면(앱 공용) 토스트로 띄운다
    CollectUiEvents(viewModel.uiEvent) { event ->
        when (event) {
            is NormalChallengerEvent.ShowToast -> toast.show(
                event.message.ifBlank { AppStrings.COMMON_NETWORK_ERROR_DESCRIPTION },
                UToastState.ERROR,
            )
        }
    }

    NormalChallengerScreen(
        uiState = uiState,
        onSearchKeywordChange = viewModel::onSearchKeywordChanged,
        onPartFilterClick = viewModel::openPartFilter,
        onMemberClick = viewModel::getChallengerDetail,
        onDismissDialog = viewModel::dismissChallengerDetail,
        onRetryClick = viewModel::refresh,
        onFilterSelected = viewModel::selectFilter,
    )

    if (uiState.isPartFilterVisible) {
        NormalChallengerPartBottomSheet(
            selectedPart = uiState.selectedPart,
            onDismissRequest = viewModel::dismissPartFilter,
            onPartSelected = viewModel::selectPartFilter,
        )
    }
}


@Composable
private fun EmptyScreen() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(64.dp))

            Icon(
                painter = painterResource(id = R.drawable.ic_search),
                contentDescription = null,
                tint = grey600(),
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            UText(
                text = AppStrings.EMPTY_SEARCH_RESULT,
                style = Body,
                color = grey600()
            )
        }
    }
}

@Composable
private fun ChallengerLoading() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 64.dp),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(color = main500())
    }
}

@Composable
private fun ChallengerLoadError(
    onRetryClick: () -> Unit,
    description: String = AppStrings.CHALLENGER_LIST_LOAD_ERROR_DESCRIPTION,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 64.dp)
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_community_error),
            contentDescription = null,
            tint = grey400(),
            modifier = Modifier.size(32.dp)
        )
        Spacer(modifier = Modifier.height(8.dp))
        UText(
            text = AppStrings.CHALLENGER_LIST_LOAD_ERROR_TITLE,
            style = HeadlineBold,
            color = grey600(),
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(4.dp))
        UText(
            text = description,
            style = Subheadline,
            color = grey500(),
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(24.dp))
        UButton(
            text = AppStrings.CHALLENGER_RETRY,
            onClick = onRetryClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 24.dp),
            backgroundColor = main500()
        )
    }
}

@Composable
fun NormalChallengerScreen(
    uiState: NormalChallengerUiState = NormalChallengerUiState(),
    onSearchKeywordChange: (String) -> Unit = {},
    onPartFilterClick: () -> Unit = {},
    onMemberClick: (Long) -> Unit = {},
    onDismissDialog: () -> Unit = {},
    onRetryClick: () -> Unit = {},
    filters: AdminChallengerFiltersUi = uiState.filterUi(),
    onFilterSelected: (AdminChallengerFilterType, AdminChallengerFilterOption?) -> Unit = { _, _ -> },
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(grey100()),
        contentPadding = PaddingValues(bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            SearchBar(
                searchKeyword = uiState.searchKeyword,
                selectedPart = uiState.selectedPart,
                onSearchKeywordChange = onSearchKeywordChange,
                onPartFilterClick = onPartFilterClick,
                filters = filters,
                onFilterSelected = onFilterSelected,
            )
        }
        when {
            uiState.sections.isNotEmpty() -> items(uiState.sections) { section ->
                ChallengerSection(
                    section = section,
                    onMemberClick = onMemberClick
                )
            }
            uiState.loadState == NormalChallengerLoadState.LOADING -> item { ChallengerLoading() }
            uiState.loadState == NormalChallengerLoadState.ERROR -> item {
                ChallengerLoadError(
                    onRetryClick = onRetryClick,
                    description = uiState.loadErrorMessage
                        ?: AppStrings.CHALLENGER_LIST_LOAD_ERROR_DESCRIPTION,
                )
            }
            else -> item { EmptyScreen() }
        }
    }

    uiState.selectedChallenger?.let { selectedChallenger ->
        NormalChallengerInfoDialog(
            model = selectedChallenger,
            onDismissRequest = onDismissDialog
        )
    }
}

// 어드민 상벌점 관리와 같은 칩 줄을 쓴다. 조회 권한상 바꿀 수 있는 칩만 보이도록 ViewModel 상태가 정한다.
@Composable
private fun SearchBar(
    searchKeyword: String,
    selectedPart: UserPart?,
    onSearchKeywordChange: (String) -> Unit,
    onPartFilterClick: () -> Unit,
    filters: AdminChallengerFiltersUi,
    onFilterSelected: (AdminChallengerFilterType, AdminChallengerFilterOption?) -> Unit,
) {
    Column(
        modifier = Modifier
            .background(grey50())
            .padding(16.dp)
            .fillMaxWidth()
            .wrapContentHeight()
    ) {
        UTextField(
            value = searchKeyword,
            onValueChange = onSearchKeywordChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = AppStrings.CHALLENGER_SEARCH_PLACEHOLDER,
            placeholderColor = grey400(),
            textColor = grey800(),
            textStyle = Body,
            backgroundColor = grey100(),
            strokeColor = grey100(),
            focusStrokeColor = grey900(),
            prevIcon = painterResource(R.drawable.ic_search),
            prevIconTint = grey400()
        )

        // 검색창과의 간격은 칩 줄에 둔다. 보일 칩이 없으면 칩 줄과 간격이 함께 빠진다(어드민 목록과 같음).
        AdminChallengerFilterBar(
            filters = filters,
            selectedPart = selectedPart,
            onPartFilterClick = onPartFilterClick,
            onFilterSelected = onFilterSelected,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NormalChallengerPartBottomSheet(
    selectedPart: UserPart?,
    onDismissRequest: () -> Unit,
    onPartSelected: (UserPart) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = grey50(),
        dragHandle = { BottomSheetDefaults.DragHandle(color = grey600()) },
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Box(Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
            ) {
                UText(
                    text = AppStrings.CHALLENGER_PART_SELECT_TITLE,
                    style = Title3Bold,
                    color = grey800(),
                    modifier = Modifier.padding(top = 8.dp),
                )

                Spacer(modifier = Modifier.height(12.dp))

                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(challengerPartFilters, key = UserPart::name) { part ->
                        UText(
                            text = part.label,
                            style = Body,
                            color = if (selectedPart == part) main500() else grey800(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPartSelected(part) }
                                .padding(vertical = 14.dp),
                        )
                    }
                }
            }
            // 시트는 별도 창이라 열린 동안 조용한 목록 갱신이 실패하면 앱 토스트가 가려지므로 시트 안에도 그린다
            UToastOverlay(
                controller = LocalUToast.current,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(bottom = 24.dp),
            )
        }
    }
}


@Composable
private fun ChallengerSection(
    section: NormalChallengerSectionUi,
    onMemberClick: (Long) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            UText(
                text = section.partName,
                style = HeadlineBold,
                color = grey800()
            )
            Spacer(Modifier.width(6.dp))
            UText(
                text = AppStrings.CHALLENGER_MEMBER_COUNT_FORMAT.format(section.members.size),
                style = Subheadline,
                color = grey800()
            )
        }

        Spacer(Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            section.members.forEach { member ->
                ChallengerMemberRow(
                    member = member,
                    onClick = { onMemberClick(member.id) }
                )
            }
        }
    }
}

@Composable
private fun ChallengerMemberRow(
    member: NormalChallengerMemberUi,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(grey50())
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .border(1.dp, grey200(), CircleShape)
                .padding(1.dp)
                .clip(CircleShape)
                .background(grey50()),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_person),
                contentDescription = null,
                tint = grey400(),
                modifier = Modifier.size(24.dp)
            )
        }

        Spacer(Modifier.width(8.dp))

        Row(
            modifier = Modifier
                .weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            UText(
                text = member.nicknameWithName,
                modifier = Modifier.weight(1f, fill = false),
                style = BodyBold,
                color = grey800(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(8.dp))
            UText(
                text = member.generation,
                style = Footnote,
                color = grey600()
            )
        }

        member.roleBadge?.let { role ->
            // 역할 태그 체계(100 배경 · 600 글자, 테두리 없음)
            val roleColors = role.tagColors()
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .widthIn(min = 39.dp)
                    .height(24.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(roleColors.base)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                UText(
                    text = role.tagLabel.orEmpty(),
                    style = Caption1Bold,
                    color = roleColors.strong
                )
            }
            Spacer(Modifier.width(10.dp))
        }


        Box(
            modifier = Modifier.size(24.dp),
            contentAlignment = Alignment.Center
        ){
            Icon(
                painter = painterResource(R.drawable.ic_arrow_next),
                contentDescription = null,
                tint = grey400(),
                modifier = Modifier.size(7.dp,14.dp)
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun preview() {
    UmcTheme(darkTheme = false) {
        EmptyScreen()
    }
}

@Preview(showBackground = true, name = "Unfocused State")
@Composable
fun previewMainUnfocused() {
    UmcTheme(darkTheme = false) {
        NormalChallengerScreen(
            uiState = NormalChallengerUiState(
                loadState = NormalChallengerLoadState.SUCCESS,
                // 본인 학교만 보는 챌린저: 바꿀 수 있는 파트 칩만 보인다.
                filterScope = NormalChallengerFilterScope.OwnSchool,
                sections = previewSections,
            )
        )
    }
}

@Preview(showBackground = true, name = "전 학교 범위 지부 선택")
@Composable
internal fun PreviewAllSchoolsFilters() {
    UmcTheme(darkTheme = false) {
        NormalChallengerScreen(
            uiState = NormalChallengerUiState(
                loadState = NormalChallengerLoadState.SUCCESS,
                selectedPart = UserPart.WEB_PRODUCT_ENGINEER,
                // 최고 관리자·중앙운영사무국: 지부·학교·파트 칩이 보인다(기수는 활성 기수로 고정이라 숨김). 지부를 고른 상태.
                filterScope = NormalChallengerFilterScope.AllSchools(
                    gisu = previewGisu,
                    filters = ChallengerManagementFilters.allSchools(previewGisu, previewOrganization).selectChapter(1),
                ),
                sections = previewSections,
            )
        )
    }
}

private val previewGisu = GisuItem(gisuId = 11, generation = 11, isActive = true)

private val previewOrganization = ChapterWithSchool(
    chapterList = listOf(Chapter(1, "중앙지부"), Chapter(2, "서울지부")),
    schoolList = listOf(SchoolInfo(10, "중앙대학교"), SchoolInfo(20, "숭실대학교"), SchoolInfo(30, "동국대학교")),
    schoolIdsByChapter = mapOf(1 to listOf(10, 20), 2 to listOf(30)),
)

private val previewSections = persistentListOf(
    NormalChallengerSectionUi(
        partName = "Web PE",
        members = persistentListOf(
            NormalChallengerMemberUi(
                id = 1L,
                nicknameWithName = "홍길동(길동)",
                generation = "11기",
                roleBadge = UserChallengerRole.SCHOOL_PRESIDENT
            )
        )
    ),
    NormalChallengerSectionUi(
        partName = "미정",
        members = persistentListOf(
            NormalChallengerMemberUi(
                id = 2L,
                nicknameWithName = "김미정(미정)",
                generation = "11기",
                roleBadge = UserChallengerRole.SCHOOL_VICE_PRESIDENT
            )
        )
    )
)

@Preview(showBackground = true, name = "Loading State")
@Composable
fun previewMainLoading() {
    UmcTheme(darkTheme = false) {
        NormalChallengerScreen(
            uiState = NormalChallengerUiState(loadState = NormalChallengerLoadState.LOADING)
        )
    }
}

@Preview(showBackground = true, name = "Error State")
@Composable
fun previewMainError() {
    UmcTheme(darkTheme = false) {
        NormalChallengerScreen(
            uiState = NormalChallengerUiState(loadState = NormalChallengerLoadState.ERROR)
        )
    }
}

@Preview(showBackground = true, name = "Error State (Server Message)")
@Composable
internal fun PreviewMainServerError() {
    UmcTheme(darkTheme = false) {
        NormalChallengerScreen(
            uiState = NormalChallengerUiState(
                loadState = NormalChallengerLoadState.ERROR,
                loadErrorMessage = "권한이 없어 챌린저 목록을 조회할 수 없습니다.",
            )
        )
    }
}
