package com.umc.presentation.notice.write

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

}
