package com.umc.presentation.notice.write

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownVisualTransformationTest {

    @Test
    fun `중첩 빈 마커 이스케이프와 CRLF의 좌표 매핑은 범위 안에서 단조 증가한다`() {
        listOf("***a* b**", "**_abc_**", "<u></u>", "****", "\\*a", "# **a**\r\n> b").forEach { raw ->
            val transformed = editorParser().parse(raw).transformed
            val original = (0..raw.length).map { transformed.offsetMapping.originalToTransformed(it) }
            val visible = (0..transformed.text.length).map { transformed.offsetMapping.transformedToOriginal(it) }
            assertTrue(raw, original.all { it in 0..transformed.text.length })
            assertTrue(raw, visible.all { it in 0..raw.length })
            assertTrue(raw, original.zipWithNext().all { (a, b) -> a <= b })
            assertTrue(raw, visible.zipWithNext().all { (a, b) -> a <= b })
        }
    }

    @Test
    fun `평문 투영은 스타일과 링크 좌표를 만들지 않아도 읽기 표시 문자열과 같다`() {
        listOf(
            "# **a**\n\n> _b_",
            "**a `**b**` c**",
            "[**a**](https://a.dev/_x_) https://a.dev/a_b_c",
            "\\**literal\\** <mark>c</mark>",
            "** a ** ~~ b ~~",
        ).forEach { raw ->
            assertEquals(raw, readOnlyParser().parse(raw).transformed.text.text, MarkdownParser.plainText(raw))
        }
    }

    @Test
    fun `기울임과 굵게는 서로 중첩할 수 있다`() {
        listOf("*가 **나** 다*", "**가 *나* 다**", "_가 **나** 다_").forEach { raw ->
            listOf(editorParser(), readOnlyParser()).forEach { parser ->
                val text = parser.parse(raw).transformed.text
                assertEquals(raw, "가 나 다", text.text)
                assertTrue(raw, text.spanStyles.any { it.item.fontStyle == FontStyle.Italic && it.start <= 2 && it.end > 2 })
                assertTrue(raw, text.spanStyles.any { it.item.fontWeight == FontWeight.Bold && it.start <= 2 && it.end > 2 })
            }
        }
    }

    @Test
    fun `밑줄 기울임 경계는 식별자 예외 없이 SSOT를 따른다`() {
        listOf(editorParser(), readOnlyParser()).forEach { parser ->
            val text = parser.parse("_user_name_").transformed.text
            assertEquals("username_", text.text)
            assertTrue(text.spanStyles.any { it.item.fontStyle == FontStyle.Italic && it.start == 0 && it.end == 4 })
            val intraword = parser.parse("prefix_mid_suffix").transformed.text
            assertEquals("prefixmidsuffix", intraword.text)
            assertTrue(intraword.spanStyles.any { it.item.fontStyle == FontStyle.Italic && it.start == 6 && it.end == 9 })
            assertEquals("user_name", parser.parse("user_name").transformed.text.text)
        }
    }

    @Test
    fun `코드 내부 별표는 바깥 굵게를 닫지 않고 원문으로 표시한다`() {
        listOf(editorParser(), readOnlyParser()).forEach { parser ->
            val text = parser.parse("**a `**b**` c**").transformed.text
            assertEquals("a **b** c", text.text)
            val codeAt = text.text.indexOf('b')
            assertTrue(text.spanStyles.any { it.item.fontFamily == FontFamily.Monospace && it.start <= codeAt && it.end > codeAt })
            assertFalse(text.spanStyles.any { it.item.fontWeight == FontWeight.Bold && it.start <= codeAt && it.end > codeAt })
            assertTrue(text.spanStyles.any { it.item.fontWeight == FontWeight.Bold && it.start == 0 })
        }
    }

    @Test
    fun `링크와 코드 뒤에 붙은 서식은 앞 URL의 일부로 판단하지 않는다`() {
        listOf(
            "[신청서](https://forms.gle/abc)**필수**" to "신청서필수",
            "`https://a.com`**굵게**" to "https://a.com굵게",
            "[https://a.dev/**강조**](https://b.dev)" to "https://a.dev/강조",
        ).forEach { (raw, expected) ->
            val text = readOnlyParser().parse(raw).transformed.text
            assertEquals(raw, expected, text.text)
            assertTrue(raw, text.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        }
    }

    @Test
    fun `잘못된 RGBA는 fallback하고 유효한 범위 밖 성분만 clamp한다`() {
        val fallback = Color(1f, 1f, 0f, 0.4f)
        listOf("1,invalid,0,0,0.35", "NaN,0,0,0.35", "Infinity,0,0,0.35", "1,0,0", "1,0,0,0.35,0").forEach {
            assertEquals(it, fallback, parseMarkColor(it))
        }
        assertEquals(Color(1f, 0f, 0.5f, 1f), parseMarkColor("2,-1,0.5,3"))
    }

    @Test
    fun `빈 줄이나 다른 본문으로 떨어진 인용구는 세로선을 연결하지 않는다`() {
        listOf(
            "> 첫째\n\n> 둘째",
            "> 첫째\nx\n> 둘째",
            "> 첫째\r\n\r\n> 둘째",
        ).forEach { raw ->
            assertEquals(raw, 2, readOnlyParser().parse(raw).quoteBlocks.size)
            assertEquals(raw, 2, editorParser().parse(raw).quoteBlocks.size)
        }
        assertEquals(1, editorParser().parse("> 첫째\r\n> 둘째").quoteBlocks.size)
    }

    @Test
    fun `레거시 정규화는 코드와 이스케이프된 마커를 보존한다`() {
        val raw = """`** a ** ~~ x ~~` **일시: ** \** 리터럴 \**"""
        assertEquals(
            """`** a ** ~~ x ~~` **일시:**  \** 리터럴 \**""",
            normalizeLegacyWhitespaceMarkers(raw),
        )
        assertEquals("** a ** ~~ x ~~", readOnlyParser().parse("`** a ** ~~ x ~~`").transformed.text.text)
        assertEquals("<u>태그</u>", editorParser().parse("`<u>태그</u>`").transformed.text.text)
    }

    @Test
    fun `코드는 바깥 인라인 서식을 무시하고 링크는 유지한다`() {
        val raw = "~~[<u>**`코드`**</u>](https://umc.dev)~~"
        val text = readOnlyParser().parse(raw).transformed.text
        assertEquals("코드", text.text)
        assertFalse(text.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        assertTrue(text.spanStyles.any { it.item.fontFamily == FontFamily.Monospace })
        assertEquals(1, text.getLinkAnnotations(0, text.length).size)
        assertFalse(text.spanStyles.any { it.item.textDecoration == TextDecoration.LineThrough })
    }

    @Test
    fun `백슬래시 홀짝과 이스케이프된 닫는 마커를 구분한다`() {
        val parser = editorParser()
        val even = parser.parse("""\\**굵게**""").transformed.text
        assertEquals("""\굵게""", even.text)
        assertTrue(even.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        val odd = parser.parse("""\**리터럴\**""").transformed.text
        assertEquals("**리터럴**", odd.text)
        assertTrue(odd.spanStyles.isEmpty())

        listOf(
            """**a\** b**""" to "a** b",
            """~~a\~~ b~~""" to "a~~ b",
            """*a\*b*""" to "a*b",
            """_a\_b_""" to "a_b",
            """***a\*** b***""" to "a*** b",
            """**_a\_** b_**""" to "a_** b",
            """<u>a\</u>b</u>""" to "a</u>b",
            """<mark>a\</mark>b</mark>""" to "a</mark>b",
        ).forEach { (raw, expected) ->
            assertEquals(raw, expected, readOnlyParser().parse(raw).transformed.text.text)
        }
    }

    @Test
    fun `공백 인접 복합 마커는 다른 서식으로 재해석하지 않는다`() {
        listOf("*** ***", "*** 강조 ***", "**_ _**", "**_ 강조 _**").forEach { raw ->
            val text = editorParser().parse(raw).transformed.text
            assertEquals(raw, text.text)
            assertTrue(raw, text.spanStyles.isEmpty())
        }
    }

    private val markerColor = Color.Gray
    private val linkColor = Color.Blue

    private fun editorParser() = MarkdownVisualTransformation(
        markerColor = markerColor,
        linkColor = linkColor,
        isReadOnly = false,
    )

    private fun readOnlyParser(openedUrls: MutableList<String> = mutableListOf()) =
        MarkdownVisualTransformation(
            markerColor = markerColor,
            linkColor = linkColor,
            isReadOnly = true,
            onOpenUrl = { openedUrls += it },
        )

    @Test
    fun `형광펜 팔레트는 iOS 기준 5색과 opacity 0_35로 직렬화된다`() {
        assertEquals(
            listOf(
                MarkdownHighlightColor.PURPLE,
                MarkdownHighlightColor.PINK,
                MarkdownHighlightColor.ORANGE,
                MarkdownHighlightColor.MINT,
                MarkdownHighlightColor.BLUE,
            ),
            MarkdownHighlightColor.entries,
        )
        assertEquals("0.686,0.322,0.871,0.350", MarkdownHighlightColor.PURPLE.markColorCode)
        assertEquals("1.000,0.176,0.333,0.350", MarkdownHighlightColor.PINK.markColorCode)
        assertEquals("1.000,0.584,0.000,0.350", MarkdownHighlightColor.ORANGE.markColorCode)
        assertEquals("0.000,0.780,0.745,0.350", MarkdownHighlightColor.MINT.markColorCode)
        assertEquals("0.000,0.478,1.000,0.350", MarkdownHighlightColor.BLUE.markColorCode)
    }

    @Test
    fun `형광펜 읽기 파서는 기존 7색 RGBA와 fallback을 그대로 유지한다`() {
        val yellow = parseMarkColor("1.000,0.800,0.000,0.400")
        assertEquals(1.0f, yellow.red, 0.001f)
        assertEquals(0.8f, yellow.green, 0.001f)
        assertEquals(0.0f, yellow.blue, 0.001f)
        assertEquals(0.4f, yellow.alpha, 0.001f)

        val fallback = parseMarkColor(null)
        assertEquals(1.0f, fallback.red, 0.001f)
        assertEquals(1.0f, fallback.green, 0.001f)
        assertEquals(0.0f, fallback.blue, 0.001f)
        assertEquals(0.4f, fallback.alpha, 0.001f)
    }

    @Test
    fun `블록 8종 스타일과 H3 SemiBold 및 연속 인용구 병합을 검증한다`() {
        val raw = listOf(
            "# 제목",
            "## 머리말",
            "### 부머리말",
            "> 인용1",
            "> 인용2",
            "- 글머리",
            "– 대시",
            "1. 번호",
            "일반 본문",
        ).joinToString("\n")

        val rendered = readOnlyParser().parse(raw)
        val text = rendered.transformed.text

        assertEquals(
            listOf("제목", "머리말", "부머리말", "인용1", "인용2", "• 글머리", "– 대시", "1. 번호", "일반 본문")
                .joinToString("\n"),
            text.text,
        )
        assertTrue(text.spanStyles.any { it.item.fontSize == 28.sp && it.item.fontWeight == FontWeight.Bold })
        assertTrue(text.spanStyles.any { it.item.fontSize == 22.sp && it.item.fontWeight == FontWeight.Bold })
        assertTrue(text.spanStyles.any { it.item.fontSize == 17.sp && it.item.fontWeight == FontWeight.SemiBold })
        assertEquals(1, rendered.quoteBlocks.size)
    }

    @Test
    fun `이스케이프된 마커는 서식으로 해석되지 않고 15자 앞 백슬래시만 숨긴다`() {
        val raw = """\# 공지 1\. 안내 \*별표\* \(필수\) 10:00\~12:00 C:\Users"""
        val rendered = readOnlyParser().parse(raw)
        val text = rendered.transformed.text

        assertEquals("""# 공지 1. 안내 *별표* (필수) 10:00~12:00 C:\Users""", text.text)
        assertFalse(text.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
        assertFalse(text.spanStyles.any { it.item.fontSize == 28.sp })
    }

    @Test
    fun `코드 스팬 내부는 마크다운을 무시하고 모든 백슬래시 이스케이프를 해제한다`() {
        val raw = """`\*notItalic\* \`tick\` \a`"""
        val rendered = readOnlyParser().parse(raw)
        val text = rendered.transformed.text

        assertEquals("""*notItalic* `tick` a""", text.text)
        assertTrue(text.spanStyles.any { it.item.fontFamily == FontFamily.Monospace })
        assertFalse(text.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
    }

    @Test
    fun `끝 공백이 있는 굵게와 취소선은 편집 중에도 표시하고 빈 레거시 마커는 읽기에서 구제한다`() {
        val raw = "**일시: ** 및 ~~취소 ~~ 그리고 ** ** 와 2 * 3"

        val editorText = editorParser().parse(raw).transformed.text
        assertEquals("일시:  및 취소  그리고 ** ** 와 2 * 3", editorText.text)
        assertTrue(editorText.spanStyles.any { it.item.fontWeight == FontWeight.Bold })

        val readOnlyText = readOnlyParser().parse(raw).transformed.text
        assertEquals("일시:  및 취소  그리고   와 2 * 3", readOnlyText.text)
        assertTrue(readOnlyText.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        assertTrue(readOnlyText.spanStyles.any { it.item.textDecoration == TextDecoration.LineThrough })
    }

    @Test
    fun `읽기 전용 모드에서 허용 스킴 링크만 클릭 가능하고 비허용 스킴은 라벨만 표시한다`() {
        val opened = mutableListOf<String>()
        val raw = """[**UMC**](https://umc.example.com/a(1\)) [메일](mailto:test@umc.dev) [위험](javascript:alert(1\))"""
        val rendered = readOnlyParser(opened).parse(raw)
        val text = rendered.transformed.text

        assertEquals("UMC 메일 위험", text.text)
        val links = text.getLinkAnnotations(0, text.length)
        assertEquals(2, links.size)
        assertEquals("https://umc.example.com/a(1)", (links[0].item as LinkAnnotation.Clickable).tag)
        assertEquals("mailto:test@umc.dev", (links[1].item as LinkAnnotation.Clickable).tag)
        assertTrue(text.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
    }

    @Test
    fun `링크 검사와 클릭 주소는 앞뒤 공백을 제거한 동일 URL을 사용한다`() {
        val text = readOnlyParser().parse("[링크](  HTTPS://umc.dev/path  )").transformed.text
        assertEquals("링크", text.text)
        val link = text.getLinkAnnotations(0, text.length).single().item as LinkAnnotation.Clickable
        assertEquals("https://umc.dev/path", link.tag)
        // URL 구간은 닫는 괄호와 백슬래시만 해제한다. 일반 텍스트의 15자 규칙과 구분한다.
        assertEquals("""https://a.dev/\(x)\tail""", unescapeLinkUrl("""https://a.dev/\(x\)\\tail"""))
    }

    @Test
    fun `자동 링크는 일반 텍스트 이스케이프를 표시와 클릭 주소에서 해제한다`() {
        val raw = """안내 HTTPS://a.dev/a\(1\)\_b\. 끝"""
        val text = readOnlyParser().parse(raw).transformed.text
        assertEquals("안내 HTTPS://a.dev/a(1)_b. 끝", text.text)
        val link = text.getLinkAnnotations(0, text.length).single()
        assertEquals("https://a.dev/a(1)_b", (link.item as LinkAnnotation.Clickable).tag)
        assertEquals("HTTPS://a.dev/a(1)_b", text.text.substring(link.start, link.end))
    }

    @Test
    fun `자동 링크 내부 밑줄은 서식으로 소비하지 않는다`() {
        val raw = "https://a.dev/a_b_c **강조**"
        val text = readOnlyParser().parse(raw).transformed.text
        assertEquals("https://a.dev/a_b_c 강조", text.text)
        assertEquals("https://a.dev/a_b_c", (text.getLinkAnnotations(0, text.length).single().item as LinkAnnotation.Clickable).tag)
        assertFalse(text.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
    }

    @Test
    fun `읽기 전용 모드에서 코드와 링크 밖의 Plain URL을 자동 링크화한다`() {
        val raw = "안내 https://umc.makeus.in/notice(1). 코드 `https://ignored.dev` 끝"
        val rendered = readOnlyParser().parse(raw)
        val text = rendered.transformed.text

        assertEquals("안내 https://umc.makeus.in/notice(1). 코드 https://ignored.dev 끝", text.text)
        val links = text.getLinkAnnotations(0, text.length)
        assertEquals(1, links.size)
        assertEquals("https://umc.makeus.in/notice(1)", (links[0].item as LinkAnnotation.Clickable).tag)
    }

    @Test
    fun `빈 줄 1대1 보존과 CRLF 개행 정규화 및 OffsetMapping 안전성을 검증한다`() {
        val raw = "첫줄\r\n\r\n\r\n둘째줄"
        val readOnlyText = readOnlyParser().parse(raw).transformed.text
        assertEquals("첫줄\n\n\n둘째줄", readOnlyText.text)

        val editorTransformed = editorParser().parse(raw).transformed
        assertEquals("첫줄\n\n\n둘째줄", editorTransformed.text.text)
        for (i in 0..raw.length) {
            val mapped = editorTransformed.offsetMapping.originalToTransformed(i)
            assertTrue(mapped in 0..editorTransformed.text.length)
        }
        for (i in 0..editorTransformed.text.length) {
            val mapped = editorTransformed.offsetMapping.transformedToOriginal(i)
            assertTrue(mapped in 0..raw.length)
        }
    }

    @Test
    fun `굵게와 별표 기울임이 같은 경계에서 열리거나 닫히는 중첩을 올바르게 파싱한다`() {
        val trailing = readOnlyParser().parse("**가 *나***").transformed.text
        assertEquals("가 나", trailing.text)
        assertTrue(trailing.spanStyles.any { it.item.fontWeight == FontWeight.Bold && it.start == 0 && it.end == 3 })
        assertTrue(trailing.spanStyles.any { it.item.fontStyle == FontStyle.Italic && it.start == 2 && it.end == 3 })

        val leading = readOnlyParser().parse("***가* 나**").transformed.text
        assertEquals("가 나", leading.text)
        assertTrue(leading.spanStyles.any { it.item.fontWeight == FontWeight.Bold && it.start == 0 && it.end == 3 })
        assertTrue(leading.spanStyles.any { it.item.fontStyle == FontStyle.Italic && it.start == 0 && it.end == 1 })

        // 짝이 맞지 않는 별표 꼬리는 앞부분만 닫아 `*`를 남기지 않는다.
        listOf(
            "**가***" to "**가***",
            "**_가_***" to "**가***",
            "***가****" to "***가****",
        ).forEach { (raw, expectedText) ->
            val mismatched = readOnlyParser().parse(raw).transformed.text
            assertEquals(raw, expectedText, mismatched.text)
            assertFalse(raw, mismatched.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        }
    }

    @Test
    fun `닫히지 않은 다중 마커가 섞인 긴 줄에서도 지수 백트래킹 없이 빠르게 완료한다`() {
        val unclosed = List(10) { "*a _b ***c " }.joinToString("")
        val mixedEditorUnclosed = List(10) { "*a **b ~~c _d ***e " }.joinToString("")
        val startNanos = System.nanoTime()
        val editorText = editorParser().parse(unclosed).transformed.text
        val readOnlyText = readOnlyParser().parse(unclosed).transformed.text
        val mixedEditorText = editorParser().parse(mixedEditorUnclosed).transformed.text
        val elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000L

        assertEquals(unclosed, editorText.text)
        assertEquals(unclosed, readOnlyText.text)
        assertEquals(mixedEditorUnclosed, mixedEditorText.text)
        assertTrue("파싱이 지연됨: ${elapsedMillis}ms", elapsedMillis < 1_000L)
    }
    @Test
    fun `앞선 식별자 마커는 URL 경로에서 닫히지 않고 편집에서도 URL 문자를 보존한다`() {
        val raw = "문의(@umc_official) 신청: https://umc.dev/apply_form"
        val read = readOnlyParser().parse(raw).transformed.text
        val edit = MarkdownVisualTransformation(Color.Unspecified, Color.Unspecified).parse(raw).transformed.text
        assertEquals(raw, read.text)
        assertEquals(raw, edit.text)
        assertEquals("https://umc.dev/apply_form", (read.getLinkAnnotations(0, read.length).single().item as LinkAnnotation.Clickable).tag)
        assertFalse(read.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
        val bare = "https://a.dev/a__b_c"
        assertEquals(bare, MarkdownVisualTransformation(Color.Unspecified, Color.Unspecified).parse(bare).transformed.text.text)
    }

    @Test
    fun `URL 전체를 감싼 정상 강조는 경로 마커와 구분한다`() {
        listOf("_https://a.dev/a_b_c_" to "https://a.dev/a_b_c",
            "**https://a.dev/a__b**" to "https://a.dev/a__b").forEach { (raw, expected) ->
            val read = readOnlyParser().parse(raw).transformed.text
            assertEquals(raw, expected, read.text)
            assertEquals(expected, (read.getLinkAnnotations(0, read.length).single().item as LinkAnnotation.Clickable).tag)
            assertEquals(raw, MarkdownEditActions.sanitizeForSubmit(raw))
        }
    }

}
