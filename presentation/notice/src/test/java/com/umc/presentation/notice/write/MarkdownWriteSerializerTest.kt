package com.umc.presentation.notice.write

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.*
import org.junit.Test

class MarkdownWriteSerializerTest {
    @Test fun `인식한 공백 전용 일반 서식만 풀고 리터럴 코드 링크는 보존한다`() {
        val cases = mapOf("이름: <u>   </u>" to "이름:    ", "<mark>  </mark>" to "  ",
            "`<u>   </u>`" to "`<u>   </u>`", "[ ](https://a.dev)" to "[ ](https://a.dev)",
            "****" to "****", "____" to "____", "~~~~" to "~~~~", "__init__" to "__init__")
        cases.forEach { (raw, expected) ->
            val saved = MarkdownEditActions.sanitizeForSubmit(raw)
            assertEquals(raw, expected, saved)
            assertEquals(raw, saved, MarkdownEditActions.sanitizeForSubmit(saved))
        }
    }
    @Test fun `관리 구간의 양끝 공백과 중첩 순서는 iOS 쓰기 규칙을 따른다`() {
        val source = " 앞 뒤 "
        val serialized = MarkdownWriteSerializer.serialize(source, listOf(MarkdownManagedRun(0, source.length,
            setOf(MarkdownStyle.BOLD, MarkdownStyle.ITALIC, MarkdownStyle.UNDERLINE, MarkdownStyle.STRIKETHROUGH))))
        assertEquals(" ~~<u>**_앞 뒤_**</u>~~ ", serialized.text)
        assertTrue(serialized.offsets.all { it in 0..serialized.text.length })
        assertTrue(serialized.offsets.toList().zipWithNext().all { (a,b) -> a <= b })
    }
    @Test fun `긴 굵게 취소선의 읽기 레거시 구제도 스택을 소모하지 않는다`() {
        val body = "가".repeat(3_000)
        for (marker in listOf("**", "~~")) {
            assertEquals("$marker$body$marker", normalizeLegacyWhitespaceMarkers("$marker$body$marker"))
            assertEquals(" $marker$body$marker ", normalizeLegacyWhitespaceMarkers("$marker $body $marker"))
        }
    }

    @Test fun `커밋된 선택 범위는 인접한 여는 마커와 닫는 마커를 포함하지 않는다`() {
        val renderer = MarkdownVisualTransformation(Color.Gray, Color.Blue)

        // 사례 1: `a` 뒤 굵게 `b`에서 `a`만 선택해 치환
        val adjacent = MarkdownEditorState(
            TextFieldValue("ab", TextRange(2)),
            MarkdownEditorFormatting(runs = listOf(MarkdownManagedRun(1, 2, setOf(MarkdownStyle.BOLD)))),
        ).change(TextFieldValue("ab", TextRange(0, 1)))
        assertEquals("a**b**", adjacent.value.text)
        assertEquals(TextRange(0, 1), adjacent.value.selection)
        val replacedA = adjacent.change(
            adjacent.value.copy(
                text = adjacent.value.text.replaceRange(0, 1, "Z"),
                selection = TextRange(1),
            ),
        )
        assertEquals("Z**b**", replacedA.value.text)
        assertEquals("Zb", renderer.parse(replacedA.value.text).transformed.text.text)

        // 사례 2: 굵게 `abc` 전체 선택 후 치환
        val full = MarkdownEditorState(
            TextFieldValue("abc", TextRange(3)),
            MarkdownEditorFormatting(runs = listOf(MarkdownManagedRun(0, 3, setOf(MarkdownStyle.BOLD)))),
        ).change(TextFieldValue("abc", TextRange(0, 3)))
        assertEquals("**abc**", full.value.text)
        assertEquals(TextRange(2, 5), full.value.selection)
        val replacedAll = full.change(
            full.value.copy(
                text = full.value.text.replaceRange(2, 5, "x"),
                selection = TextRange(3),
            ),
        )
        assertEquals("**x**", replacedAll.value.text)
        assertEquals("x", renderer.parse(replacedAll.value.text).transformed.text.text)
    }

    @Test fun `관리 구간 직전 백슬래시와 별표 기울임 전환의 리터럴 밑줄을 보존한다`() {
        val backslash = MarkdownWriteSerializer.serialize(
            "C:\\a",
            listOf(MarkdownManagedRun(3, 4, setOf(MarkdownStyle.BOLD))),
        )
        assertEquals("C:\\\\**a**", backslash.text)
        assertEquals("C:\\a", MarkdownParser.plainText(backslash.text))

        val italic = MarkdownWriteSerializer.serialize(
            "*a_b*x",
            listOf(MarkdownManagedRun(5, 6, setOf(MarkdownStyle.BOLD))),
        )
        assertEquals("_a\\_b_**x**", italic.text)
        assertEquals("a_bx", MarkdownParser.plainText(italic.text))
    }

    @Test fun `IME 조합 중인 다문자 변경은 붙여넣기 정규화를 건너뛴다`() {
        val incoming = TextFieldValue("• 안", TextRange(3), TextRange(0, 3))
        val result = MarkdownEditActions.processContentChange(TextFieldValue(), incoming)
        assertEquals(incoming, result)
    }

}
