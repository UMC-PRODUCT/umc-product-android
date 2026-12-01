package com.umc.presentation.notice.write

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class MarkdownEditorStateTest {
    private fun type(state: MarkdownEditorState, text: String): MarkdownEditorState {
        var current = state
        text.forEach { char ->
            val value = current.value
            val at = value.selection.min
            current = current.change(value.copy(text = value.text.replaceRange(at, value.selection.max, char.toString()), selection = TextRange(at + 1)))
        }
        return current
    }
    private fun render(state: MarkdownEditorState) = MarkdownVisualTransformation(Color.Gray, Color.Blue,
        managedRuns = state.formatting.runs).parse(state.value.text).transformed.text

    @Test fun `빈 툴바 서식은 문자열이 아닌 상태만 바꾸고 원래대로 끌 수 있다`() {
        val on = MarkdownEditorState().toggle(MarkdownStyle.BOLD)
        assertEquals("", on.value.text)
        assertTrue(MarkdownStyle.BOLD in on.activeStyles())
        assertEquals("", on.serialized().text)
        assertFalse(NoticeWriteUiState(isEditMode = true, title = "제목").withEditor(on).enableRegister)
        val off = on.toggle(MarkdownStyle.BOLD)
        assertEquals("", off.value.text)
        assertFalse(MarkdownStyle.BOLD in off.activeStyles())
    }

    @Test fun `리터럴 마커는 편집 표시 저장 본문 판정에서 실제 문자다`() {
        listOf("****", "____", "~~~~", "tel 010-****-1234 name ____ end", "<u></u>").forEach { raw ->
            val state = type(MarkdownEditorState(), raw)
            assertEquals(raw, render(state).text)
            assertEquals(raw, state.serialized().text)
            assertTrue(raw, NoticeWriteUiState(isEditMode = true, title = "제목").withEditor(state).enableRegister)
        }
    }

    @Test fun `굵게 입력 공백 해제의 실제 상태 경로는 엄격한 저장 문자열을 만든다`() {
        var state = type(MarkdownEditorState().toggle(MarkdownStyle.BOLD), "공지 ")
        assertEquals("공지 ", render(state).text)
        assertTrue(render(state).spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        assertEquals("**공지** ", state.serialized().text)
        state = type(state.toggle(MarkdownStyle.BOLD), "안내")
        assertEquals("공지 안내", render(state).text)
        assertEquals("**공지** 안내", state.serialized().text)
        assertEquals(state.serialized().text, MarkdownEditActions.sanitizeForSubmit(state.serialized().text))
    }

    @Test fun `한글 조합 갱신은 원문과 composition을 재작성하지 않는다`() {
        var state = MarkdownEditorState().toggle(MarkdownStyle.BOLD)
        state = state.change(TextFieldValue("ㄱ", TextRange(1), TextRange(0, 1)))
        state = state.change(TextFieldValue("고", TextRange(1), TextRange(0, 1)))
        state = state.change(TextFieldValue("공", TextRange(1), TextRange(0, 1)))
        assertEquals("공", state.value.text)
        assertEquals(TextRange(0, 1), state.value.composition)
        assertEquals("**공**", state.serialized().text)
        state = state.change(state.value.copy(composition = null))
        assertEquals("공", state.value.text)
        assertEquals("**공**", state.committed().value.text)
    }

    @Test fun `커서 이동 선택 교체와 삭제는 적용 구간을 함께 갱신한다`() {
        var state = type(MarkdownEditorState().toggle(MarkdownStyle.UNDERLINE), "가나다")
        state = state.change(state.value.copy(selection = TextRange(1)))
        assertEquals("<u>가나다</u>", state.value.text)
        assertEquals("가나다", render(state).text)
        state = state.change(state.value.copy(selection = TextRange(4, 5)))
        state = state.change(state.value.copy(text = state.value.text.replaceRange(4, 5, "라"), selection = TextRange(5)))
        assertEquals("가라다", render(state).text)
    }

    @Test fun `마커 모양 리터럴에 Enter를 쳐도 추정한 닫는 문자를 덧붙이지 않는다`() {
        listOf("****", "____", "user_name", "2 * 3").forEach { raw ->
            val state = MarkdownEditorState(TextFieldValue(raw, TextRange(raw.length)))
            val next = state.change(TextFieldValue(raw + "\n", TextRange(raw.length + 1)))
            assertEquals(raw + "\n", next.value.text)
        }
    }

    @Test fun `같은 문서의 사용자 리터럴과 관리 서식은 섞여도 서로 삭제되지 않는다`() {
        val raw = "010-****-1234 "
        val state = type(MarkdownEditorState(TextFieldValue(raw, TextRange(raw.length))).toggle(MarkdownStyle.BOLD), "공지 ")
        assertEquals(raw + "공지 ", render(state).text)
        assertEquals(raw + "**공지** ", state.serialized().text)
    }

    @Test fun `상태 이벤트 생성 테스트는 직렬화 멱등성과 표시 본문을 보존한다`() {
        val random = Random(40212)
        repeat(300) { case ->
            var state = MarkdownEditorState()
            val expected = StringBuilder()
            repeat(15) {
                if (random.nextBoolean()) state = state.toggle(listOf(MarkdownStyle.BOLD, MarkdownStyle.ITALIC, MarkdownStyle.UNDERLINE, MarkdownStyle.STRIKETHROUGH).random(random))
                val text = listOf("가", "나", " ", "다").random(random)
                state = type(state, text)
                expected.append(text)
            }
            val saved = state.serialized().text
            assertEquals("case=$case source=${state.value.text} saved=$saved", expected.toString(), render(state).text)
            val read = MarkdownVisualTransformation(Color.Gray, Color.Blue, isReadOnly = true).parse(saved).transformed.text
            val edit = render(state)
            assertEquals("case=$case saved=$saved", expected.toString(), read.text)
            read.text.indices.filterNot { read[it].isWhitespace() }.forEach { at ->
                assertEquals("case=$case saved=$saved at=$at", semanticStyle(edit, at), semanticStyle(read, at))
            }
            assertEquals("case=$case saved=$saved", saved, MarkdownEditActions.sanitizeForSubmit(saved))
        }
    }
    @Test fun `서식 해제 뒤 직접 쓴 완성 마크다운은 자동 변환을 유지한다`() {
        var state = type(MarkdownEditorState().toggle(MarkdownStyle.BOLD), "앞 ").toggle(MarkdownStyle.BOLD)
        state = type(state, "**수동**")
        assertEquals("앞 수동", render(state).text)
        assertEquals("**앞 수동**", state.serialized().text)
    }

    @Test fun `거절된 길이 초과는 문자열 서식 상태를 함께 보존하고 감소 편집은 허용한다`() {
        listOf(2_995, 2_996).forEach { length ->
            val initial = NoticeWriteUiState(isEditMode = true, title = "제목", content = TextFieldValue("가".repeat(length), TextRange(length)))
            val pending = initial.withEditor(initial.editorState.toggle(MarkdownStyle.BOLD))
            val next = type(pending.editorState, "나")
            val applied = pending.tryWithEditor(next)
            if (length == 2_995) {
                assertNotNull(applied)
                assertEquals(3_000, applied!!.preparedContent.length)
            } else {
                assertNull(applied)
                assertEquals(length, pending.content.text.length)
                assertTrue(MarkdownStyle.BOLD in pending.editorState.activeStyles())
            }
        }
        val over = NoticeWriteUiState(isEditMode = true, title = "제목", content = TextFieldValue("가".repeat(3_002)))
        assertNotNull(over.tryWithEditor(MarkdownEditorState(TextFieldValue("가".repeat(3_001)))))
    }

    @Test fun `리터럴 바로 옆에 생성한 서식은 하나의 마커 묶음으로 합쳐지지 않는다`() {
        listOf("****", "____", "~~~~", "\\").forEach { prefix ->
            listOf(MarkdownStyle.BOLD, MarkdownStyle.ITALIC, MarkdownStyle.STRIKETHROUGH).forEach { style ->
                val state = type(MarkdownEditorState(TextFieldValue(prefix, TextRange(prefix.length))).toggle(style), "본문")
                val saved = state.serialized().text
                val read = MarkdownVisualTransformation(Color.Gray, Color.Blue, isReadOnly = true).parse(saved).transformed.text.text
                assertEquals("prefix=$prefix style=$style saved=$saved", prefix + "본문", read)
                assertEquals(saved, MarkdownEditActions.sanitizeForSubmit(saved))
            }
        }
    }

    @Test fun `코드와 링크 URL에는 입력 대기 서식을 덧씌우지 않는다`() {
        listOf("`code`" to 3, "[label](https://a.dev)" to 12).forEach { (raw, cursor) ->
            val state = MarkdownEditorState(TextFieldValue(raw, TextRange(cursor)))
            assertEquals(state, state.toggle(MarkdownStyle.BOLD))
        }
    }

    @Test fun `제목 안의 기울임 입력도 블록 굵기를 유지한다`() {
        val state = type(MarkdownEditorState(TextFieldValue("# ", TextRange(2))).toggle(MarkdownStyle.ITALIC), "제목")
        val shown = render(state)
        assertTrue(shown.spanStyles.any { it.item.fontWeight == FontWeight.Bold && it.start == 0 && it.end == 2 })
        assertEquals("# *제목*", state.serialized().text)
    }

    private fun semanticStyle(text: AnnotatedString, at: Int): List<Any> {
        val style = text.spanStyles.filter { at in it.start until it.end }
            .fold(SpanStyle()) { result, item -> result.merge(item.item) }
        return listOf(style.fontWeight ?: FontWeight.Normal, style.fontStyle ?: FontStyle.Normal,
            style.textDecoration ?: TextDecoration.None)
    }

    @Test fun `목록 Enter에서도 사용자 리터럴을 미완성 서식으로 닫지 않는다`() {
        listOf("user_name", "2 * 3", "____", "****").forEach { body ->
            val raw = "1. $body"
            val state = MarkdownEditorState(TextFieldValue(raw, TextRange(raw.length)))
            val next = state.change(TextFieldValue(raw + "\n", TextRange(raw.length + 1)))
            assertEquals(raw, raw + "\n2. ", next.value.text)
        }
    }

    @Test fun `입력 대기뿐인 빈 목록은 Enter로 탈출하고 작성한 서식은 확정한다`() {
        var state = MarkdownEditorState(TextFieldValue("- ", TextRange(2))).toggle(MarkdownStyle.BOLD)
        val empty = state.change(TextFieldValue("- \n", TextRange(3)))
        assertEquals("", empty.value.text)
        state = type(state, "강조 ")
        val next = state.change(state.value.copy(text = state.value.text + "\n", selection = TextRange(state.value.text.length + 1)))
        assertEquals("- **강조** \n- ", next.value.text)
    }

    @Test fun `기존 링크 안의 서식 해제 입력도 링크 하나와 원래 URL을 유지한다`() {
        val raw = "**[word](https://a.dev)**"
        val state = type(MarkdownEditorState(TextFieldValue(raw, TextRange(4))).toggle(MarkdownStyle.BOLD), "x")
        val saved = state.serialized().text
        val read = MarkdownVisualTransformation(Color.Gray, Color.Blue, isReadOnly = true).parse(saved).transformed.text
        assertEquals("wxord", read.text)
        assertEquals(1, read.getLinkAnnotations(0, read.length).size)
        assertEquals(FontWeight.Normal, semanticStyle(read, 1)[0])
        assertEquals(FontWeight.Bold, semanticStyle(read, 0)[0])
    }

    @Test fun `기존 굵은 기울임에서 부분 해제 입력은 나머지 서식을 유지한다`() {
        val raw = "**_abc_**"
        val state = type(MarkdownEditorState(TextFieldValue(raw, TextRange(4))).toggle(MarkdownStyle.ITALIC), "x")
        val saved = state.serialized().text
        val read = MarkdownVisualTransformation(Color.Gray, Color.Blue, isReadOnly = true).parse(saved).transformed.text
        assertEquals("axbc", read.text)
        assertEquals(FontStyle.Italic, semanticStyle(read, 0)[1])
        assertEquals(FontStyle.Normal, semanticStyle(read, 1)[1])
        assertEquals(FontWeight.Bold, semanticStyle(read, 1)[0])
    }

    @Test fun `일반 커서 이동은 공백 서식과 리터럴을 재작성하지 않는다`() {
        listOf("Name: <u>   </u> body", "**** __ ~~~~", "[ ](https://a.dev)").forEach { raw ->
            val state = MarkdownEditorState(TextFieldValue(raw)).toggle(MarkdownStyle.BOLD)
            val next = state.change(state.value.copy(selection = TextRange(raw.length, 1)))
            assertEquals(raw, next.value.text)
            assertEquals(TextRange(raw.length, 1), next.value.selection)
            assertEquals(MarkdownEditorFormatting(), next.formatting)
        }
    }

    @Test fun `대기 서식과 관리 구간의 붙여넣기는 기존 후처리 결과를 따른다`() {
        val states = listOf(
            MarkdownEditorState().toggle(MarkdownStyle.BOLD),
            type(MarkdownEditorState().toggle(MarkdownStyle.BOLD), "word "),
        )
        listOf("**paste**", "a\u200Bb", "• item\r\nnext", "** legacy **").forEach { pasted ->
            states.forEach { state ->
                val before = if (state.formatting.runs.isEmpty()) state.value else state.committed().value
                val at = before.selection.min
                val expected = MarkdownEditActions.processContentChange(before, before.copy(
                    text = before.text.replaceRange(at, before.selection.max, pasted),
                    selection = TextRange(at + pasted.length),
                ))
                val raw = state.value
                val next = state.change(raw.copy(text = raw.text + pasted, selection = TextRange(raw.text.length + pasted.length)))
                assertEquals("paste=$pasted", expected, next.value)
                assertEquals(MarkdownEditorFormatting(), next.formatting)
                assertFalse(next.value.text.contains('\\'))
            }
        }
    }

    @Test fun `일반 여러 줄 붙여넣기도 개행 ZWS 불릿을 정규화한다`() {
        val pasted = "• item\r\n\u200Bnext"
        val next = MarkdownEditorState().change(TextFieldValue(pasted, TextRange(pasted.length)))
        assertEquals("- item\nnext", next.value.text)
        assertEquals(TextRange(next.value.text.length), next.value.selection)
    }

    @Test fun `다문자 IME 조합과 확정은 대기 서식을 유지한다`() {
        val pending = MarkdownEditorState().toggle(MarkdownStyle.BOLD)
        val composing = pending.change(TextFieldValue("한글", TextRange(2), TextRange(0, 2)))
        assertEquals("한글", composing.value.text)
        assertEquals(TextRange(0, 2), composing.value.composition)
        val confirmed = composing.change(TextFieldValue("한국어", TextRange(3)))
        assertEquals("한국어", confirmed.value.text)
        assertEquals("**한국어**", confirmed.serialized().text)
        assertEquals(pending.formatting.pendingStyles, confirmed.formatting.pendingStyles)
    }

    @Test fun `관리 구간 앞의 숨긴 이스케이프 삭제는 쌍과 좌표를 함께 정리한다`() {
        val raw = "\\- item tail"
        listOf(
            MarkdownEditorFormatting(pendingStyles = setOf(MarkdownStyle.BOLD)),
            MarkdownEditorFormatting(runs = listOf(MarkdownManagedRun(8, 12, setOf(MarkdownStyle.BOLD)))),
        ).forEach { formatting ->
            val state = MarkdownEditorState(TextFieldValue(raw, TextRange(2)), formatting)
            val next = state.change(TextFieldValue(raw.removeRange(1, 2), TextRange(1)))
            assertEquals(if (formatting.runs.isEmpty()) " item tail" else " item **tail**", next.value.text)
            assertEquals(TextRange(0), next.value.selection)
        }
    }

    @Test fun `관리 리터럴의 백슬래시는 숨긴 이스케이프로 삭제하지 않는다`() {
        val state = type(MarkdownEditorState().toggle(MarkdownStyle.BOLD), "\\*")
        val next = state.change(TextFieldValue("\\", TextRange(1)))
        assertEquals("\\", next.value.text)
        assertEquals("\\", render(next).text)
    }

    @Test fun `서식 확정 뒤 선택 교체 붙여넣기는 양쪽 원문을 보존한다`() {
        val state = MarkdownEditorState(TextFieldValue("abc tail", TextRange(1, 2)),
            MarkdownEditorFormatting(runs = listOf(MarkdownManagedRun(0, 3, setOf(MarkdownStyle.BOLD)))))
        val next = state.change(TextFieldValue("aXYc tail", TextRange(3)))
        assertEquals("**aXYc** tail", next.value.text)
        assertEquals(TextRange(5), next.value.selection)
    }

}
