package com.umc.presentation.notice.write

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownReviewRegressionTest {
    private fun render(raw: String, readOnly: Boolean = false) =
        MarkdownVisualTransformation(Color.Gray, Color.Blue, isReadOnly = readOnly).parse(raw).transformed.text

    @Test
    fun `툴바로 시작한 굵게와 취소선은 상태로 표시하고 공백을 마커 밖에 저장한다`() {
        listOf(MarkdownStyle.BOLD, MarkdownStyle.STRIKETHROUGH).forEach { style ->
            var state = MarkdownEditorState().toggle(style)
            fun type(text: String) {
                text.forEach { character ->
                    val value = state.value
                    val at = value.selection.min
                    state = state.change(value.copy(text = value.text.replaceRange(at, at, character.toString()), selection = TextRange(at + 1)))
                }
            }
            type("공지 ")
            val edit = MarkdownVisualTransformation(Color.Gray, Color.Blue, managedRuns = state.formatting.runs).parse(state.value.text).transformed.text
            assertEquals("공지 ", edit.text)
            assertTrue(edit.spanStyles.isNotEmpty())
            state = state.toggle(style)
            type("안내")
            val marker = if (style == MarkdownStyle.BOLD) "**" else "~~"
            assertEquals("${marker}공지$marker 안내", state.serialized().text)
            assertEquals("공지 안내", render(state.serialized().text, true).text)
        }
    }

    @Test
    fun `대문자 스킴은 실제 클릭 콜백에서만 정규화하고 경로 쿼리는 보존한다`() {
        for (raw in listOf("[링크](Https://A.dev/Path?Key=Value)", "HTTPS://A.dev/Path?Key=Value",
            "[메일](MAILTO:Team@A.dev)", "[전화](TEL:01012345678)")) {
            val opened = mutableListOf<String>()
            val text = MarkdownVisualTransformation(Color.Gray, Color.Blue, isReadOnly = true, onOpenUrl = { opened += it }).parse(raw).transformed.text
            val link = text.getLinkAnnotations(0, text.length).single().item as LinkAnnotation.Clickable
            link.linkInteractionListener!!.onClick(link)
            val expected = when {
                raw.contains("MAILTO") -> "mailto:Team@A.dev"
                raw.contains("TEL:") -> "tel:01012345678"
                else -> "https://A.dev/Path?Key=Value"
            }
            assertEquals(listOf(expected), opened)
        }
    }

    @Test
    fun `본문 크기 선택은 목록과 인용 접두어를 유지한다`() {
        listOf("- ", "– ", "> ", "1. ", "12. ").forEach { prefix ->
            val value = TextFieldValue(prefix + "본문", TextRange(prefix.length + 1))
            assertEquals(value, MarkdownEditActions.applyHeading(value, MarkdownHeading.BODY))
        }
        assertEquals("본문", MarkdownEditActions.applyHeading(TextFieldValue("## 본문", TextRange(4)), MarkdownHeading.BODY).text)
    }

    @Test
    fun `AI 여러 줄 삽입은 결과 마커와 커서 뒤 사용자 서식을 유지한다`() {
        val source = "**앞뒤**"
        val summary = "**요약**\n~~둘째~~\n*셋째*"
        val result = MarkdownEditActions.insertText(TextFieldValue(source, TextRange(3)), summary)
        assertEquals("**앞**\n$summary\n**뒤**", result.text)
        assertEquals("앞\n요약\n둘째\n셋째\n뒤", render(result.text).text)
        val detail = render(result.text, true)
        assertTrue(detail.spanStyles.any { it.item.fontWeight == FontWeight.Bold && it.end == detail.length })
        assertEquals("$summary", MarkdownEditActions.insertText(TextFieldValue("지울 내용", TextRange(0, 5)), summary).text)
    }

    @Test
    fun `AI 독립 문단은 인라인 서식의 모든 표시 커서에서 앞뒤 본문을 보존한다`() {
        val wrappers = listOf("**" to "**", "~~" to "~~", "<u>" to "</u>",
            "<mark>" to "</mark>", "`" to "`", "**_" to "_**")
        val body = "앞문장뒤"
        val summary = "**요약**\n일반 *문장*"
        wrappers.forEach { (open, close) ->
            val raw = open + body + close
            val shown = MarkdownVisualTransformation(Color.Gray, Color.Blue).parse(raw).transformed
            for (cursor in 0..body.length) {
                val original = shown.offsetMapping.transformedToOriginal(cursor)
                val result = MarkdownEditActions.insertText(TextFieldValue(raw, TextRange(original)), summary)
                val expected = (if (cursor > 0) body.take(cursor) + "\n" else "") + "요약\n일반 문장" +
                    (if (cursor < body.length) "\n" + body.drop(cursor) else "")
                assertEquals("raw=$raw cursor=$cursor result=${result.text}", expected, render(result.text, true).text)
                assertTrue(result.text.contains(summary))
            }
        }
    }

    @Test
    fun `서식 URL 뒤 문장부호와 조사는 링크 주소에 닫는 마커를 포함하지 않는다`() {
        for (suffix in listOf(".", "입니다", "을 확인")) {
            for (body in listOf("https://a.com", "[신청](https://a.com)")) {
                val raw = "**$body**$suffix"
                val read = render(raw, true)
                val expectedBody = if (body.startsWith("[")) "신청" else body
                assertEquals(raw, expectedBody + suffix, read.text)
                assertEquals(raw, listOf("https://a.com"), read.getLinkAnnotations(0, read.length).map { (it.item as LinkAnnotation.Clickable).tag })
                assertTrue(raw, read.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
            }
        }
    }

    @Test
    fun `앞 공백 취소선은 엄격한 편집 원문과 읽기 레거시 구제를 구분한다`() {
        val raw = "참여해 주세요~~ 감사합니다~~"
        assertEquals(raw, render(raw).text)
        val read = render(raw, true)
        assertEquals("참여해 주세요 감사합니다", read.text)
        assertTrue(read.spanStyles.any { it.item.textDecoration == androidx.compose.ui.text.style.TextDecoration.LineThrough })
    }

    @Test
    fun `링크 라벨 일부를 꾸며도 하나의 링크와 원래 URL을 유지한다`() {
        for (raw in listOf("[word](https://a.dev)", "**[word](https://a.dev)**")) {
            val edit = MarkdownVisualTransformation(Color.Gray, Color.Blue).parse(raw).transformed
            val offset = edit.text.text.indexOf("word")
            val value = TextFieldValue(raw, TextRange(edit.offsetMapping.transformedToOriginal(offset + 1), edit.offsetMapping.transformedToOriginal(offset + 3)))
            val result = MarkdownEditActions.toggleUnderline(value)
            val read = render(result.text, true)
            assertEquals(result.text, "word", read.text)
            val link = read.getLinkAnnotations(0, read.length).single()
            assertEquals("https://a.dev", (link.item as LinkAnnotation.Clickable).tag)
            assertEquals(0, link.start)
            assertEquals(4, link.end)
        }
    }
}
