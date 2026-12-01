package com.umc.presentation.notice.write

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** 고정 시드와 원문·커서·연산을 실패 메시지에 남겨 생성 사례를 그대로 재현한다. */
class MarkdownInvariantTest {
    private val editor = MarkdownVisualTransformation(Color.Gray, Color.Blue)
    private val reader = MarkdownVisualTransformation(Color.Gray, Color.Blue, isReadOnly = true)

    @Test
    fun `개행 ZWS 공백 서식이 섞여도 저장은 멱등이고 본문 의미를 보존한다`() {
        val random = Random(40401)
        val fragments = listOf("가", " ", "\r", "\n", "\r\n", "\u200B", "**", "_", "~~", "\\",
            "<u>", "</u>", "<mark>", "</mark>", "[ ](https://a.dev)", "`", "1. ", "- ")
        repeat(5_000) { case ->
            val raw = buildString { repeat(random.nextInt(1, 35)) { append(fragments.random(random)) } }
            val message = "seed=40401 case=$case raw=${raw.escape()}"
            val saved = MarkdownEditActions.sanitizeForSubmit(raw)
            val normalized = raw.replace("\r\n", "\n").replace('\r', '\n').replace("\u200B", "")
            assertEquals(message, editor.parse(normalized).transformed.text.text, editor.parse(saved).transformed.text.text)
            assertEquals(message, saved, MarkdownEditActions.sanitizeForSubmit(saved))
        }
    }

    @Test
    fun `생성한 완성 문서의 본문 서식 링크는 편집과 저장 후 상세에서 같다`() {
        val random = Random(40402)
        repeat(300) { case ->
            val pieces = List(random.nextInt(1, 7)) { piece(random) }
            val separator = if (random.nextBoolean()) " " else "\n"
            val raw = pieces.joinToString(separator) { it.raw }
            val edit = editor.parse(raw).transformed
            val read = reader.parse(MarkdownEditActions.sanitizeForSubmit(raw)).transformed
            assertEquals("case=$case raw=$raw", pieces.joinToString(separator) { it.body }, read.text.text)
            var base = 0
            pieces.forEach { piece ->
                piece.body.indices.forEach { index ->
                    val original = base + piece.bodyStart + index
                    val a = edit.offsetMapping.originalToTransformed(original)
                    val b = read.offsetMapping.originalToTransformed(original)
                    val message = "seed=40402 case=$case raw=$raw original=$original"
                    assertEquals(message, piece.body[index], edit.text[a])
                    assertEquals(message, edit.text[a], read.text[b])
                    assertEquals(message, styleAt(edit.text, a), styleAt(read.text, b))
                    val links = read.text.getLinkAnnotations(b, b + 1).map { (it.item as LinkAnnotation.Clickable).tag }
                    assertEquals(message, listOfNotNull(piece.url), links)
                }
                base += piece.raw.length + 1
            }
        }
    }

    @Test
    fun `표시 본문의 모든 커서에서 한 글자 입력 삭제 Enter는 주변 문자를 보존한다`() {
        val random = Random(40403)
        val documents = List(80) { piece(random, links = false).raw } +
            List(40) { literalDocument(random) }
        documents.forEachIndexed { case, raw ->
            val shown = editor.parse(raw).transformed
            val body = shown.text.text
            for (cursor in 0..body.length) {
                val original = shown.offsetMapping.transformedToOriginal(cursor)
                val before = TextFieldValue(raw, TextRange(original))
                for (typed in listOf("차", "\n")) {
                    val incoming = TextFieldValue(raw.replaceRange(original, original, typed), TextRange(original + 1))
                    val result = MarkdownEditActions.processContentChange(before, incoming)
                    val expected = body.replaceRange(cursor, cursor, typed)
                    assertEdit(case, raw, cursor, "insert=${typed.escape()}", expected, cursor + 1, result)
                }
                if (cursor > 0) {
                    val incoming = TextFieldValue(raw.removeRange(original - 1, original), TextRange(original - 1))
                    val result = MarkdownEditActions.processContentChange(before, incoming)
                    assertEdit(case, raw, cursor, "backspace", body.removeRange(cursor - 1, cursor), cursor - 1, result)
                }
            }
        }
    }

    @Test
    fun `생성한 목록의 각 본문 커서에서 Enter는 접두어와 후속 번호를 보존한다`() {
        val random = Random(40404)
        repeat(80) { case ->
            val body = word(random)
            val number = random.nextInt(1, 50)
            val prefix = listOf("- ", "– ", "$number. ").random(random)
            val next = if (prefix.first().isDigit()) "${number + 1}. " else prefix
            val raw = prefix + body
            for (cursor in body.indices) {
                val original = prefix.length + cursor + 1
                val before = TextFieldValue(raw, TextRange(original))
                val incoming = TextFieldValue(raw.replaceRange(original, original, "\n"), TextRange(original + 1))
                val result = MarkdownEditActions.processContentChange(before, incoming)
                assertEquals("seed=40404 case=$case raw=$raw cursor=$original",
                    prefix + body.take(cursor + 1) + "\n" + next + body.drop(cursor + 1), result.text)
            }
        }
    }

    @Test
    fun `미완성 문서의 모든 원문 커서에서 편집한 좌표는 범위 안에서 단조 증가한다`() {
        val random = Random(40405)
        val fragments = listOf("가", " ", "\n", "*", "**", "_", "~~", "\\", "<u>", "</u>",
            "<mark>", "</mark>", "[", "](https://a.dev)", "`", "- ", "1. ")
        repeat(60) { case ->
            val raw = buildString { repeat(random.nextInt(1, 12)) { append(fragments.random(random)) } }
            for (cursor in 0..raw.length) {
                val before = TextFieldValue(raw, TextRange(cursor))
                val edits = mutableListOf<TextFieldValue>()
                for (character in listOf("차", " ", "*", "\n")) {
                    edits += TextFieldValue(raw.replaceRange(cursor, cursor, character), TextRange(cursor + 1))
                }
                if (cursor > 0) edits += TextFieldValue(raw.removeRange(cursor - 1, cursor), TextRange(cursor - 1))
                edits.forEach { incoming ->
                    val result = MarkdownEditActions.processContentChange(before, incoming)
                    val message = "seed=40405 case=$case raw=${raw.escape()} cursor=$cursor incoming=${incoming.text.escape()}"
                    assertTrue(message, result.selection.min in 0..result.text.length)
                    val rendered = editor.parse(result.text).transformed
                    val toVisible = (0..result.text.length).map { rendered.offsetMapping.originalToTransformed(it) }
                    val toOriginal = (0..rendered.text.length).map { rendered.offsetMapping.transformedToOriginal(it) }
                    assertTrue(message, toVisible.all { it in 0..rendered.text.length })
                    assertTrue(message, toOriginal.all { it in 0..result.text.length })
                    assertTrue(message, toVisible.zipWithNext().all { (a, b) -> a <= b })
                    assertTrue(message, toOriginal.zipWithNext().all { (a, b) -> a <= b })
                    toOriginal.forEachIndexed { visible, original ->
                        assertEquals(message, visible, rendered.offsetMapping.originalToTransformed(original))
                    }
                }
            }
        }
    }

    private fun assertEdit(case: Int, raw: String, cursor: Int, operation: String,
        expected: String, expectedCursor: Int, result: TextFieldValue) {
        val message = "seed=40403 case=$case raw=${raw.escape()} cursor=$cursor $operation result=${result.text.escape()}"
        val rendered = editor.parse(result.text).transformed
        assertEquals(message, expected, rendered.text.text)
        assertTrue(message, result.selection.min in 0..result.text.length)
        assertEquals(message, expectedCursor, rendered.offsetMapping.originalToTransformed(result.selection.min))
        assertEquals(message, result.text, MarkdownEditActions.sanitizeForSubmit(result.text))
    }

    private fun styleAt(text: AnnotatedString, at: Int): List<Any?> {
        val style = text.spanStyles.filter { at in it.start until it.end }
            .fold(SpanStyle()) { accumulated, range -> accumulated.merge(range.item) }
        return listOf(style.fontWeight, style.fontStyle, style.textDecoration, style.background, style.fontFamily)
    }

    private data class Piece(val raw: String, val body: String, val bodyStart: Int, val url: String? = null)

    private fun piece(random: Random, links: Boolean = true): Piece {
        val body = if (random.nextBoolean()) word(random) else word(random) + " " + word(random)
        val wrappers = listOf("" to "", "**" to "**", "_" to "_", "~~" to "~~",
            "<u>" to "</u>", "<mark>" to "</mark>", "`" to "`", "**_" to "_**")
        val (open, close) = wrappers.random(random)
        if (links && random.nextInt(6) == 0) {
            val url = listOf("https://a.dev/path${random.nextInt(100)}", "mailto:team@umc.dev", "tel:01012345678").random(random)
            return Piece("[$open$body$close]($url)", body, 1 + open.length, url)
        }
        return Piece(open + body + close, body, open.length)
    }

    private fun word(random: Random): String = buildString {
        repeat(random.nextInt(2, 10)) { append("가나다abc".random(random)) }
    }

    private fun literalDocument(random: Random): String =
        word(random) + "\n" + listOf("\\- 항목", "1\\. 항목", "가\\*나", "가\\_나", "가\\~나").random(random)

    private fun String.escape(): String = replace("\\", "\\\\").replace("\r", "\\r").replace("\n", "\\n")
}
