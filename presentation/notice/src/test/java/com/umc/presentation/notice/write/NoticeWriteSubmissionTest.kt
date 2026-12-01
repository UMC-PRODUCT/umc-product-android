package com.umc.presentation.notice.write

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class NoticeWriteSubmissionTest {
    @Test
    fun `사용자 마커와 공백 서식 및 링크는 제목만 수정해도 저장 원문을 보존한다`() {
        val cases = listOf(
            "연락처: 010-****-1234", "성명: ________", "__init__ 메서드", "본문 ~~~~",
            "본문 [ ](https://zoom.us/j/1)",
            "<u></u>**본문**", "본문<u>", "</mark>본문", "~~~<mark></mark>~~가",
            "**가**<u></u>**나**", "**<u></u> 본문 <u></u>**", "`<u></u> ****`",
            "[링크](https://a.dev/<u>)", "[ 본문 ](https://a.dev/_path_)",
        )
        cases.forEach { raw ->
            val state = NoticeWriteUiState(isEditMode = true, title = "제목", content = TextFieldValue(raw))
            assertEquals(raw, raw, state.copy(title = "새 제목").preparedContent)
            assertTrue(raw, state.enableRegister)
            assertEquals(raw, raw, MarkdownEditActions.sanitizeForSubmit(state.preparedContent))
        }
    }

    @Test
    fun `정규화는 개행과 ZWS에만 적용하고 빈 줄을 보존한다`() {
        val raw = "\r\n<u></u>\r\n\r\n본문\u200B\r\n"
        assertEquals("\n<u></u>\n\n본문\n", MarkdownEditActions.sanitizeForSubmit(raw))
    }

    @Test
    fun `무작위 문서도 저장을 반복하면 원문과 서식이 유지된다`() {
        val random = Random(402)
        val fragments = listOf("가", " ", "\n", "*", "**", "__", "~~~~", "\\", "<u>", "</u>",
            "<mark>", "</mark>", "[ ](https://a.dev)", "`code`", "- ", "1. ")
        repeat(5_000) {
            val raw = buildString { repeat(random.nextInt(1, 25)) { append(fragments.random(random)) } }
            val saved = MarkdownEditActions.sanitizeForSubmit(raw)
            assertEquals(raw, MarkdownVisualTransformation(androidx.compose.ui.graphics.Color.Gray, androidx.compose.ui.graphics.Color.Blue).parse(raw).transformed.text.text,
                MarkdownVisualTransformation(androidx.compose.ui.graphics.Color.Gray, androidx.compose.ui.graphics.Color.Blue).parse(saved).transformed.text.text)
            assertEquals(raw, saved, MarkdownEditActions.sanitizeForSubmit(saved))
        }
    }

    @Test
    fun `긴 태그 코드 링크와 미완성 태그는 본문 검증에서 스택을 소모하지 않는다`() {
        val body = "가".repeat(3_000)
        listOf("<u></u>$body", "<u>$body</u>", "<mark>$body</mark>", "<u>$body",
            "<mark>$body", "`$body`", "[$body](https://a.dev)", "[링크](https://a.dev/$body)").forEach { raw ->
            assertEquals(raw, MarkdownEditActions.sanitizeForSubmit(raw))
            assertTrue(raw.take(40), MarkdownParser.hasMeaningfulBody(raw))
            MarkdownParser.parseInline(raw)
        }
        assertEquals("가\\나<", MarkdownParser.plainText("<u>가\\나\\<</u>"))
    }

    @Test
    fun `커서와 다른 필드 변경은 본문 검증 값을 유지하고 본문 변경은 갱신한다`() {
        val state = NoticeWriteUiState(isEditMode = true, title = "제목", content = TextFieldValue("본문"))
        val cursorOnly = state.withContent(TextFieldValue("본문", androidx.compose.ui.text.TextRange(1)))
        assertEquals(state.hasSubmitContent, cursorOnly.hasSubmitContent)
        assertTrue(cursorOnly.copy(title = "다른 제목", aiDownloadPercent = 42).enableRegister)
        assertFalse(cursorOnly.withContent(TextFieldValue("<u> </u>")).enableRegister)
        assertTrue(cursorOnly.withContent(TextFieldValue("**변경**")).enableRegister)
    }

    @Test
    fun `빈 목록과 마커뿐인 본문은 등록과 AI 입력에서 모두 거부한다`() {
        listOf("- ", "– ", "1. ", "123. ", "# ", "> ", "<u> </u>", "\u200B", "\n- \n1. \n> ").forEach { raw ->
            val state = NoticeWriteUiState(isEditMode = true, title = "제목", content = TextFieldValue(raw))
            assertFalse(raw, state.enableRegister)
            assertNull(raw, prepareNoticeAiInput(raw))
            assertFalse(state.withContent(TextFieldValue("본문")).withContent(TextFieldValue(raw)).enableRegister)
        }
    }

    @Test
    fun `코드와 이스케이프의 목록 모양 리터럴은 유효한 본문과 AI 입력이다`() {
        listOf("`- `", "`1. `", "\\- ", "1\\. ", "\\> ", "# - ", "- 본문", "1. 본문").forEach { raw ->
            val state = NoticeWriteUiState(isEditMode = true, title = "제목", content = TextFieldValue(raw))
            assertTrue(raw, state.enableRegister)
            assertEquals(raw, prepareNoticeAiInput(raw))
        }
        assertEquals("<u></u>**본문**\n", prepareNoticeAiInput("<u></u>**본문**\u200B\r\n"))
    }

}
