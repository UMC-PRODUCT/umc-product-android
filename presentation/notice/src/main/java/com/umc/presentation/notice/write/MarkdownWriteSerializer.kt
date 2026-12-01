package com.umc.presentation.notice.write

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/** 문서 문자열의 좌표를 유지하는, 편집기가 실제로 적용한 서식 구간. */
data class MarkdownManagedRun(val start: Int, val end: Int, val styles: Set<MarkdownStyle>)

internal data class MarkdownSerialized(
    val text: String,
    val offsets: IntArray,
    val endOffsets: IntArray = offsets,
) {
    fun map(offset: Int): Int = offsets[offset.coerceIn(offsets.indices)]
    fun mapEnd(offset: Int): Int = endOffsets[offset.coerceIn(endOffsets.indices)]
    fun value(original: TextFieldValue): TextFieldValue {
        val sel = original.selection
        if (sel.collapsed) return TextFieldValue(text, TextRange(map(sel.start)))
        val min = map(sel.min)
        val max = mapEnd(sel.max).coerceAtLeast(min)
        return TextFieldValue(text, if (sel.start <= sel.end) TextRange(min, max) else TextRange(max, min))
    }
}

/** 사용자 리터럴을 추측해서 지우지 않고 인식된 서식과 명시적 관리 구간만 직렬화한다. */
internal object MarkdownWriteSerializer {
    private data class Wrapper(val kind: InlineTokenKind, val open: String, val close: String)
    private data class Piece(val start: Int, val end: Int, val text: String, val wrappers: List<Wrapper>)

    fun mask(raw: String, runs: List<MarkdownManagedRun>): String {
        if (runs.isEmpty()) return raw
        val chars = raw.toCharArray()
        runs.forEach { run ->
            for (i in run.start.coerceAtLeast(0) until run.end.coerceAtMost(chars.size)) {
                if (!chars[i].isWhitespace()) chars[i] = 'x'
            }
        }
        return chars.concatToString()
    }

    fun serialize(raw: String, runs: List<MarkdownManagedRun> = emptyList()): MarkdownSerialized {
        if (runs.isEmpty()) {
            val cleaned = cleanWhitespaceTokens(raw)
            // 미완성·교차 마커의 해석이 달라지는 정리는 보류하고 원문을 보존한다.
            if (cleaned.text != raw && MarkdownParser.plainText(raw, normalizeLegacy = false) !=
                MarkdownParser.plainText(cleaned.text, normalizeLegacy = false)) {
                return MarkdownSerialized(raw, IntArray(raw.length + 1) { it })
            }
            return cleaned
        }
        val masked = mask(raw, runs)
        val pieces = mutableListOf<Piece>()
        fun leaf(start: Int, end: Int, inherited: List<Wrapper>) {
            var at = start
            while (at < end) {
                val managed = runs.lastOrNull { at in it.start until it.end }
                val inCode = inherited.any { it.kind == InlineTokenKind.CODE }
                val nextIsManaged = at + 1 < end && runs.any { at + 1 in it.start until it.end }
                val isEscapedPair = raw[at] == '\\' && at + 1 < end &&
                    (if (inCode) raw[at + 1] == '\\' || raw[at + 1] == '`' else raw[at + 1] in MARKDOWN_ESCAPABLE_CHARS)
                val next = if (managed == null && !nextIsManaged && isEscapedPair) at + 2 else at + 1
                var wrappers = inherited
                var text = raw.substring(at, next)
                if (managed != null) {
                    val styles = managed.styles
                    val inheritedSpecial = inherited.filter { it.kind == InlineTokenKind.LINK || it.kind == InlineTokenKind.HIGHLIGHT }
                    wrappers = if (MarkdownStyle.CODE in styles || inCode) {
                        inherited.filter { it.kind == InlineTokenKind.LINK } + Wrapper(InlineTokenKind.CODE, "`", "`")
                    } else buildList {
                        addAll(inheritedSpecial)
                        if (MarkdownStyle.STRIKETHROUGH in styles) add(Wrapper(InlineTokenKind.STRIKETHROUGH, "~~", "~~"))
                        if (MarkdownStyle.UNDERLINE in styles) add(Wrapper(InlineTokenKind.UNDERLINE, "<u>", "</u>"))
                        if (MarkdownStyle.BOLD in styles) add(Wrapper(InlineTokenKind.BOLD, "**", "**"))
                        if (MarkdownStyle.ITALIC in styles) {
                            val marker = if (MarkdownStyle.BOLD in styles) "_" else "*"
                            add(Wrapper(if (marker == "_") InlineTokenKind.ITALIC_UNDERSCORE else InlineTokenKind.ITALIC_ASTERISK, marker, marker))
                        }
                    }
                    val code = wrappers.any { it.kind == InlineTokenKind.CODE }
                    text = buildString {
                        raw.substring(at, next).forEach { char ->
                            if (if (code) char == '\\' || char == '`' else char in MARKDOWN_ESCAPABLE_CHARS) append('\\')
                            append(char)
                        }
                    }
                }
                // 공백은 둘레 서식의 양끝에 있을 때만 아래에서 바깥으로 분리한다.
                pieces += Piece(at, next, text, wrappers.sortedBy { it.kind.wrapOrder })
                at = next
            }
        }
        fun collect(start: Int, end: Int, tokens: List<InlineToken>, wrappers: List<Wrapper>) {
            var cursor = start
            tokens.forEach { token ->
                leaf(cursor, token.start, wrappers)
                val wrapper = Wrapper(token.kind, raw.substring(token.start, token.innerStart), raw.substring(token.innerEnd, token.end))
                val mixed = token.kind == InlineTokenKind.BOLD_ITALIC_MIXED || token.kind == InlineTokenKind.BOLD_ITALIC_TRIPLE
                if (token.kind == InlineTokenKind.CODE) leaf(token.innerStart, token.innerEnd, wrappers.filter { it.kind == InlineTokenKind.LINK } + wrapper)
                else collect(token.innerStart, token.innerEnd, token.children, wrappers + if (mixed) listOf(
                    Wrapper(InlineTokenKind.BOLD, "**", "**"), Wrapper(InlineTokenKind.ITALIC_UNDERSCORE, "_", "_"),
                ) else listOf(wrapper))
                cursor = token.end
            }
            leaf(cursor, end, wrappers)
        }
        var lineStart = 0
        while (lineStart <= raw.length) {
            val lineEnd = raw.indexOf('\n', lineStart).let { if (it < 0) raw.length else it }
            val prefix = markdownBlockPrefix(masked.substring(lineStart, lineEnd)).length
            leaf(lineStart, lineStart + prefix, emptyList())
            collect(lineStart + prefix, lineEnd, MarkdownParser.parseInline(masked, lineStart + prefix, lineEnd), emptyList())
            if (lineEnd == raw.length) break
            pieces += Piece(lineEnd, lineEnd + 1, "\n", emptyList())
            lineStart = lineEnd + 1
        }
        fun contentOnSide(reverse: Boolean): Array<BooleanArray> {
            val result = Array(pieces.size) { BooleanArray(pieces[it].wrappers.size) }
            var previous = emptyList<Wrapper>()
            var seen = BooleanArray(0)
            val indices = if (reverse) pieces.indices.reversed() else pieces.indices.toList()
            for (index in indices) {
                val piece = pieces[index]
                var common = 0
                while (common < minOf(previous.size, piece.wrappers.size) && previous[common] == piece.wrappers[common]) common++
                seen = BooleanArray(piece.wrappers.size) { it < common && seen[it] }
                result[index] = seen.copyOf()
                if (piece.text.isNotBlank()) seen.fill(true)
                previous = piece.wrappers
            }
            return result
        }
        val beforeContent = contentOnSide(reverse = false)
        val afterContent = contentOnSide(reverse = true)
        val adjusted = pieces.mapIndexed { index, piece ->
            if (!piece.text.all { it == ' ' || it == '\t' }) piece else {
                var ancestorsKept = true
                val kept = piece.wrappers.filterIndexed { depth, wrapper ->
                    val internal = beforeContent[index][depth] && afterContent[index][depth]
                    ancestorsKept = ancestorsKept && (wrapper.kind == InlineTokenKind.CODE || wrapper.kind == InlineTokenKind.LINK || internal)
                    ancestorsKept
                }
                piece.copy(wrappers = kept)
            }
        }
        // *기울임*과 **굵게**의 인접 경계만 허용되는 _ 표기로 구분한다.
        val alternateItalic = BooleanArray(adjusted.size)
        var index = 0
        while (index < adjusted.size) {
            val wrapper = adjusted[index].wrappers.firstOrNull { it.kind == InlineTokenKind.ITALIC_ASTERISK && it.open == "*" }
            if (wrapper == null) { index++; continue }
            val start = index
            while (index + 1 < adjusted.size && wrapper in adjusted[index + 1].wrappers) index++
            val neighbours = listOfNotNull(adjusted.getOrNull(start - 1), adjusted.getOrNull(index + 1))
            if (neighbours.any { it.wrappers.any { other -> other.open.startsWith("**") } }) {
                for (at in start..index) alternateItalic[at] = true
            }
            index++
        }
        val canonical = adjusted.mapIndexed { at, piece ->
            val converted = alternateItalic[at] && piece.wrappers.any { it.kind == InlineTokenKind.ITALIC_ASTERISK && it.open == "*" }
            // 별표 기울임을 밑줄 기울임으로 바꿀 때 본문의 미이스케이프 밑줄이 닫는 마커가 되지 않게 보호한다.
            val text = if (converted && piece.text == "_") "\\_" else piece.text
            piece.copy(
                text = text,
                wrappers = piece.wrappers.map { wrapper ->
                    if (alternateItalic[at] && wrapper.kind == InlineTokenKind.ITALIC_ASTERISK && wrapper.open == "*") {
                        wrapper.copy(open = "_", close = "_")
                    } else wrapper
                },
            )
        }
        val protected = canonical.toMutableList()
        index = 0
        while (index < canonical.size) {
            val piece = canonical[index]
            val marker = piece.text.singleOrNull()
            if (piece.wrappers.isNotEmpty() || marker !in listOf('*', '_', '~')) { index++; continue }
            val start = index
            while (index + 1 < canonical.size && canonical[index + 1].wrappers.isEmpty() && canonical[index + 1].text == piece.text) index++
            val before = canonical.getOrNull(start - 1)?.wrappers?.lastOrNull()?.close?.lastOrNull()
            val after = canonical.getOrNull(index + 1)?.wrappers?.firstOrNull()?.open?.firstOrNull()
            if (before == marker || after == marker) {
                for (at in start..index) protected[at] = canonical[at].copy(text = "\\" + canonical[at].text)
            }
            index++
        }
        val output = StringBuilder()
        val offsets = IntArray(raw.length + 1) { -1 }
        val endOffsets = IntArray(raw.length + 1) { -1 }
        endOffsets[0] = 0
        var active = emptyList<Wrapper>()
        protected.forEach { piece ->
            var common = 0
            while (common < minOf(active.size, piece.wrappers.size) && active[common] == piece.wrappers[common]) common++
            active.drop(common).asReversed().forEach { appendMarkdownBoundary(output, it.close) }
            piece.wrappers.drop(common).forEach { appendMarkdownBoundary(output, it.open) }
            active = piece.wrappers
            offsets[piece.start] = output.length
            output.append(piece.text)
            for (i in piece.start + 1..piece.end) {
                offsets[i] = output.length
                endOffsets[i] = output.length
            }
        }
        active.asReversed().forEach { appendMarkdownBoundary(output, it.close) }
        offsets[raw.length] = output.length
        if (endOffsets[raw.length] < 0) endOffsets[raw.length] = output.length
        var previous = 0
        var previousEnd = 0
        offsets.indices.forEach { i ->
            if (offsets[i] < 0) offsets[i] = previous else previous = offsets[i]
            if (endOffsets[i] < 0) endOffsets[i] = previousEnd else previousEnd = endOffsets[i]
        }
        return MarkdownSerialized(output.toString(), offsets, endOffsets)
    }

    private fun cleanWhitespaceTokens(raw: String): MarkdownSerialized {
        val output = StringBuilder()
        val offsets = IntArray(raw.length + 1)
        fun copy(start: Int, end: Int) {
            for (i in start until end) { offsets[i] = output.length; output.append(raw[i]); offsets[i + 1] = output.length }
        }
        var cursor = 0
        for (token in MarkdownParser.parseInline(raw)) {
            copy(cursor, token.start)
            if (token.kind == InlineTokenKind.CODE || token.kind == InlineTokenKind.LINK) {
                copy(token.start, token.end)
            } else {
                val inner = cleanWhitespaceTokens(raw.substring(token.innerStart, token.innerEnd))
                val leading = inner.text.takeWhile { it == ' ' || it == '\t' }.length
                val trailing = inner.text.takeLastWhile { it == ' ' || it == '\t' }.length
                val blank = inner.text.isBlank()
                val base = output.length
                if (blank) {
                    for (i in token.start until token.innerStart) offsets[i] = base
                    output.append(inner.text)
                    for (i in token.innerStart..token.innerEnd) offsets[i] = base + inner.map(i - token.innerStart)
                    for (i in token.innerEnd..token.end) offsets[i] = output.length
                } else if (leading > 0 || trailing > 0) {
                    // 자식 서식 제거로 양끝 공백이 드러나도 부모 마커를 무효화하지 않는다.
                    val open = raw.substring(token.start, token.innerStart)
                    val close = raw.substring(token.innerEnd, token.end)
                    output.append(inner.text, 0, leading)
                    val openAt = output.length
                    appendMarkdownBoundary(output, open)
                    val addedOpen = output.length - openAt
                    output.append(inner.text, leading, inner.text.length - trailing)
                    val closeAt = output.length
                    appendMarkdownBoundary(output, close)
                    val addedClose = output.length - closeAt
                    output.append(inner.text, inner.text.length - trailing, inner.text.length)
                    for (i in token.start until token.innerStart) offsets[i] = base
                    for (i in token.innerStart..token.innerEnd) {
                        val at = inner.map(i - token.innerStart)
                        offsets[i] = base + at + (if (at > leading) addedOpen else 0) +
                            (if (at >= inner.text.length - trailing) addedClose else 0)
                    }
                    for (i in token.innerEnd..token.end) offsets[i] = output.length
                } else {
                    copy(token.start, token.innerStart)
                    val innerBase = output.length
                    output.append(inner.text)
                    for (i in token.innerStart..token.innerEnd) offsets[i] = innerBase + inner.map(i - token.innerStart)
                    copy(token.innerEnd, token.end)
                }
            }
            cursor = token.end
        }
        copy(cursor, raw.length)
        return MarkdownSerialized(output.toString(), offsets)
    }
}
