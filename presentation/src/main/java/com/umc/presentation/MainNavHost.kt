package com.umc.presentation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import com.umc.domain.session.SessionExpiryBus
import androidx.navigation.navDeepLink
import androidx.navigation.compose.currentBackStackEntryAsState
import com.umc.component.fcm.CommunityNotification
import com.umc.component.fcm.NoticeNotification
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.example.mypage.memberprofile.MemberProfileRoute
import com.example.mypage.mycard.MycardRoute
import com.umc.presentation.act.ActManageRoute
import com.umc.presentation.act.admin.challenger.AdminChallengerDetailRoute
import com.example.mypage.mycontent.MyContentRoute
import com.example.mypage.mypage.MypageRoute
import com.example.mypage.activityhistory.ActivityHistoryRoute
import com.example.mypage.profile.ProfileRoute
import com.example.mypage.qrcode.QrCodeRoute
import com.example.mypage.receivedcard.ReceivedCardRoute
import com.umc.failcode.SignUpFailRoute
import com.umc.failcode.code.SignUpFailCodeRoute
import com.umc.permission.PermissionRoute
import com.umc.presentation.home.home.HomeRoute
import com.umc.presentation.home.notification.NotificationRoute
import com.umc.presentation.home.schedule.add.ScheduleAddRoute
import com.umc.presentation.home.schedule.detail.ScheduleDetailRoute
import com.umc.domain.model.enums.SignUpType
import com.umc.presentation.login.LoginRoute
import com.umc.presentation.login.emaillogin.EmailLoginRoute
import com.umc.presentation.signup.SignUpRoute
import com.umc.presentation.login.findpassword.FindPasswordRoute
import com.umc.presentation.notice.NoticeRoute
import com.umc.presentation.notice.adminnotice.AdminNoticeRoute
import com.umc.presentation.notice.search.NoticeSearchRoute
import com.umc.presentation.notice.detail.NoticeDetailRoute
import com.umc.presentation.notice.write.NoticeWriteRoute
import com.umc.presentation.signup.email.EmailSignUpRoute
import com.umc.presentation.signup.social.SocialSignUpRoute
import com.umc.presentation.splash.SplashRoute
import com.umc.presentation.community.CommunityRoute
import com.umc.presentation.community.chatting.CommunityChattingRoute
import com.umc.presentation.community.search.CommunitySearchRoute
import com.umc.presentation.community.create.CommunityCreateRoute
import com.umc.presentation.community.edit.CommunityEditRoute
import com.umc.presentation.study.ActStudyRoute
import com.umc.presentation.study.admin.group.create.AdminStudyGroupCreateRoute
import com.umc.presentation.study.admin.group.schedule.AdminStudyGroupScheduleRoute
import com.umc.presentation.study.normal.UserStudyRoute
import com.umc.component.base.CollectUiEvents

private const val COMMUNITY_REFRESH_KEY = "community_refresh"
// 강퇴 확인을 마친 스레드 ID (검색 결과에서 제거하는 데 사용)
private const val COMMUNITY_KICK_ACKNOWLEDGED_KEY = "community_kick_acknowledged"
private const val NOTICE_REFRESH_KEY = "notice_refresh"

// 마이페이지 '나의 스터디'에서 활동 탭으로 갈 때 스터디 탭을 열어 달라는 일회성 신호
private const val ACT_OPEN_STUDY_TAB_KEY = "act_open_study_tab"
private const val COMMUNITY_THREAD_DEEP_LINK_BASE =
    "https://api.university.neordinary.com/community/threads"


/**
 * 공지 목록 화면에 새로고침이 필요함을 알린다.
 * 목록이 백스택 어디에 있든(작성 -> 목록, 상세 -> 목록) 찾아서 표시한다
 */
private fun NavHostController.notifyNoticeListRefresh() {
    runCatching { getBackStackEntry(MainDestination.Notice) }
        .getOrNull()
        ?.savedStateHandle
        ?.set(NOTICE_REFRESH_KEY, true)
}

/**
 * 로그아웃·세션 만료·가입 실패로 인증 흐름(스플래시·로그인)으로 돌아간다.
 *
 * 하단 탭은 popUpTo(Home) { saveState = true }로 화면을 ViewModel째 보관하는데, popUpTo(0)은 현재 스택만
 * 비우고 이 보관분은 남긴다. 남겨 두면 이전 계정의 ViewModel(예: 공지 목록)이 토큰 없이 요청을 반복해
 * 로그인 화면이 계속 처음으로 되돌아가고, 다음 계정이 그 탭을 열면 이전 계정의 화면이 복원된다.
 * 그래서 이동 전에 보관된 스택을 모두 지운다. 남은 항목이 있어도 뒤이은 popUpTo(0)이 함께 걷어낸다
 */
private fun NavHostController.navigateToAuth(destination: MainDestination) {
    val (home, others) = graph.partition { it.hasRoute<MainDestination.Home>() }
    others.forEach { clearBackStack(it.id) }
    // Home은 popUpTo 대상이라, 첫 항목이 이미 다른 스택에 묶여 있으면 보관 스택이 Home에만 매핑된다.
    // Home을 지우면 현재 스택의 Home까지 함께 꺼내므로 반드시 마지막에, navigate 전에 지운다
    home.forEach { clearBackStack(it.id) }
    navigate(destination) {
        popUpTo(0) { inclusive = true }
        launchSingleTop = true
    }
}

@Composable
fun MainNavHost(
    navHostController: NavHostController,
    modifier: Modifier = Modifier,
) {
    // 세션 만료(재로그인 필요) 전역 관찰 — 어느 화면에서 만료되든 여기 한 곳에서 처리한다.
    //
    // 스플래시로 보내면 안 된다. 스플래시가 하는 일이 저장된 토큰으로 내 정보를 조회하는 것이라,
    // 만료 상태에서 스플래시로 되돌리면 그 조회가 또 실패하고 다시 만료 신호를 쏘아
    // renew -> me -> renew ... 가 끝없이 반복된다. 만료의 해답은 재조회가 아니라 재로그인이다.
    CollectUiEvents(SessionExpiryBus.expired) {
        // 이미 로그인 화면이면(스플래시·로그아웃이 같은 이유로 먼저 보낸 경우) 다시 이동하지 않는다.
        if (navHostController.currentDestination?.hasRoute<MainDestination.Login>() == true) {
            return@CollectUiEvents
        }
        navHostController.navigateToAuth(MainDestination.Login)
    }

    val pendingLink by PendingDeepLink.updates.collectAsStateWithLifecycle()
    val currentEntry by navHostController.currentBackStackEntryAsState()
    LaunchedEffect(pendingLink, currentEntry) {
        val link = pendingLink ?: return@LaunchedEffect
        // Home은 인증 완료 후에만 스택에 들어온다. 로그인·가입 중에는 목적지를 보관한다.
        val authenticated = runCatching { navHostController.getBackStackEntry(MainDestination.Home) }.isSuccess
        if (!authenticated) return@LaunchedEffect
        val target = CommunityNotification.parse(mapOf("deepLink" to link.toString()))
        val currentThreadId = currentEntry
            ?.takeIf { it.destination.hasRoute<MainDestination.CommunityChatting>() }
            ?.toRoute<MainDestination.CommunityChatting>()?.threadId
        val noticeTarget = NoticeNotification.fromLink(link.toString())
        val currentNoticeId = currentEntry
            ?.takeIf { it.destination.hasRoute<MainDestination.NoticeDetail>() }
            ?.toRoute<MainDestination.NoticeDetail>()?.noticeId
        PendingDeepLink.consume()
        if (target != null && target.threadId == currentThreadId) return@LaunchedEffect
        if (noticeTarget != null && noticeTarget.noticeId == currentNoticeId) return@LaunchedEffect
        runCatching { navHostController.navigate(link) }
            .onFailure { android.util.Log.w("DeepLink", "Unable to navigate to pending link", it) }
    }

    NavHost(
        modifier = modifier.fillMaxSize(),
        navController = navHostController,


        // 스플래시에서 저장된 토큰으로 자동 로그인 판정 후 홈/로그인/코드입력으로 분기
        startDestination = MainDestination.Splash,

        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
        popEnterTransition = { EnterTransition.None },
        popExitTransition = { ExitTransition.None },
    ) {
        composable<MainDestination.Splash> {
            // 스플래시는 백스택에서 제거 (뒤로가기 시 스플래시로 돌아가지 않도록)
            SplashRoute(
                navigateToLogin = {
                    // 세션 만료 신호도 같은 목적지로 보내므로 중복 적재를 막는다.
                    navHostController.navigate(MainDestination.Login) {
                        popUpTo(MainDestination.Splash) { inclusive = true }
                        launchSingleTop = true
                    }
                },
                navigateToMain = {
                    navHostController.navigate(MainDestination.Home) {
                        popUpTo(MainDestination.Splash) { inclusive = true }
                    }
                },
                navigateToInputCode = {
                    navHostController.navigate(MainDestination.SignUpFailCode) {
                        popUpTo(MainDestination.Splash) { inclusive = true }
                    }
                }
            )
        }

        composable<MainDestination.Login> {
            LoginRoute(
                navigateToMain = {
                    navHostController.navigate(MainDestination.Home) {
                        popUpTo(MainDestination.Login) { inclusive = true }
                    }
                },
                navigateToSignUp = { oAuthToken ->
                    // 소셜 로그인 후 미가입 회원 -> 이메일 인증 단계부터 진행
                    navHostController.navigate(MainDestination.SocialSignUp(oAuthToken))
                },
                navigateToEmailLogin = {
                    navHostController.navigate(MainDestination.EmailLogin)
                },
                navigateToInputCode = {
                    // 챌린저 ID가 없는 회원 -> 코드 입력 화면으로 이동
                    navHostController.navigate(MainDestination.SignUpFailCode)
                },
            )
        }

        composable<MainDestination.EmailLogin> {
            EmailLoginRoute(
                navigateToBack = { navHostController.popBackStack() },
                navigateToMain = {
                    navHostController.navigate(MainDestination.Home) {
                        popUpTo(0) { inclusive = true }
                    }
                },
                navigateToFindPassword = {
                    navHostController.navigate(MainDestination.FindPassword)
                },
                navigateToInputCode = {
                    // 챌린저 ID가 없는 회원 -> 코드 입력 화면으로 이동
                    navHostController.navigate(MainDestination.SignUpFailCode)
                },
                navigateToSignUp = {
                    navHostController.navigate(MainDestination.EmailSignUp)
                },
            )
        }

        // 비밀번호 찾기 (이메일 인증 후 새 비밀번호 설정)
        composable<MainDestination.FindPassword> {
            FindPasswordRoute(
                navigateToBack = { navHostController.popBackStack() },
                navigateToLogin = { navHostController.popBackStack() },
            )
        }

        // 개인정보 입력 단계 (signUpType에 따라 소셜/이메일 회원가입 API 분기)
        composable<MainDestination.SignUp> { backStackEntry ->
            val destination = backStackEntry.toRoute<MainDestination.SignUp>()
            SignUpRoute(
                signUpType = SignUpType.valueOf(destination.signUpType),
                oAuthVerificationToken = destination.oAuthVerificationToken,
                emailVerificationToken = destination.emailVerificationToken,
                rawPassword = destination.rawPassword,
                navigateToBack = { navHostController.popBackStack() },
                navigateToPermission = { navHostController.navigate(MainDestination.Permission) },
            )
        }

        // 소셜 회원가입 (이메일 인증)
        composable<MainDestination.SocialSignUp> { backStackEntry ->
            val destination = backStackEntry.toRoute<MainDestination.SocialSignUp>()
            SocialSignUpRoute(
                oAuthVerificationToken = destination.oAuthVerificationToken,
                navigateToBack = { navHostController.popBackStack() },
                navigateToNext = { oAuthToken, emailToken ->
                    navHostController.navigate(
                        MainDestination.SignUp(
                            signUpType = SignUpType.SOCIAL.name,
                            oAuthVerificationToken = oAuthToken,
                            emailVerificationToken = emailToken,
                        )
                    )
                },
            )
        }

        // 이메일 회원가입 (이메일 인증 + 비밀번호 설정)
        composable<MainDestination.EmailSignUp> {
            EmailSignUpRoute(
                navigateToBack = { navHostController.popBackStack() },
                navigateToNext = { emailToken, rawPassword ->
                    navHostController.navigate(
                        MainDestination.SignUp(
                            signUpType = SignUpType.EMAIL.name,
                            emailVerificationToken = emailToken,
                            rawPassword = rawPassword,
                        )
                    )
                },
            )
        }

        composable<MainDestination.Permission> {
            PermissionRoute(
                navigateToBack = { navHostController.popBackStack() },
                navigateToMain = {
                    // 스플래시는 이미 스택에서 제거된 상태라 가입 스택 전체를 비우고 홈으로
                    navHostController.navigate(MainDestination.Home) {
                        popUpTo(0) { inclusive = true }
                    }
                },
                navigateToFail = {
                    navHostController.navigate(MainDestination.SignUpFail) {
                        popUpTo(MainDestination.Permission) { inclusive = true }
                    }
                },
            )
        }

        composable<MainDestination.SignUpFail> {
            SignUpFailRoute(
                navigateToCode = { navHostController.navigate(MainDestination.SignUpFailCode) },
                navigateToLogin = {
                    navHostController.navigateToAuth(MainDestination.Login)
                },
            )
        }

        composable<MainDestination.SignUpFailCode> {
            SignUpFailCodeRoute(
                navigateToBack = { navHostController.popBackStack() },
                navigateToHome = {
                    navHostController.navigate(MainDestination.Home) {
                        popUpTo(0) { inclusive = true }
                    }
                },
                navigateToLogin = {
                    navHostController.navigateToAuth(MainDestination.Login)
                },
            )
        }

        /**공지 탭에 대한 내용입니다.**/
        //공지 목록
        composable<MainDestination.Notice> { backStackEntry ->
            // 공지 작성·수정·삭제 후 돌아오면 목록을 다시 불러온다
            val shouldRefresh by backStackEntry
                .savedStateHandle
                .getStateFlow(NOTICE_REFRESH_KEY, false)
                .collectAsStateWithLifecycle()

            NoticeRoute(
                shouldRefresh = shouldRefresh,
                onRefreshHandled = {
                    backStackEntry.savedStateHandle[NOTICE_REFRESH_KEY] = false
                },
                navigateToSearch = { gisuId, noticeTab, chapterId, schoolId, part ->
                    navHostController.navigate(
                        MainDestination.NoticeSearch(gisuId, noticeTab, chapterId, schoolId, part)
                    )
                },
                navigateToAdminNotice = { gisuId ->
                    navHostController.navigate(MainDestination.AdminNotice(gisuId))
                },
                navigateToWrite = {
                    navHostController.navigate(MainDestination.NoticeWrite())
                },
                navigateToDetail = { noticeId ->
                    navHostController.navigate(MainDestination.NoticeDetail(noticeId))
                },
            )
        }

        //공지 작성 (권한별 카테고리/게시판 분류). noticeId가 있으면 수정 모드
        composable<MainDestination.NoticeWrite> { backStackEntry ->
            val destination = backStackEntry.toRoute<MainDestination.NoticeWrite>()
            NoticeWriteRoute(
                editNoticeId = destination.noticeId,
                navigateToBack = { navHostController.popBackStack() },
                onSubmitSuccess = {
                    navHostController.notifyNoticeListRefresh()
                    navHostController.popBackStack()
                },
            )
        }

        //공지 상세
        composable<MainDestination.NoticeDetail>(
            deepLinks = listOf(
                navDeepLink { uriPattern = "umc://notice/{noticeId}" }
            ),
        ) { backStackEntry ->
            val destination = backStackEntry.toRoute<MainDestination.NoticeDetail>()
            NoticeDetailRoute(
                noticeId = destination.noticeId,
                navigateToBack = { navHostController.popBackStack() },
                navigateToEdit = { noticeId ->
                    navHostController.navigate(MainDestination.NoticeWrite(noticeId))
                },
                onDeleted = {
                    navHostController.notifyNoticeListRefresh()
                    navHostController.popBackStack()
                },
            )
        }

        //운영진 공지 (권한별 탭 노출)
        composable<MainDestination.AdminNotice> { backStackEntry ->
            val destination = backStackEntry.toRoute<MainDestination.AdminNotice>()
            AdminNoticeRoute(
                gisuId = destination.gisuId,
                navigateToBack = { navHostController.popBackStack() },
                navigateToSearch = { gisuId, noticeTab, schoolId ->
                    navHostController.navigate(
                        MainDestination.NoticeSearch(
                            gisuId = gisuId,
                            noticeTab = noticeTab,
                            schoolId = schoolId,
                        )
                    )
                },
                navigateToDetail = { noticeId ->
                    navHostController.navigate(MainDestination.NoticeDetail(noticeId))
                },
            )
        }

        //공지 검색
        composable<MainDestination.NoticeSearch> { backStackEntry ->
            val destination = backStackEntry.toRoute<MainDestination.NoticeSearch>()
            NoticeSearchRoute(
                gisuId = destination.gisuId,
                noticeTab = destination.noticeTab,
                chapterId = destination.chapterId,
                schoolId = destination.schoolId,
                part = destination.part,
                navigateToBack = { navHostController.popBackStack() },
                navigateToDetail = { noticeId ->
                    navHostController.navigate(MainDestination.NoticeDetail(noticeId))
                },
            )
        }

        /**활동 화면**/
        composable<MainDestination.Act> { backStackEntry ->
            val openStudyTab by backStackEntry
                .savedStateHandle
                .getStateFlow(ACT_OPEN_STUDY_TAB_KEY, false)
                .collectAsStateWithLifecycle()

            ActManageRoute(
                openStudyTab = openStudyTab,
                onStudyTabOpened = {
                    backStackEntry.savedStateHandle[ACT_OPEN_STUDY_TAB_KEY] = false
                },
                onNavigateToChallengerDetail = { challengerId ->
                    navHostController.navigate(
                        MainDestination.AdminChallengerDetail(challengerId)
                    )
                },
                adminStudyContent = { isActive ->
                    ActStudyRoute(
                        isAdmin = true,
                        isActive = isActive,
                        onNavigateCreateGroup = {
                            navHostController.navigate(MainDestination.AdminStudyGroupCreate)
                        },
                        onNavigateAddSchedule = { groupId, groupTitle, groupPart ->
                            navHostController.navigate(
                                MainDestination.AdminStudyGroupSchedule(
                                    groupId = groupId,
                                    groupTitle = groupTitle,
                                    groupPart = groupPart,
                                )
                            )
                        },
                    )
                },
                userStudyContent = { isActive ->
                    UserStudyRoute(isActive = isActive)
                },
            )
        }

        composable<MainDestination.AdminChallengerDetail> { backStackEntry ->
            val destination =
                backStackEntry.toRoute<MainDestination.AdminChallengerDetail>()
            AdminChallengerDetailRoute(
                challengerId = destination.challengerId,
                onNavigateToBack = { navHostController.popBackStack() },
            )
        }

        composable<MainDestination.AdminStudyGroupCreate> {
            AdminStudyGroupCreateRoute(
                navigateBack = {
                    navHostController.popBackStack()
                },
            )
        }

        composable<MainDestination.AdminStudyGroupSchedule> { backStackEntry ->

            val destination =
                backStackEntry.toRoute<MainDestination.AdminStudyGroupSchedule>()

            AdminStudyGroupScheduleRoute(
                groupId = destination.groupId,
                groupTitle = destination.groupTitle,
                groupPart = destination.groupPart,
                onNavigateBack = {
                    navHostController.popBackStack()
                },
            )
        }



        //홈 화면
        composable<MainDestination.Home> {
            HomeRoute(
                onNavigateToNotice = {
                    navHostController.navigate(MainDestination.Notice)
                },
                onNavigateToScheduleAdd = {
                    navHostController.navigate(MainDestination.ScheduleAdd)
                },
                onNavigateToScheduleDetail = {
                    //여기서 인자를 던지면, savedStateHandle에서 받아채서 ViewModel에서 처리
                    navHostController.navigate(MainDestination.ScheduleDetail(scheduleId = it.id, plusDay = it.plusDay))
                },
                onNavigateToNotification = {
                    navHostController.navigate(MainDestination.Notification)
                },
                onNavigateToCardShare = {
                    navHostController.navigate(MainDestination.Mycard(openExchangeDialog = true)){
                        popUpTo<MainDestination.Home> {
                            saveState = true
                        }
                        launchSingleTop = true
                        //restoreState = true
                    }
                }
            )
        }
        //공지 화면
        composable<MainDestination.Notification>{
            NotificationRoute()
        }


        //일정 생성
        composable<MainDestination.ScheduleAdd> {
            ScheduleAddRoute(
                scheduleId = -1,
                onNavigateToBack = {navHostController.popBackStack()},
                onShowAttendanceDialog = { _, _ -> }
            )
        }
        //일정 수정
        composable<MainDestination.ScheduleEdit> {backStackEntry ->
            val destination = backStackEntry.toRoute<MainDestination.ScheduleEdit>()

            ScheduleAddRoute(
                scheduleId = destination.scheduleId, // 실제 수정할 scheduleId
                onNavigateToBack = { navHostController.popBackStack() },
                onShowAttendanceDialog = { _, _ -> }
            )
        }
        //일정 상세
        composable<MainDestination.ScheduleDetail>{ data ->

            ScheduleDetailRoute(
                onBackClick = {navHostController.popBackStack()},
                onNavigateToAttendSchedule = {
                    /** 일정 출석 페이지로 이동하기**/
                    // 하단 탭 이동과 같은 스택([Home, Act])을 만들어 뒤로가기가 홈으로 돌아오게 한다
                    navHostController.navigate(MainDestination.Act){
                        popUpTo<MainDestination.Home>{
                            inclusive = false
                        }
                        launchSingleTop = true
                    }
                },
                onNavigateToEditSchedule = { scheduleId ->
                    navHostController.navigate(MainDestination.ScheduleEdit(scheduleId = scheduleId))
                }
            )
        }

        /**마이페이지 관련 정의**/

        //신 마이페이지
        composable<MainDestination.Mycard>(
            deepLinks = listOf(
                navDeepLink {
                    // 스토어 URL 기반 딥링크 패턴 매핑
                    uriPattern = "umc://card?memberId={memberId}"
                },
                navDeepLink {
                    uriPattern = "https://api.university.neordinary.com/community/threads/card?memberId={memberId}"
                }
            )
        ) { backStackEntry ->
            // Type-Safe Navigation 파라미터 추출 (딥링크 포함)
            val mycardDestination = backStackEntry.toRoute<MainDestination.Mycard>()
            val targetMemberId = mycardDestination.memberId
            val openExchangeDialog = mycardDestination.openExchangeDialog


            MycardRoute(
                targetMemberId = targetMemberId,
                openExchangeDialog = openExchangeDialog,
                viewProfileOnly = mycardDestination.viewProfileOnly,
                onNavigateBack = { navHostController.popBackStack() },
                onNavigateToMypage = {
                    navHostController.navigate(MainDestination.Mypage)
                },
                onNavigateToMyqrCode = {
                    navHostController.navigate(MainDestination.Qrcode)
                },
                onNavigateToEditCard = {
                    navHostController.navigate(MainDestination.MyProfile)
                },
                onNavigateToReceivedCard = {
                    navHostController.navigate(MainDestination.ReceivedCard)
                },
                onNavigateToMyStudy = {
                    // 하단 탭에서 활동을 누른 것과 같은 스택을 만든 뒤, 스터디 탭을 열어 달라는 신호를 남긴다
                    navHostController.navigate(MainDestination.Act) {
                        popUpTo(MainDestination.Home) {
                            // 딥링크로 연 타인 명함까지 저장하면 MY 탭을 누를 때 그 명함이 복원되므로 내 명함일 때만 저장한다
                            saveState = targetMemberId == null
                            inclusive = false
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                    runCatching { navHostController.getBackStackEntry(MainDestination.Act) }
                        .getOrNull()
                        ?.savedStateHandle
                        ?.set(ACT_OPEN_STUDY_TAB_KEY, true)
                },
                onNavigateToActivityHistory = {
                    navHostController.navigate(MainDestination.ActivityHistory)
                }
            )
        }

        //타인 프로필 조회 (스레드 > 프로필 정보 보기)
        composable<MainDestination.MemberProfile> {
            MemberProfileRoute(
                onNavigateBack = { navHostController.popBackStack() }
            )
        }

        //구 마이페이지 -> 신 설정
        composable<MainDestination.Mypage>{
            MypageRoute(
                onNavigateToEditProfile = {
                    navHostController.navigate(MainDestination.MyProfile)
                },
                onNavigateToMyContent = {type ->
                    navHostController.navigate(MainDestination.MyContent(showType = type))
                },
                onNavigateToLogin = {
                    // 로그아웃·회원탈퇴 모두 이 경로로 온다
                    navHostController.navigateToAuth(MainDestination.Splash)
                },
                onNavigateToQrCode = {
                    navHostController.navigate(MainDestination.Qrcode)
                },
                onNavigateToBack = {
                    navHostController.popBackStack()
                }
            )

        }

        //내 활동
        composable<MainDestination.MyContent> {
            MyContentRoute(
                onNavigateToPostDetail = { id ->
                    /** id를 줘서 커뮤니티 게시글 상세 페이지로 이동*/
                }
            )
        }

        //내 프로필
        composable<MainDestination.MyProfile> {
            ProfileRoute(
                onNavigateToBack = {
                    navHostController.popBackStack()
                }
            )
        }

        //활동 이력
        composable<MainDestination.ActivityHistory> {
            ActivityHistoryRoute(
                onNavigateToBack = {
                    navHostController.popBackStack()
                }
            )
        }

        /**qr 코드**/
        composable<MainDestination.Qrcode> {
            QrCodeRoute(
                onNavigateToBack = {
                    navHostController.popBackStack()
                }
            )
        }

        //받은 명함
        composable<MainDestination.ReceivedCard> {
            ReceivedCardRoute (
                onNavigateToBack = {
                    navHostController.popBackStack()
                }
            )
        }





        /** 커뮤니티 화면 **/
        composable<MainDestination.Community> {
            CommunityRoute(
                onNavigateToThreadDetail = { threadId, isKicked ->
                    navHostController.navigate(
                        MainDestination.CommunityChatting(
                            threadId = threadId,
                            isKicked = isKicked,
                        )
                    )
                },
                onNavigateToSearch = {
                    navHostController.navigate(
                        MainDestination.CommunitySearch
                    )
                },
                onNavigateToCreateThread = {
                    navHostController.navigate(
                        MainDestination.CommunityCreate
                    )
                },
                onNavigateToEditThread = { threadId ->
                    navHostController.navigate(
                        MainDestination.CommunityEdit(
                            threadId = threadId,
                        )
                    )
                },
            )
        }

        /** 커뮤니티 스레드 만들기 화면 **/
        composable<MainDestination.CommunityCreate> {
            CommunityCreateRoute(
                onNavigateBack = {
                    navHostController.popBackStack()
                },
                onNavigateToEmojiPicker = {
                    // 이모지 선택 화면 또는 다이얼로그 연결
                },
                onCreateSuccess = {
                    navHostController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.set(
                            COMMUNITY_REFRESH_KEY,
                            true,
                        )

                    navHostController.popBackStack()
                },
            )
        }

        /** 커뮤니티 스레드 수정 화면 **/
        composable<MainDestination.CommunityEdit> { backStackEntry ->
            val destination =
                backStackEntry.toRoute<MainDestination.CommunityEdit>()

            CommunityEditRoute(
                threadId = destination.threadId,
                onNavigateBack = {
                    navHostController.popBackStack()
                },
                onNavigateToEmojiPicker = {
                    // 이모지 선택 화면 또는 다이얼로그 연결
                },
                onEditSuccess = {
                    navHostController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.set(
                            COMMUNITY_REFRESH_KEY,
                            true,
                        )

                    navHostController.popBackStack()
                },
                onDeleteSuccess = {
                    // 채팅방에서 진입했어도 삭제된 채팅방을 건너뛰고 커뮤니티 목록으로 복귀
                    if (!navHostController.popBackStack<MainDestination.Community>(inclusive = false)) {
                        // 딥링크로 들어와 Community 가 스택에 없으면 삭제된 채팅방 엔트리까지 함께 걷어낸다.
                        if (!navHostController.popBackStack<MainDestination.CommunityChatting>(inclusive = true)) {
                            navHostController.popBackStack()
                        }
                        navHostController.navigate(MainDestination.Community) {
                            launchSingleTop = true
                        }
                    }
                },
            )
        }

        /** 커뮤니티 검색 화면 **/
        composable<MainDestination.CommunitySearch> { backStackEntry ->
            val acknowledgedKickThreadId by backStackEntry
                .savedStateHandle
                .getStateFlow<String?>(COMMUNITY_KICK_ACKNOWLEDGED_KEY, null)
                .collectAsStateWithLifecycle()

            CommunitySearchRoute(
                acknowledgedKickThreadId = acknowledgedKickThreadId,
                onKickAcknowledgedHandled = {
                    backStackEntry.savedStateHandle[COMMUNITY_KICK_ACKNOWLEDGED_KEY] = null
                },
                onNavigateBack = {
                    navHostController.popBackStack()
                },
                onNavigateToThreadDetail = { threadId, isKicked ->
                    navHostController.navigate(
                        MainDestination.CommunityChatting(
                            threadId = threadId,
                            isKicked = isKicked,
                        )
                    )
                },
            )
        }

        composable<MainDestination.CommunityChatting>(
            deepLinks = listOf(
                navDeepLink {
                    uriPattern = "$COMMUNITY_THREAD_DEEP_LINK_BASE?threadId={threadId}"
                },
                navDeepLink {
                    uriPattern = "$COMMUNITY_THREAD_DEEP_LINK_BASE/{threadId}"
                },
                navDeepLink {
                    uriPattern = "umc://thread?threadId={threadId}"
                },
                navDeepLink {
                    uriPattern = "umc://thread/{threadId}"
                }
            ),
        ) { backStackEntry ->
            val destination = backStackEntry.toRoute<MainDestination.CommunityChatting>()
            val shouldRefresh by backStackEntry
                .savedStateHandle
                .getStateFlow(COMMUNITY_REFRESH_KEY, false)
                .collectAsStateWithLifecycle()

            CommunityChattingRoute(
                onViewMemberProfile = { memberId -> navHostController.navigate(MainDestination.MemberProfile(memberId = memberId)) },
                onBack = {
                    navHostController.popBackStack()
                },
                onEditThread = {
                    navHostController.navigate(
                        MainDestination.CommunityEdit(destination.threadId)
                    )
                },
                shouldRefresh = shouldRefresh,
                onRefreshHandled = {
                    backStackEntry.savedStateHandle[COMMUNITY_REFRESH_KEY] = false
                    navHostController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.set(COMMUNITY_REFRESH_KEY, true)
                },
                onThreadDeleted = {
                    if (!navHostController.popBackStack<MainDestination.Community>(inclusive = false)) {
                        navHostController.navigate(MainDestination.Community) {
                            popUpTo<MainDestination.CommunityChatting> { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                    navHostController.currentBackStackEntry
                        ?.savedStateHandle
                        ?.set(COMMUNITY_REFRESH_KEY, true)
                },
                onKickAcknowledged = {
                    // 목록은 복귀 시 폴링으로 다시 받아오고, 검색 결과는 갱신되지 않으므로 직접 제거하게 알린다
                    navHostController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.set(COMMUNITY_KICK_ACKNOWLEDGED_KEY, destination.threadId)
                    navHostController.popBackStack()
                },
            )
        }
    }
}
