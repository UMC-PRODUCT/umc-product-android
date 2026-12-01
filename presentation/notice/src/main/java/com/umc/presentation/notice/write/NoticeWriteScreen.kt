package com.umc.presentation.notice.write

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import com.umc.component.base.CollectUiEvents
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.umc.component.R
import com.umc.component.component.LocalUToast
import com.umc.component.component.UButton
import com.umc.component.component.USelectSheetContent
import com.umc.component.component.UText
import com.umc.component.component.UTextActionItem
import com.umc.component.component.UTextField
import com.umc.component.component.UToastState
import com.umc.component.component.uTextActionMenu
import com.umc.component.theme.AppStrings
import com.umc.component.theme.UmcTypographyTokens
import com.umc.component.theme.grey50
import com.umc.component.theme.grey100
import com.umc.component.theme.grey200
import com.umc.component.theme.grey300
import com.umc.component.theme.grey400
import com.umc.component.theme.grey500
import com.umc.component.theme.grey600
import com.umc.component.theme.grey700
import com.umc.component.theme.grey800
import com.umc.component.theme.grey950
import com.umc.component.theme.main100
import com.umc.component.theme.main500
import com.umc.domain.model.enums.BoardChipType
import com.umc.domain.model.enums.NoticeWriterRole
import com.umc.domain.model.enums.UserPart
import com.umc.domain.model.enums.WriteCategoryType
import com.umc.domain.model.notice.NoticeImageAttachment
import com.umc.domain.model.notice.WriteCategory
import com.umc.domain.model.organization.Chapter
import com.umc.domain.model.school.SchoolInfo
import com.umc.domain.model.organization.GisuItem
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlin.math.roundToInt

/** 공지 작성 화면 바텀시트 종류 */
private enum class WriteSheetType { CATEGORY, GISU, CHAPTER, SCHOOL, PART, VOTE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoticeWriteRoute(
    editNoticeId: Long = 0L,
    viewModel: NoticeWriteViewModel = hiltViewModel(),
    navigateToBack: () -> Unit = {},
    /** 등록·수정 성공 시. 목록 새로고침 후 뒤로 가기 위해 분리 */
    onSubmitSuccess: () -> Unit = navigateToBack,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // 등록 성공 토스트 직후 화면을 떠나므로, 떠난 뒤에도 남는 앱 공용 토스트를 쓴다
    val toast = LocalUToast.current

    var sheetType by remember { mutableStateOf<WriteSheetType?>(null) }
    var showVoteMaxDialog by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val imagePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(NoticeWriteViewModel.MAX_IMAGE_COUNT)
    ) { uris ->
        viewModel.onAddImages(uris)
    }

    LaunchedEffect(editNoticeId) {
        if (editNoticeId > 0L) viewModel.initEditMode(editNoticeId)
    }

    LaunchedEffect(uiState.isTargetLocked) {
        if (uiState.isTargetLocked && sheetType != WriteSheetType.VOTE) sheetType = null
    }

    CollectUiEvents(viewModel.uiEvent) { event ->
        when (event) {
            is NoticeWriteEvent.SubmitSuccess -> {
                toast.show(event.message, UToastState.CHECK)
                onSubmitSuccess()
            }

            is NoticeWriteEvent.ShowError -> {
                toast.show(event.message, UToastState.ERROR)
            }
        }
    }

    NoticeWriteScreen(
        uiState = uiState,
        onClickBack = navigateToBack,
        onToggleNotification = viewModel::onToggleNotification,
        onClickRegister = viewModel::onClickRegister,
        onClickCategory = {
            viewModel.onOpenCategorySelector()
            val snapshot = viewModel.uiState.value
            if (!snapshot.isTargetLocked && snapshot.availableCategories.isNotEmpty()) {
                sheetType = WriteSheetType.CATEGORY
            }
        },
        onClickGisu = {
            viewModel.onOpenCategorySelector()
            val snapshot = viewModel.uiState.value
            if (!snapshot.isTargetLocked && snapshot.selectableTargetGisus.isNotEmpty()) {
                sheetType = WriteSheetType.GISU
            }
        },
        onToggleAll = viewModel::onToggleAll,
        onToggleStaff = viewModel::onToggleStaff,
        onClickChapterChip = {
            viewModel.onOpenOrganizationSelector()
            val snapshot = viewModel.uiState.value
            if (!snapshot.isTargetLocked && (snapshot.chapterList.isNotEmpty() || snapshot.isOrganizationLoaded)) {
                sheetType = WriteSheetType.CHAPTER
            }
        },
        onClickSchoolChip = {
            viewModel.onOpenOrganizationSelector()
            val snapshot = viewModel.uiState.value
            if (!snapshot.isTargetLocked && (snapshot.schoolList.isNotEmpty() || snapshot.isOrganizationLoaded)) {
                sheetType = WriteSheetType.SCHOOL
            }
        },
        onClickPartChip = {
            val state = viewModel.uiState.value
            if (!state.isTargetLocked && state.canSelectPart) sheetType = WriteSheetType.PART
        },
        onTitleChanged = viewModel::onTitleChanged,
        onContentChanged = viewModel::onContentChanged,
        onSelectHeading = viewModel::onSelectHeading,
        onClickImage = {
            imagePickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        },
        // 투표는 최대 1개: 이미 있으면 안내 다이얼로그
        onClickVote = {
            if (uiState.vote == null) {
                sheetType = WriteSheetType.VOTE
            } else {
                showVoteMaxDialog = true
            }
        },
        onClickModifyVote = { sheetType = WriteSheetType.VOTE },
        onClickLink = viewModel::onShowLinkPanel,
        onClickBold = viewModel::onClickBold,
        onClickItalic = viewModel::onClickItalic,
        onClickUnderline = viewModel::onClickUnderline,
        onClickStrikethrough = viewModel::onClickStrikethrough,
        onSelectHighlight = viewModel::onSelectHighlight,
        onClickBullet = viewModel::onClickBullet,
        onClickQuote = viewModel::onClickQuote,
        onRemoveImage = viewModel::onRemoveImage,
        onLinkTextChanged = viewModel::onLinkTextChanged,
        onCloseLinkPanel = viewModel::onHideLinkPanel,
        onClickAiRefine = viewModel::onClickAiRefine,
        onClickAiSummarize = { viewModel.onClickAiSummarize(readClipboardText(context)) },
    )

    if (showVoteMaxDialog) {
        VoteMaxDialog(onDismiss = { showVoteMaxDialog = false })
    }

    if (uiState.isUploadingImages) {
        ProcessingDialog(message = AppStrings.NOTICE_WRITE_IMAGE_UPLOADING)
    }

    if (uiState.isAiProcessing) {
        // 모델 다운로드 중에는 진행률을, 추론 중에는 처리 문구를 보여줌
        ProcessingDialog(
            message = uiState.aiDownloadPercent
                ?.let { AppStrings.AI_MODEL_DOWNLOADING.format(it) }
                ?: AppStrings.AI_PROCESSING,
        )
    }

    sheetType?.let { type ->
        ModalBottomSheet(
            onDismissRequest = { sheetType = null },
            sheetState = sheetState,
            containerColor = grey50(),
        ) {
            when (type) {
                WriteSheetType.CATEGORY -> {
                    val categories = uiState.availableCategories
                    USelectSheetContent(
                        title = AppStrings.NOTICE_WRITE_CATEGORY_PLACEHOLDER,
                        items = categories.map { it.label }.toImmutableList(),
                        onSelect = { index ->
                            categories.getOrNull(index)?.let(viewModel::onSelectCategory)
                            sheetType = null
                        },
                    )
                }

                WriteSheetType.GISU -> {
                    val gisus = uiState.selectableTargetGisus
                    USelectSheetContent(
                        title = AppStrings.CHALLENGER_GISU_SELECT_TITLE,
                        items = gisus.map { AppStrings.COMMON_GENERATION_FORMAT.format(it.generation) }.toImmutableList(),
                        onSelect = { index ->
                            gisus.getOrNull(index)?.let(viewModel::onSelectGisu)
                            sheetType = null
                        },
                    )
                }

                WriteSheetType.CHAPTER -> {
                    val chapters = uiState.chapterList
                    val sourceGisuId = uiState.targetGisuId
                    NoticeOrganizationSheetContent(
                        title = AppStrings.NOTICE_WRITE_CHAPTER_SELECT,
                        items = chapters.map { it.name }.toImmutableList(),
                        isLoaded = uiState.isOrganizationLoaded,
                        emptyText = AppStrings.NOTICE_WRITE_NO_CHAPTERS,
                        onSelect = { index ->
                            chapters.getOrNull(index)?.let { viewModel.onSelectChapter(it, sourceGisuId) }
                            sheetType = null
                        },
                    )
                }

                WriteSheetType.SCHOOL -> {
                    val schools = uiState.schoolList
                    val sourceGisuId = uiState.targetGisuId
                    NoticeOrganizationSheetContent(
                        title = AppStrings.SIGN_UP_SELECT_SCHOOL_PLACEHOLDER,
                        items = schools.map { it.schoolName }.toImmutableList(),
                        isLoaded = uiState.isOrganizationLoaded,
                        emptyText = AppStrings.NOTICE_WRITE_NO_SCHOOLS,
                        onSelect = { index ->
                            schools.getOrNull(index)?.let { viewModel.onSelectSchool(it, sourceGisuId) }
                            sheetType = null
                        },
                    )
                }

                WriteSheetType.PART -> {
                    val sourceGisuId = uiState.targetGisuId
                    val parts = uiState.selectableParts
                    USelectSheetContent(
                        title = AppStrings.NOTICE_BOTTOMSHEET_TITLE,
                        items = parts.map { it.label }.toImmutableList(),
                        onSelect = { index ->
                            parts.getOrNull(index)?.let { viewModel.onSelectPart(it, sourceGisuId) }
                            sheetType = null
                        },
                    )
                }

                WriteSheetType.VOTE -> NoticeVoteSheetContent(
                    existingVote = uiState.vote,
                    onComplete = { vote ->
                        viewModel.onAttachVote(vote)
                        sheetType = null
                    },
                    onDelete = {
                        viewModel.onDeleteVote()
                        sheetType = null
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NoticeWriteScreen(
    uiState: NoticeWriteUiState = NoticeWriteUiState(),
    onClickBack: () -> Unit = {},
    onToggleNotification: () -> Unit = {},
    onClickRegister: () -> Unit = {},
    onClickCategory: () -> Unit = {},
    onClickGisu: () -> Unit = {},
    onToggleAll: () -> Unit = {},
    onToggleStaff: () -> Unit = {},
    onClickChapterChip: () -> Unit = {},
    onClickSchoolChip: () -> Unit = {},
    onClickPartChip: () -> Unit = {},
    onTitleChanged: (String) -> Unit = {},
    onContentChanged: (TextFieldValue) -> Unit = {},
    onSelectHeading: (MarkdownHeading) -> Unit = {},
    onClickImage: () -> Unit = {},
    onClickVote: () -> Unit = {},
    onClickModifyVote: () -> Unit = {},
    onClickLink: () -> Unit = {},
    onClickBold: () -> Unit = {},
    onClickItalic: () -> Unit = {},
    onClickUnderline: () -> Unit = {},
    onClickStrikethrough: () -> Unit = {},
    onSelectHighlight: (MarkdownHighlightColor) -> Unit = {},
    onClickBullet: () -> Unit = {},
    onClickQuote: () -> Unit = {},
    onClickAiSummarize: () -> Unit = {},
    onRemoveImage: (NoticeImageAttachment) -> Unit = {},
    onLinkTextChanged: (String) -> Unit = {},
    onCloseLinkPanel: () -> Unit = {},
    onClickAiRefine: () -> Unit = {},
) {
    val toast = LocalUToast.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(grey50())
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 22.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                modifier = Modifier
                    .padding(12.dp)
                    .clickable { onClickBack() },
                painter = painterResource(id = R.drawable.ic_back),
                contentDescription = null,
                tint = Color.Unspecified,
            )

            Spacer(modifier = Modifier.width(8.dp))

            UText(
                text = AppStrings.NOTICE_WRITE_TITLE,
                style = UmcTypographyTokens.Title2Bold,
                color = grey950(),
            )

            Spacer(modifier = Modifier.weight(1f))

            // 알림 발송 토글 (ON: 종 / OFF: 알림 해제 종). 이미 만들어진 공지에는 반영되지 않으므로 잠금 상태에서는 누를 수 없다
            Icon(
                painter = painterResource(
                    id = if (uiState.sendNotification) R.drawable.ic_alarm_filled else R.drawable.ic_alarm_off
                ),
                contentDescription = null,
                tint = if (uiState.sendNotification) grey600() else grey300(),
                modifier = Modifier.clickable(enabled = !uiState.isTargetLocked) { onToggleNotification() },
            )

            Spacer(modifier = Modifier.width(18.dp))

            UText(
                text = AppStrings.COMMON_REGISTER,
                style = UmcTypographyTokens.HeadlineBold,
                color = if (uiState.enableRegister) main500() else grey400(),
                modifier = Modifier.clickable(enabled = uiState.enableRegister) { onClickRegister() },
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            // 수정 모드·생성 완료 후 재등록에서는 수신 대상(카테고리/게시판 분류) 변경 불가
            if (!uiState.isTargetLocked) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    UText(
                        text = AppStrings.NOTICE_WRITE_CATEGORY_TITLE,
                        style = UmcTypographyTokens.HeadlineBold,
                        color = grey950(),
                    )
                    uiState.categoryHint?.let { hint ->
                        UText(
                            text = hint,
                            style = UmcTypographyTokens.Footnote,
                            color = grey600(),
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 공지 카테고리 셀렉터
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, grey200(), RoundedCornerShape(8.dp))
                        .clickable { onClickCategory() }
                        .padding(horizontal = 16.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    UText(
                        text = uiState.selectedCategory?.label
                            ?: AppStrings.NOTICE_WRITE_CATEGORY_PLACEHOLDER,
                        style = UmcTypographyTokens.Headline,
                        color = if (uiState.selectedCategory == null) grey400() else grey800(),
                        modifier = Modifier.weight(1f),
                    )

                    Icon(
                        painter = painterResource(id = R.drawable.ic_arrow_next),
                        contentDescription = null,
                        tint = grey400(),
                    )
                }

                if (uiState.showTargetGisuSelector) {
                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, grey200(), RoundedCornerShape(8.dp))
                            .clickable { onClickGisu() }
                            .padding(horizontal = 16.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val selectedGisu = uiState.availableGisus.firstOrNull { it.gisuId == uiState.targetGisuId }
                        UText(
                            text = selectedGisu?.let { AppStrings.COMMON_GENERATION_FORMAT.format(it.generation) }
                                ?: AppStrings.CHALLENGER_GISU_SELECT_TITLE,
                            style = UmcTypographyTokens.Headline,
                            color = if (selectedGisu == null) grey400() else grey800(),
                            modifier = Modifier.weight(1f),
                        )

                        Icon(
                            painter = painterResource(id = R.drawable.ic_arrow_next),
                            contentDescription = null,
                            tint = grey400(),
                        )
                    }
                }

                // 게시판 분류 (권한/카테고리에 따라 노출)
                if (uiState.visibleBoardChips.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(32.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        UText(
                            text = AppStrings.NOTICE_WRITE_CLASS_TITLE,
                            style = UmcTypographyTokens.HeadlineBold,
                            color = grey950(),
                        )

                        uiState.displayBoardHint?.let { hint ->
                            UText(
                                text = hint,
                                style = UmcTypographyTokens.Footnote,
                                color = grey600(),
                                modifier = Modifier.align(Alignment.CenterVertically),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        uiState.visibleBoardChips.forEach { chipType ->
                            when (chipType) {
                                BoardChipType.ALL -> WriteBoardChip(
                                    text = AppStrings.COMMON_ALL,
                                    isSelected = uiState.isAllSelected,
                                    onClick = onToggleAll,
                                )

                                BoardChipType.STAFF -> WriteBoardChip(
                                    text = AppStrings.NOTICE_STAFF_CHIP,
                                    isSelected = uiState.isStaffSelected,
                                    onClick = onToggleStaff,
                                )

                                BoardChipType.PART -> WriteBoardChip(
                                    text = uiState.selectedPart?.label ?: AppStrings.COMMON_PART,
                                    isSelected = uiState.selectedPart != null,
                                    hasDropdownIcon = true,
                                    onClick = onClickPartChip,
                                )

                                BoardChipType.CHAPTER -> WriteBoardChip(
                                    text = uiState.selectedChapter?.name ?: AppStrings.COMMON_BRANCH,
                                    isSelected = uiState.selectedChapter != null,
                                    hasDropdownIcon = true,
                                    onClick = onClickChapterChip,
                                )

                                BoardChipType.SCHOOL -> WriteBoardChip(
                                    text = uiState.selectedSchool?.schoolName ?: AppStrings.COMMON_SCHOOL,
                                    isSelected = uiState.selectedSchool != null,
                                    hasDropdownIcon = true,
                                    onClick = onClickSchoolChip,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            // 제목 입력. 배경·테두리·여백 없이 본문 위에 바로 놓이는 한 줄 입력이다
            UTextField(
                value = uiState.title,
                onValueChange = onTitleChanged,
                acceptInput = {
                    isNoticeTextChangeAllowed(uiState.title, it, NoticeWriteViewModel.MAX_TITLE_LENGTH)
                },
                onInputRejected = {
                    toast.show(AppStrings.NOTICE_WRITE_TITLE_TOO_LONG, UToastState.ERROR)
                },
                placeholder = AppStrings.NOTICE_WRITE_TITLE_PLACEHOLDER,
                placeholderColor = grey400(),
                textStyle = UmcTypographyTokens.Title3Bold,
                textColor = grey950(),
                backgroundColor = Color.Transparent,
                strokeColor = Color.Transparent,
                focusStrokeColor = Color.Transparent,
                cursorColor = grey950(),
                borderWidth = 0.dp,
                contentPadding = PaddingValues(0.dp),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(16.dp))

            HorizontalDivider(thickness = 1.dp, color = grey200())

            Spacer(modifier = Modifier.height(16.dp))

            // 내용 입력. 마크다운 원문을 그대로 편집하고 스타일만 입혀서 보여줌
            val markerColor = grey400()
            val linkColor = main500()
            val quoteBarColor = grey300()
            // 편집기와 인용구 세로선이 같은 파싱 결과를 공유하도록 렌더러를 하나만 둔다
            val markdownRenderer = remember(markerColor, linkColor, uiState.editorFormatting.runs) {
                MarkdownRenderer(markerColor = markerColor, linkColor = linkColor, managedRuns = uiState.editorFormatting.runs)
            }
            val rendered = markdownRenderer.render(uiState.content.text)
            var contentTextLayout by remember { mutableStateOf<TextLayoutResult?>(null) }

            // 지원 기기에서만 AI 항목을 메뉴에 추가
            val aiActions = if (uiState.isAiRefineEnabled) {
                listOf(UTextActionItem(AppStrings.AI_MENU_REFINE, onClickAiRefine))
            } else {
                emptyList()
            }

            BasicTextField(
                    value = uiState.content,
                    onValueChange = onContentChanged,
                    // 제목 줄(28sp 등)이 본문 lineHeight(20sp)에 잘리지 않도록 줄 높이는 폰트 크기를 따르게 함
                    textStyle = UmcTypographyTokens.Subheadline.copy(
                        color = grey950(),
                        lineHeight = TextUnit.Unspecified,
                    ),
                    cursorBrush = SolidColor(grey950()),
                    visualTransformation = markdownRenderer.visualTransformation,
                    onTextLayout = { contentTextLayout = it },
                    // 내부 스크롤이 생기면 세로선 좌표가 어긋나므로 높이를 고정하지 않는다
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp)
                        .uTextActionMenu(aiActions),
                    decorationBox = { innerTextField ->
                        // 세로선은 좌측 여백(음수 x)에 그려 본문 위치를 그대로 둔다
                        Box(
                            modifier = Modifier.drawBehind {
                                contentTextLayout?.let { layout ->
                                    drawMarkdownQuoteBars(layout, rendered.quoteBlocks, quoteBarColor)
                                }
                            }
                        ) {
                            if (uiState.content.text.isEmpty()) {
                                UText(
                                    text = AppStrings.NOTICE_WRITE_CONTENT_PLACEHOLDER,
                                    style = UmcTypographyTokens.Subheadline,
                                    color = grey400(),
                                )
                            }
                            innerTextField()
                        }
                    },
                )

            // 첨부 이미지 (정사각 썸네일 가로 나열)
            if (uiState.images.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    uiState.images.forEach { image ->
                        AttachedImageThumbnail(
                            image = image,
                            onRemove = { onRemoveImage(image) },
                        )
                    }
                }
            }

            // 링크 첨부 패널
            if (uiState.isLinkVisible) {
                Spacer(modifier = Modifier.height(16.dp))

                NoticeLinkPanel(
                    linkText = uiState.linkText,
                    onLinkTextChanged = onLinkTextChanged,
                    onClose = onCloseLinkPanel,
                )
            }

            // 첨부 투표 요약 행
            uiState.vote?.let { vote ->
                Spacer(modifier = Modifier.height(16.dp))

                NoticeVoteRow(vote = vote, onClickModify = onClickModifyVote)
            }

            Spacer(modifier = Modifier.height(24.dp))
        }

        HorizontalDivider(thickness = 1.dp, color = grey200())

        MarkdownToolbar(
            onSelectHeading = onSelectHeading,
            onClickImage = onClickImage,
            onClickVote = onClickVote,
            onClickLink = onClickLink,
            onClickBold = onClickBold,
            onClickItalic = onClickItalic,
            onClickUnderline = onClickUnderline,
            onClickStrikethrough = onClickStrikethrough,
            onSelectHighlight = onSelectHighlight,
            highlightColor = uiState.highlightColor,
            onClickBullet = onClickBullet,
            onClickQuote = onClickQuote,
            // 커서 위치에서 켜져 있는 마크다운을 툴바에 표시하기 위해 매 입력마다 다시 계산한다
            activeStyles = remember(uiState.content, uiState.editorFormatting) {
                uiState.editorState.activeStyles()
            },
            isAiEnabled = uiState.isAiRefineEnabled,
            onClickAiRefine = onClickAiRefine,
            onClickAiSummarize = onClickAiSummarize,
        )
    }
}

/**
 * 마크다운 도구 툴바.
 * 아이콘 24dp, 상하좌우 16dp 여백. 아이콘 수가 화면 폭을 넘으므로 가로 스크롤한다
 */
@Composable
private fun MarkdownToolbar(
    onSelectHeading: (MarkdownHeading) -> Unit = {},
    onClickImage: () -> Unit = {},
    onClickVote: () -> Unit = {},
    onClickLink: () -> Unit = {},
    onClickBold: () -> Unit = {},
    onClickItalic: () -> Unit = {},
    onClickUnderline: () -> Unit = {},
    onClickStrikethrough: () -> Unit = {},
    onSelectHighlight: (MarkdownHighlightColor) -> Unit = {},
    highlightColor: MarkdownHighlightColor? = null,
    onClickBullet: () -> Unit = {},
    onClickQuote: () -> Unit = {},
    activeStyles: MarkdownActiveStyles = MarkdownActiveStyles(),
    isAiEnabled: Boolean = false,
    onClickAiRefine: () -> Unit = {},
    onClickAiSummarize: () -> Unit = {},
) {
    var showTextSizeMenu by remember { mutableStateOf(false) }
    var showHighlightMenu by remember { mutableStateOf(false) }
    var showAiMenu by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MARKDOWN_TOOLBAR_ICON_GAP),
    ) {
        // AI (미지원 기기에서는 노출하지 않는다)
        if (isAiEnabled) {
            Box {
                MarkdownToolbarIcon(iconRes = R.drawable.ic_ai, onClick = { showAiMenu = true })

                MarkdownMenu(expanded = showAiMenu, onDismissRequest = { showAiMenu = false }) {
                    MarkdownMenuItem(label = AppStrings.AI_MENU_REFINE) {
                        showAiMenu = false
                        onClickAiRefine()
                    }
                    MarkdownMenuItem(label = AppStrings.AI_MENU_SUMMARIZE) {
                        showAiMenu = false
                        onClickAiSummarize()
                    }
                }
            }
        }

        // 텍스트 크기 (제목1/제목2/제목3/본문 메뉴)
        Box {
            MarkdownToolbarIcon(
                iconRes = R.drawable.ic_text_size,
                isActive = activeStyles.heading != MarkdownHeading.BODY,
                onClick = { showTextSizeMenu = true },
            )

            MarkdownMenu(
                expanded = showTextSizeMenu,
                onDismissRequest = { showTextSizeMenu = false },
            ) {
                TextSizeMenuItem(
                    label = MarkdownHeading.TITLE1.label,
                    style = UmcTypographyTokens.Title2Bold,
                ) {
                    onSelectHeading(MarkdownHeading.TITLE1)
                    showTextSizeMenu = false
                }

                TextSizeMenuItem(
                    label = MarkdownHeading.TITLE2.label,
                    style = UmcTypographyTokens.Title3Bold,
                ) {
                    onSelectHeading(MarkdownHeading.TITLE2)
                    showTextSizeMenu = false
                }

                TextSizeMenuItem(
                    label = MarkdownHeading.TITLE3.label,
                    style = UmcTypographyTokens.HeadlineBold,
                ) {
                    onSelectHeading(MarkdownHeading.TITLE3)
                    showTextSizeMenu = false
                }

                TextSizeMenuItem(
                    label = MarkdownHeading.BODY.label,
                    style = UmcTypographyTokens.Subheadline,
                ) {
                    onSelectHeading(MarkdownHeading.BODY)
                    showTextSizeMenu = false
                }
            }
        }

        // 이미지 첨부
        MarkdownToolbarIcon(iconRes = R.drawable.ic_camera, onClick = onClickImage)

        // 투표
        MarkdownToolbarIcon(iconRes = R.drawable.ic_vote, onClick = onClickVote)

        // 링크
        MarkdownToolbarIcon(iconRes = R.drawable.ic_blog_link, onClick = onClickLink)

        // 굵게
        MarkdownToolbarIcon(
            iconRes = R.drawable.ic_border,
            isActive = MarkdownStyle.BOLD in activeStyles,
            onClick = onClickBold,
        )

        // 기울임
        MarkdownToolbarIcon(
            iconRes = R.drawable.ic_italic,
            isActive = MarkdownStyle.ITALIC in activeStyles,
            onClick = onClickItalic,
        )

        // 밑줄
        MarkdownToolbarIcon(
            iconRes = R.drawable.ic_underline,
            isActive = MarkdownStyle.UNDERLINE in activeStyles,
            onClick = onClickUnderline,
        )

        // 취소선
        MarkdownToolbarIcon(
            iconRes = R.drawable.ic_strikethrough,
            isActive = MarkdownStyle.STRIKETHROUGH in activeStyles,
            onClick = onClickStrikethrough,
        )

        // 형광펜 (색상 선택 메뉴)
        Box {
            MarkdownToolbarIcon(
                iconRes = R.drawable.ic_highlighter,
                isActive = MarkdownStyle.HIGHLIGHT in activeStyles,
                onClick = { showHighlightMenu = true },
            )

            MarkdownMenu(
                expanded = showHighlightMenu,
                onDismissRequest = { showHighlightMenu = false },
            ) {
                HighlightMenuItems(
                    highlightColor = highlightColor,
                    onSelectHighlight = { color ->
                        showHighlightMenu = false
                        onSelectHighlight(color)
                    },
                )
            }
        }

        // 글머리 기호
        MarkdownToolbarIcon(
            iconRes = R.drawable.ic_bullet_list,
            isActive = activeStyles.isBullet,
            onClick = onClickBullet,
        )

        // 인용구
        MarkdownToolbarIcon(
            iconRes = R.drawable.ic_quote,
            isActive = activeStyles.isQuote,
            onClick = onClickQuote,
        )
    }
}

/** 툴바 아이콘 간격. 기존 균등 분배(SpaceBetween) 때의 간격을 유지 */
private val MARKDOWN_TOOLBAR_ICON_GAP = 20.dp

/** 가로 모드·분할 화면 등 툴바 위 여유 공간이 좁을 때도 최소 1행은 보이도록 보장 */
private val MARKDOWN_MENU_MIN_HEIGHT = 48.dp

/**
 * 아이콘 위쪽으로 메뉴를 띄울 거리.
 * 아이콘 위에는 툴바 여백 16dp가 있으므로, 그 위로 8dp 더 올려 툴바에 바로 붙인다
 */
private val MARKDOWN_MENU_LIFT = 24.dp

/** 메뉴가 화면 밖으로 나가지 않도록 두는 좌우 여백 */
private val MARKDOWN_MENU_SCREEN_MARGIN = 16.dp

/**
 * 툴바 아이콘에서 펼쳐지는 메뉴 카드.
 *
 * Material3 DropdownMenu는 시스템 바 높이만큼 위로 밀려 툴바와 멀어지므로
 * 위치를 직접 계산한다. 가로는 누른 아이콘에 맞추고, 세로는 툴바 바로 위에 붙인다.
 * 창 높이가 낮거나 키보드가 올라와 툴바 위 공간이 부족할 때만 그 가용 높이에 맞춰 스크롤한다
 */
@Composable
private fun MarkdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!expanded) return

    val density = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(density)
    val marginPx = with(density) { MARKDOWN_MENU_SCREEN_MARGIN.roundToPx() }
    val liftPx = with(density) { MARKDOWN_MENU_LIFT.roundToPx() }
    val minHeightPx = with(density) { MARKDOWN_MENU_MIN_HEIGHT.roundToPx() }
    val topBoundPx = statusBarTopPx + marginPx
    var maxMenuHeightPx by remember { mutableIntStateOf(Int.MAX_VALUE) }

    // 높이 제한과 Popup 위치 계산이 서로 다른 앵커를 참조하지 않게 한다.
    Spacer(
        modifier = Modifier.onGloballyPositioned { coordinates ->
            val anchor = coordinates.parentLayoutCoordinates ?: coordinates
            val anchorTop = anchor.positionInWindow().y.roundToInt()
            val available = (anchorTop - liftPx - topBoundPx).coerceAtLeast(minHeightPx)
            if (maxMenuHeightPx != available) {
                maxMenuHeightPx = available
            }
        }
    )

    val positionProvider = remember(marginPx, liftPx, topBoundPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val maxX = (windowSize.width - popupContentSize.width - marginPx)
                    .coerceAtLeast(marginPx)
                return IntOffset(
                    x = anchorBounds.left.coerceIn(marginPx, maxX),
                    y = (anchorBounds.top - popupContentSize.height - liftPx)
                        .coerceAtLeast(topBoundPx),
                )
            }
        }
    }

    val heightConstrainedModifier = if (maxMenuHeightPx < Int.MAX_VALUE) {
        modifier.heightIn(max = with(density) { maxMenuHeightPx.toDp() })
    } else {
        modifier
    }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true),
    ) {
        MarkdownMenuCard(
            modifier = heightConstrainedModifier,
            content = content,
        )
    }
}

@Composable
private fun MarkdownMenuCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = grey50(),
        shadowElevation = 8.dp,
    ) {
        // Popup 안에서는 최대 폭이 화면 전체라 항목의 fillMaxWidth가 화면을 다 채운다.
        // 가장 넓은 항목 기준으로 카드 폭을 잡는다
        Column(
            modifier = modifier
                .width(IntrinsicSize.Max)
                .verticalScroll(rememberScrollState()),
            content = content,
        )
    }
}

@Composable
private fun HighlightMenuItems(
    highlightColor: MarkdownHighlightColor?,
    onSelectHighlight: (MarkdownHighlightColor) -> Unit = {},
) {
    MarkdownHighlightColor.entries.forEach { color ->
        MarkdownMenuItem(
            label = color.label,
            swatch = color.swatch,
            isSelected = color == highlightColor,
        ) {
            onSelectHighlight(color)
        }
    }
}

/**
 * 메뉴 항목. [swatch]를 주면 앞에 색상 원이 붙고,
 * 선택된 항목은 원 안에 체크가 들어간다 (형광펜 메뉴)
 */
@Composable
private fun MarkdownMenuItem(
    label: String,
    swatch: Color? = null,
    isSelected: Boolean = false,
    onClick: () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp)
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (swatch != null) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(swatch),
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_check),
                        contentDescription = null,
                        tint = grey50(),
                        modifier = Modifier.size(11.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))
        }

        UText(
            text = label,
            style = UmcTypographyTokens.Subheadline,
            color = grey950(),
        )
    }
}

/** 텍스트 크기 메뉴 항목. 각 항목은 적용될 크기감으로 표시 */
@Composable
private fun TextSizeMenuItem(
    label: String,
    style: TextStyle,
    onClick: () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        UText(
            text = label,
            style = style,
            color = grey950(),
        )
    }
}

@Composable
private fun MarkdownToolbarIcon(
    iconRes: Int,
    isActive: Boolean = false,
    onClick: () -> Unit = {},
) {
    Icon(
        painter = painterResource(id = iconRes),
        contentDescription = null,
        tint = if (isActive) main500() else grey600(),
        modifier = Modifier
            .size(24.dp)
            .clickable { onClick() },
    )
}

/** 본문 아래에 표시되는 첨부 이미지 정사각 썸네일. 우상단 버튼으로 삭제 */
@Composable
private fun AttachedImageThumbnail(
    image: NoticeImageAttachment,
    onRemove: () -> Unit = {},
) {
    Box(modifier = Modifier.size(96.dp)) {
        val thumbnailModifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, grey200(), RoundedCornerShape(12.dp))

        // 프리뷰에서는 coil을 로드하지 않으므로 자리 표시자로 대체
        if (LocalInspectionMode.current) {
            Box(modifier = thumbnailModifier.background(grey100()))
        } else {
            AsyncImage(
                model = image.uri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = thumbnailModifier,
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .size(20.dp)
                .clip(CircleShape)
                .background(grey400())
                .clickable { onRemove() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_close_big),
                contentDescription = null,
                tint = grey50(),
                modifier = Modifier.size(10.dp),
            )
        }
    }
}

/** 본문 아래에 표시되는 링크 첨부 패널. 우상단 X로 닫음 */
@Composable
private fun NoticeLinkPanel(
    linkText: String,
    onLinkTextChanged: (String) -> Unit = {},
    onClose: () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(grey100())
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_blog_link),
                contentDescription = null,
                tint = main500(),
                modifier = Modifier.size(24.dp),
            )

            Spacer(modifier = Modifier.width(8.dp))

            UText(
                text = AppStrings.NOTICE_WRITE_LINK_TITLE,
                style = UmcTypographyTokens.HeadlineBold,
                color = grey950(),
                modifier = Modifier.weight(1f),
            )

            Icon(
                painter = painterResource(id = R.drawable.ic_close_big),
                contentDescription = null,
                tint = grey500(),
                modifier = Modifier
                    .size(24.dp)
                    .clickable { onClose() },
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 포커스가 와도 테두리 색이 바뀌지 않는 기존 모양을 그대로 둔다
        UTextField(
            value = linkText,
            onValueChange = onLinkTextChanged,
            placeholder = AppStrings.NOTICE_WRITE_LINK_HINT,
            placeholderColor = grey400(),
            textStyle = UmcTypographyTokens.Subheadline,
            textColor = grey950(),
            backgroundColor = grey50(),
            strokeColor = grey200(),
            focusStrokeColor = grey200(),
            cursorColor = grey950(),
            cornerRadius = 10.dp,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 15.dp),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 투표는 공지당 최대 1개임을 안내하는 다이얼로그 */
@Composable
private fun VoteMaxDialog(
    onDismiss: () -> Unit = {},
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = grey50(),
        shape = RoundedCornerShape(20.dp),
        text = {
            UText(
                text = AppStrings.NOTICE_WRITE_VOTE_MAX,
                style = UmcTypographyTokens.Title3Bold,
                color = grey950(),
            )
        },
        confirmButton = {
            UButton(
                text = AppStrings.COMMON_CONFIRM,
                onClick = onDismiss,
                backgroundColor = grey100(),
                textColor = grey800(),
                contentPadding = PaddingValues(vertical = 14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        },
    )
}

/** 진행 다이얼로그 (이미지 업로드 / AI 처리 공용) */
@Composable
private fun ProcessingDialog(message: String) {
    Dialog(onDismissRequest = { }) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(grey50())
                .padding(horizontal = 48.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(
                color = main500(),
                trackColor = main100(),
                strokeWidth = 5.dp,
                modifier = Modifier.size(48.dp),
            )

            Spacer(modifier = Modifier.height(24.dp))

            UText(
                text = message,
                style = UmcTypographyTokens.Subheadline,
                color = grey700(),
            )
        }
    }
}

/** 게시판 분류 칩. 드롭다운 칩은 선택 시 선택된 이름으로 라벨이 바뀜 */
@Composable
private fun WriteBoardChip(
    text: String,
    isSelected: Boolean,
    hasDropdownIcon: Boolean = false,
    onClick: () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (isSelected) grey950() else grey100())
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UText(
            text = text,
            style = UmcTypographyTokens.SubheadlineBold,
            color = if (isSelected) grey50() else grey500(),
        )

        if (hasDropdownIcon) {
            Spacer(modifier = Modifier.width(4.dp))

            // 텍스트 라인 높이보다 작게 고정해 텍스트만 있는 칩과 높이를 일치시킴
            Icon(
                painter = painterResource(id = R.drawable.ic_dropdown_down),
                contentDescription = null,
                tint = if (isSelected) grey50() else grey500(),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
internal fun NoticeWriteScreenPreview() {
    NoticeWriteScreen(
        uiState = NoticeWriteUiState(
            writerRole = NoticeWriterRole.CENTRAL_CORE,
            availableCategories = persistentListOf(
                WriteCategory(WriteCategoryType.ALL_GISU, AppStrings.NOTICE_WRITE_ALL_GISU),
                WriteCategory(WriteCategoryType.GISU, AppStrings.NOTICE_WRITE_SPECIFIC_GISU),
                WriteCategory(WriteCategoryType.CENTRAL_STAFF, AppStrings.NOTICE_WRITE_CATEGORY_CENTRAL),
                WriteCategory(WriteCategoryType.SCHOOL_CORE, AppStrings.NOTICE_WRITE_CATEGORY_SCHOOL_CORE),
                WriteCategory(WriteCategoryType.SCHOOL_PART_LEADER, AppStrings.NOTICE_WRITE_CATEGORY_PART_LEADER),
            ),
            // 중앙운영진 카테고리는 대상 칩 없이 CENTRAL_MEMBER로 발행한다.
            selectedCategory = WriteCategory(WriteCategoryType.CENTRAL_STAFF, AppStrings.NOTICE_WRITE_CATEGORY_CENTRAL),
            availableGisus = persistentListOf(
                GisuItem(gisuId = 12, generation = 12),
                GisuItem(gisuId = 9, generation = 9),
            ),
            targetGisuId = 12,
            authorityGisuId = 12,
        ),
    )
}

@Preview(showBackground = true)
@Composable
internal fun NoticeWriteScreenFixedGisuPreview() {
    NoticeWriteScreen(
        uiState = NoticeWriteUiState(
            writerRole = NoticeWriterRole.SCHOOL_CORE,
            selectedCategory = WriteCategory(WriteCategoryType.SCHOOL_CORE, AppStrings.NOTICE_WRITE_CATEGORY_SCHOOL_CORE),
            boardChips = persistentListOf(BoardChipType.ALL, BoardChipType.STAFF, BoardChipType.PART),
            // 운영진 공지는 본교 운영진 전체(SCHOOL_PART_LEADER)를 대상으로 한다.
            isStaffSelected = true,
            writerSchoolId = 7,
            writerSchoolName = "중앙대학교",
            availableGisus = persistentListOf(GisuItem(gisuId = 12, generation = 12)),
            targetGisuId = 12,
            authorityGisuId = 12,
        ),
    )
}

@Preview(showBackground = true)
@Composable
internal fun NoticeWriteScreenSuperAdminPreview() {
    NoticeWriteScreen(
        uiState = NoticeWriteUiState(
            writerRole = NoticeWriterRole.SUPER_ADMIN,
            selectedCategory = WriteCategory(WriteCategoryType.ALL_GISU, AppStrings.NOTICE_WRITE_ALL_GISU),
            availableGisus = persistentListOf(GisuItem(gisuId = 12, generation = 12)),
        ),
    )
}

@Preview(showBackground = true)
@Composable
internal fun NoticeHighlightMenuPreview() {
    Box(modifier = Modifier.padding(16.dp)) {
        MarkdownMenuCard {
            HighlightMenuItems(highlightColor = MarkdownHighlightColor.PURPLE)
        }
    }
}

/**
 * 클립보드의 텍스트를 읽는다. 여러 항목이면 줄바꿈으로 잇는다.
 * Android 10부터 포커스가 있는 앱만 읽을 수 있는데, 메뉴를 눌러 호출되므로 문제없다
 */
private fun readClipboardText(context: Context): String {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return ""
    val clip = manager.primaryClip ?: return ""
    return (0 until clip.itemCount)
        .mapNotNull { clip.getItemAt(it)?.coerceToText(context)?.toString() }
        .joinToString("\n")
        .trim()
}

@Preview(showBackground = true, widthDp = 400, heightDp = 900)
@Composable
internal fun NoticeWriteSingleCategoryPreview() {
    val category = WriteCategory(WriteCategoryType.SCHOOL_PART_LEADER, AppStrings.NOTICE_WRITE_CATEGORY_PART_LEADER)
    NoticeWriteScreen(uiState = NoticeWriteUiState(
        writerRole = NoticeWriterRole.SCHOOL_PART_LEADER,
        selectedCategory = category,
        availableCategories = persistentListOf(category),
        boardChips = persistentListOf(BoardChipType.PART),
        availableGisus = persistentListOf(GisuItem(gisuId = 12, generation = 12)),
        authorityGisuId = 12,
        targetGisuId = 12,
        writerSchoolId = 7,
        writerSchoolName = "UMC 대학교",
    ))
}

@Composable
internal fun NoticeOrganizationSheetContent(
    title: String,
    items: ImmutableList<String>,
    isLoaded: Boolean,
    emptyText: String,
    onSelect: (Int) -> Unit = {},
) {
    USelectSheetContent(
        title = title,
        items = items,
        onSelect = onSelect,
        emptyContent = {
            if (isLoaded) {
                UText(text = emptyText, style = UmcTypographyTokens.Body, color = grey600())
            } else {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), color = main500())
            }
        },
    )
}

@Preview(showBackground = true)
@Composable
internal fun NoticeOrganizationEmptyPreview() {
    NoticeOrganizationSheetContent(
        title = AppStrings.NOTICE_WRITE_CHAPTER_SELECT,
        items = persistentListOf(), isLoaded = true, emptyText = AppStrings.NOTICE_WRITE_NO_CHAPTERS,
    )
}


private fun centralChallengerPreviewState(
    role: NoticeWriterRole,
    operating: Boolean = false,
    type: WriteCategoryType = WriteCategoryType.GISU,
    gisuId: Int = 12,
): NoticeWriteUiState {
    val state = NoticeWriteUiState(
        writerRole = role, isCentralOperatingMember = operating,
        availableGisus = persistentListOf(GisuItem(12, 12), GisuItem(9, 9)),
        authorityGisuId = 12, targetGisuId = gisuId, organizationGisuId = gisuId,
        chapterList = persistentListOf(Chapter(5, "담당 지부")),
        schoolList = persistentListOf(SchoolInfo(7, "중앙대학교")),
    )
    val categories = createCategories(role, state.availableGisus, gisuId,
        challengerPermission = state.challengerPermission)
    val (chips, hint) = createBoardChips(role, type, challengerPermission = state.challengerPermission)
    return state.copy(
        availableCategories = categories.toImmutableList(),
        selectedCategory = categories.first { it.type == type },
        boardChips = chips.toImmutableList(), boardHint = hint,
    )
}

@Preview(showBackground = true, widthDp = 360, heightDp = 900)
@Composable
internal fun NoticeWriteCentralSchoolPartPreview() {
    NoticeWriteScreen(uiState = centralChallengerPreviewState(NoticeWriterRole.CENTRAL_CORE).let {
        it.copy(selectedSchool = it.schoolList.first(), selectedPart = UserPart.WEB_PRODUCT_ENGINEER)
    })
}

@Preview(showBackground = true, widthDp = 360, heightDp = 900)
@Composable
internal fun NoticeWriteOperatingPastPartPreview() {
    NoticeWriteScreen(uiState = centralChallengerPreviewState(
        NoticeWriterRole.CENTRAL_STAFF, operating = true, gisuId = 9,
    ).let { it.copy(selectedChapter = it.chapterList.first(), selectedPart = UserPart.PLAN) })
}

@Preview(showBackground = true, widthDp = 360, heightDp = 900)
@Composable
internal fun NoticeWriteEducationChallengerPreview() {
    NoticeWriteScreen(uiState = centralChallengerPreviewState(
        NoticeWriterRole.CENTRAL_STAFF,
    ).copy(selectedPart = UserPart.PLAN))
}

@Preview(showBackground = true, widthDp = 360, heightDp = 900)
@Composable
internal fun NoticeWriteOperatingAllGisuPreview() {
    NoticeWriteScreen(uiState = centralChallengerPreviewState(
        NoticeWriterRole.CENTRAL_STAFF, operating = true, type = WriteCategoryType.ALL_GISU,
    ))
}
