package com.umc.presentation.notice.write

/** 화면 표시와 편집이 공유하는 문법 분석. 스타일과 커서 상태를 생성하지 않는다. */
internal object MarkdownParser {
    fun parseInline(
        raw: String,
        start: Int = 0,
        end: Int = raw.length,
        includeEmptyPairs: Boolean = true,
        detectPlainUrls: Boolean = true,
        insideLink: Boolean = false,
    ): List<InlineToken> {
        val firstBreak = raw.indexOf('\n', start)
        if (firstBreak in start until end) {
            return buildList {
                var lineStart = start
                while (lineStart < end) {
                    val lineEnd = raw.indexOf('\n', lineStart).let { if (it < 0 || it > end) end else it }
                    addAll(parseInline(raw, lineStart, lineEnd, includeEmptyPairs, detectPlainUrls, insideLink))
                    lineStart = lineEnd + 1
                }
            }
        }
        val region = raw.substring(start, end)
        val failed = HashSet<Long>()
        val tokens = mutableListOf<InlineToken>()
        var cursor = 0
        while (cursor < region.length) {
            val local = findEarliestToken(region, cursor, detectPlainUrls && !insideLink, includeEmptyPairs, failed) ?: break
            val token = local.copy(start = start + local.start, end = start + local.end)
            val children = if (token.kind == InlineTokenKind.CODE || token.kind.isEmptyPair) {
                emptyList()
            } else {
                parseInline(
                    raw, token.innerStart, token.innerEnd, includeEmptyPairs, detectPlainUrls,
                    insideLink || token.kind == InlineTokenKind.LINK,
                )
            }
            tokens += token.copy(children = children)
            cursor = local.end
        }
        return tokens
    }

    /** 전체 토큰을 원문 순서로 조회한다. 코드와 URL 내부에는 자식 토큰을 만들지 않는다. */
    fun descendants(tokens: List<InlineToken>): Sequence<InlineToken> = sequence {
        for (token in tokens) {
            yield(token)
            yieldAll(descendants(token.children))
        }
    }

    /** 읽기 모드와 같은 문법으로 마커를 제거하되 스타일·링크·표시 좌표는 생성하지 않는다. */
    fun plainText(raw: String): String {
        val source = preprocessForReadOnly(raw)
        return source.split('\n').joinToString("\n") { line ->
            val block = MarkdownBlock.at(line)
            val body = line.substring(block?.prefix?.length ?: 0)
            (block?.replacement ?: "") + plainRegion(
                body, 0, body.length,
                parseInline(body, includeEmptyPairs = false, detectPlainUrls = true),
            )
        }
    }

    /** 실제 블록 접두어만 제외한다. 코드나 이스케이프로 쓴 목록 모양 리터럴은 본문이다. */
    fun hasMeaningfulBody(sanitized: String): Boolean = preprocessForReadOnly(sanitized).lineSequence().any { line ->
        val body = line.substring(markdownBlockPrefix(line).length)
        hasInlineContent(body)
    }

    /** 블록으로 재해석하지 않고 인라인 본문이 실제 표시 문자를 가지는지 검사한다. */
    fun hasInlineContent(raw: String): Boolean =
        plainRegion(raw, 0, raw.length, parseInline(raw, includeEmptyPairs = false)).isNotBlank()

    private fun plainRegion(raw: String, start: Int, end: Int, tokens: List<InlineToken>): String = buildString {
        var cursor = start
        for (token in tokens) {
            append(unescapeMarkdownText(raw.substring(cursor, token.start)))
            if (token.kind == InlineTokenKind.CODE) {
                append(unescapeMarkdownText(raw.substring(token.innerStart, token.innerEnd), inCode = true))
            } else {
                append(plainRegion(raw, token.innerStart, token.innerEnd, token.children))
            }
            cursor = token.end
        }
        append(unescapeMarkdownText(raw.substring(cursor, end)))
    }

    /** 코드·URL·이스케이프를 보존하고 에디터가 숨긴 빈 서식과 고아 태그만 저장에서 걷어낸다. */
    fun removeEditorArtifacts(raw: String): String = raw.split('\n').joinToString("\n") { line ->
        val cleaned = cleanRegion(line, 0, line.length, parseInline(line))
        val escapeAt = newMarkdownBlockEscapeAt(line, cleaned)
        if (escapeAt == null) cleaned else cleaned.replaceRange(escapeAt, escapeAt, "\\")
    }

    private fun cleanRegion(raw: String, start: Int, end: Int, tokens: List<InlineToken>): String {
        val output = StringBuilder()
        var cursor = start
        var removed = false
        for (token in tokens) {
            val plain = removeOrphanTags(raw, cursor, token.start)
            if (removed) output.replace(0, output.length, joinCleanBoundary(output.toString(), plain)) else output.append(plain)
            removed = removed || raw.substring(cursor, token.start) != plain
            val part = when {
                token.kind == InlineTokenKind.CODE -> raw.substring(token.start, token.end)
                token.kind.isEmptyPair -> ""
                else -> {
                    val inner = cleanRegion(raw, token.innerStart, token.innerEnd, token.children)
                    if (inner.isBlank()) inner else wrapCleanToken(raw, token, inner)
                }
            }
            if (removed && part.isNotEmpty()) {
                output.replace(0, output.length, joinCleanBoundary(output.toString(), part))
            } else output.append(part)
            removed = part.isBlank()
            cursor = token.end
        }
        val tail = removeOrphanTags(raw, cursor, end)
        return if (removed) joinCleanBoundary(output.toString(), tail) else output.append(tail).toString()
    }

    private fun wrapCleanToken(raw: String, token: InlineToken, inner: String): String = buildString {
        // 빈 자식 제거로 드러난 공백이 대칭 마커를 무효화하지 않도록 바깥으로 옮긴다.
        val leading = if (token.kind.closingMarker != null) inner.takeWhile { it.isWhitespace() } else ""
        val trailing = if (token.kind.closingMarker != null) inner.takeLastWhile { it.isWhitespace() } else ""
        append(leading)
        appendMarkdownBoundary(this, raw.substring(token.start, token.innerStart))
        append(inner, leading.length, inner.length - trailing.length)
        appendMarkdownBoundary(this, raw.substring(token.innerEnd, token.end))
        append(trailing)
    }

    /** 제거된 아티팩트 양옆의 토큰만 살피며, 일반 본문은 다시 직렬화하지 않는다. */
    private fun joinCleanBoundary(left: String, right: String): String {
        val before = parseInline(left).lastOrNull()?.takeIf { it.end == left.length }
        val after = parseInline(right).firstOrNull()?.takeIf { it.start == 0 }
        if (before != null && after != null && before.kind != InlineTokenKind.CODE && after.kind != InlineTokenKind.CODE) {
            val open = left.substring(before.start, before.innerStart)
            val close = left.substring(before.innerEnd, before.end)
            val same = open == right.substring(0, after.innerStart) && close == right.substring(after.innerEnd, after.end)
            val bold = open.startsWith("**") && right.startsWith("**")
            if (same || bold) {
                fun inner(raw: String, token: InlineToken): String {
                    val body = raw.substring(token.innerStart, token.innerEnd)
                    return if (bold && !same && token.kind != InlineTokenKind.BOLD) "_${escapePlainUnderscores(body)}_" else body
                }
                val body = joinCleanBoundary(inner(left, before), inner(right, after))
                val merged = if (same) wrapCleanToken(left, before, body) else "**$body**"
                return left.substring(0, before.start) + merged + right.substring(after.end)
            }
            // 서로 다른 별표 서식이 맞닿을 때만 기울임 표기를 구분한다.
            if (close.endsWith('*') && right.startsWith('*')) {
                fun distinguish(raw: String, token: InlineToken): String = if (token.kind == InlineTokenKind.ITALIC_ASTERISK) {
                    raw.substring(0, token.start) + "_${escapePlainUnderscores(raw.substring(token.innerStart, token.innerEnd))}_" + raw.substring(token.end)
                } else raw
                return distinguish(left, before) + distinguish(right, after)
            }
        }
        fun escapeRun(text: String, from: Int, end: Int): String = buildString {
            text.forEachIndexed { index, char ->
                if (index in from until end && !isMarkdownEscaped(text, index)) append('\\')
                append(char)
            }
        }
        // 이미 존재하던 토큰 옆의 리터럴 마커는 그 토큰의 닫힘/열림과 합쳐지지 않게 한다.
        if (before?.kind?.closingMarker != null && after == null && right.firstOrNull() == left.lastOrNull()) {
            return left + escapeRun(right, 0, right.takeWhile { it == right.first() }.length)
        }
        if (after?.kind?.closingMarker != null && before == null && left.lastOrNull() == right.firstOrNull()) {
            val from = left.length - left.takeLastWhile { it == left.last() }.length
            return escapeRun(left, from, left.length) + right
        }
        val joined = left + right
        val created = parseInline(joined).firstOrNull { it.start < left.length && it.end > left.length }
        if (created != null) {
            // 제거 경계에서 리터럴이 새 토큰이 된 경우에만 여는 마커를 보호한다.
            val at = if (before != null || created.innerStart > left.length) left.length else created.start
            return joined.replaceRange(at, at, "\\")
        }
        val escape = if (after != null && isMarkdownEscaped(left, left.length)) "\\" else ""
        return left + escape + right
    }

    private fun escapePlainUnderscores(raw: String): String = buildString {
        val tokens = parseInline(raw)
        var tokenIndex = 0
        // 자식 토큰의 마커·코드·URL은 그대로 두고 현재 문맥의 평문만 escape한다.
        raw.forEachIndexed { index, char ->
            while (tokenIndex < tokens.size && tokens[tokenIndex].end <= index) tokenIndex++
            val inToken = tokenIndex < tokens.size && index >= tokens[tokenIndex].start
            if (!inToken && char == '_' && !isMarkdownEscaped(raw, index)) append('\\')
            append(char)
        }
    }

    private fun removeOrphanTags(raw: String, start: Int, end: Int): String {
        var output = ""
        var cursor = start
        var removed = false
        MARKDOWN_TAG_MARKER.findAll(raw.substring(start, end)).forEach { match ->
            val at = start + match.range.first
            if (!isMarkdownEscaped(raw, at)) {
                val plain = raw.substring(cursor, at)
                output = if (removed) joinCleanBoundary(output, plain) else output + plain
                cursor = start + match.range.last + 1
                removed = true
            }
        }
        val tail = raw.substring(cursor, end)
        return if (removed) joinCleanBoundary(output, tail) else output + tail
    }

    /** 편집 모드에서 숨겨지는 escape인지 판별한다. 링크 URL의 escape는 화면에 남는다. */
    fun isHiddenEscapeAt(raw: String, at: Int): Boolean {
        if (raw.getOrNull(at) != '\\' || at + 1 >= raw.length || isMarkdownEscaped(raw, at)) return false
        val lineStart = raw.lastIndexOf('\n', at - 1) + 1
        val lineEnd = raw.indexOf('\n', at).let { if (it < 0) raw.length else it }
        val enclosing = descendants(parseInline(raw, lineStart, lineEnd)).filter { at in it.start until it.end }.toList()
        if (enclosing.any { it.kind == InlineTokenKind.CODE && at in it.innerStart until it.innerEnd - 1 }) return true
        if (enclosing.any { it.kind == InlineTokenKind.LINK && at >= it.innerEnd }) return false
        return raw[at + 1] in MARKDOWN_ESCAPABLE_CHARS
    }

    private fun findEarliestToken(
        region: String,
        from: Int,
        detectPlainUrls: Boolean = true,
        includeEmptyPairs: Boolean = true,
        failedTokens: MutableSet<Long> = HashSet(),
    ): InlineToken? {
        var best: InlineToken? = null
        var bestPriority = Int.MAX_VALUE
        // 이미 소비한 링크·코드의 URL은 제외하고, 일반 텍스트 구간에서 한 번만 검색한다.
        val plainUrls = if (detectPlainUrls) PLAIN_URL_REGEX.findAll(region, from).map { it.range }.toList() else emptyList()

        InlineTokenKind.entries.forEachIndexed { priority, kind ->
            if (!includeEmptyPairs && kind.isEmptyPair) return@forEachIndexed
            var token = kind.findToken(region, from, failedTokens) ?: return@forEachIndexed
            while (isInvalidMixedWhitespace(token, region) ||
                plainUrls.any { url ->
                    token.start in url || (token.kind != InlineTokenKind.CODE && token.kind != InlineTokenKind.LINK &&
                        token.innerEnd in url && token.end <= url.last)
                }
            ) {
                token = kind.findToken(region, token.start + 1, failedTokens) ?: return@forEachIndexed
            }
            val current = best
            if (current == null || token.start < current.start ||
                (token.start == current.start && priority < bestPriority)
            ) {
                best = token
                bestPriority = priority
            }
        }
        return best
    }

    private fun isInvalidMixedWhitespace(token: InlineToken, region: String): Boolean {
        if (token.kind != InlineTokenKind.BOLD) return false
        val inner = region.substring(token.start + token.openLength, token.end - token.closeLength)
        if (inner.length < 2 || !inner.startsWith('_') || !inner.endsWith('_')) return false
        val body = inner.substring(1, inner.length - 1)
        // 공백 때문에 무효인 **_ ... _**를 일반 굵게로 재해석하지 않는다.
        return body.isEmpty() || body.first().isWhitespace() || body.last().isWhitespace()
    }

}

/** 줄 단위 문법. 대시·번호 목록은 저장된 접두어를 그대로 표시한다. */
internal enum class MarkdownBlock(val prefix: String, val replacement: String? = null) {
    TITLE3("### "), TITLE2("## "), TITLE1("# "), QUOTE("> "), BULLET("- ", "• ");

    companion object {
        fun at(line: String): MarkdownBlock? = entries.firstOrNull { line.startsWith(it.prefix) }
    }
}

internal enum class InlineTokenKind(
    val regex: Regex,
    /** 본문에 해당하는 정규식 그룹 번호 (형광펜은 색상이 1번이라 2번이 본문) */
    val innerGroup: Int = 1,
    val isEmptyPair: Boolean = false,
    val closingMarker: String? = null,
) {
    EMPTY_UNDERLINE(Regex("""<u></u>"""), isEmptyPair = true),
    // 형광펜 안 글자를 모두 지운 경우. 마커가 길어 그대로 드러나면 가장 눈에 띈다
    EMPTY_HIGHLIGHT(Regex("""<mark(?:\s+color="[^"]*")?></mark>"""), isEmptyPair = true),
    // 밑줄 기울임 빈 쌍 (`_` + `_`)
    EMPTY_ITALIC_UNDERSCORE(Regex("""__"""), isEmptyPair = true),
    EMPTY_STRIKETHROUGH(Regex("""~~~~"""), isEmptyPair = true),
    // 굵게+기울임 빈 쌍(`***` + `***`). 굵게 빈 쌍보다 먼저 잡아야 뒤 두 개가 남지 않는다
    EMPTY_BOLD_ITALIC(Regex("""\*{6}"""), isEmptyPair = true),
    EMPTY_BOLD(Regex("""\*{4}"""), isEmptyPair = true),
    CODE(MARKDOWN_CODE_REGEX),
    LINK(MARKDOWN_LINK_REGEX),
    UNDERLINE(Regex("""<u>((?:\\.|[^\\\n])+?)</u>""")),
    STRIKETHROUGH(Regex("""~~"""), closingMarker = "~~"),
    HIGHLIGHT(Regex("""<mark(?:\s+color="([^"]*)")?>((?:\\.|[^\\\n])+?)</mark>"""), innerGroup = 2),
    BOLD_ITALIC_MIXED(Regex("""\*\*_"""), closingMarker = "_**"),
    BOLD_ITALIC_TRIPLE(Regex("""\*\*\*"""), closingMarker = "***"),
    BOLD(Regex("""\*\*"""), closingMarker = "**"),
    ITALIC_ASTERISK(Regex("""\*"""), closingMarker = "*"),
    ITALIC_UNDERSCORE(Regex("""_"""), closingMarker = "_");

    fun findToken(text: String, from: Int, failed: MutableSet<Long> = HashSet()): InlineToken? {
        var cursor = from
        while (cursor < text.length) {
            val match = regex.findUnescaped(text, cursor) ?: return null
            val token = tokenAt(text, match.range.first, failed)
            if (token != null) return token
            cursor = match.range.first + 1
        }
        return null
    }

    private fun tokenAt(text: String, at: Int, failed: MutableSet<Long>): InlineToken? {
        // 닫히지 않은 다중 마커 줄에서의 지수 백트래킹을 막기 위해 실패한 (종류, 위치)를 캐시한다.
        val cacheKey = (ordinal.toLong() shl 32) or (at.toLong() and 0xFFFF_FFFFL)
        if (cacheKey in failed) return null
        fun fail(): InlineToken? {
            failed += cacheKey
            return null
        }

        if (isMarkdownEscaped(text, at)) return fail()
        val match = regex.matchAt(text, at) ?: return fail()
        val close = closingMarker ?: return toToken(match) ?: fail()
        val open = match.value
        val innerStart = at + open.length
        if (innerStart >= text.length || text[innerStart].isWhitespace()) return fail()
        if (open.startsWith('*')) {
            if (at > 0 && text[at - 1] == '*' && !isMarkdownEscaped(text, at - 1)) return fail()
            if (text.getOrNull(innerStart) == '*') {
                // `***가* 나**`처럼 굵게 시작 직후 별표 기울임이 바로 열릴 때만 허용한다.
                val nestedItalicStart = this == BOLD &&
                    text.getOrNull(innerStart + 1)?.let { !it.isWhitespace() && it != '*' } == true
                if (!nestedItalicStart) return fail()
            }
        }
        if (this == ITALIC_UNDERSCORE && ((text.getOrNull(at - 1) == '_' && !isMarkdownEscaped(text, at - 1)) || text.getOrNull(innerStart) == '_')) return fail()

        var cursor = innerStart
        while (cursor < text.length) {
            if (text[cursor] == '\n') return fail()
            if (text[cursor] == '\\' && cursor + 1 < text.length) {
                cursor += 2
                continue
            }
            val url = PLAIN_URL_REGEX.matchAt(text, cursor)
            if (url != null) {
                val urlEnd = cursor + trimTrailingUrlPunctuation(url.value).length
                cursor = if (urlEnd >= cursor + close.length && text.substring(0, urlEnd).endsWith(close)) {
                    urlEnd - close.length
                } else url.range.last + 1
                continue
            }
            val isOwnClose = when {
                this == ITALIC_ASTERISK && text[cursor] == '*' -> {
                    var runEnd = cursor
                    while (runEnd < text.length && text[runEnd] == '*') runEnd++
                    val runLength = runEnd - cursor
                    // 단독 `*` 또는 `**가 *나***`처럼 단어 끝에 붙은 `***`의 첫 `*`로 닫는다.
                    runLength == 1 || (runLength == 3 && !text[cursor - 1].isWhitespace())
                }
                close.endsWith('*') -> {
                    // `**가***`, `**_가_***`, `***가****`처럼 닫는 별표 뒤에 여분 `*`가 이어지면 닫지 않는다.
                    text.startsWith(close, cursor) && text.getOrNull(cursor + close.length) != '*'
                }
                this == ITALIC_UNDERSCORE -> text.startsWith(close, cursor) && text.getOrNull(cursor + 1) != '_'
                else -> text.startsWith(close, cursor)
            }
            if (isOwnClose) {
                // 양끝에서 같은 마커 묶음의 첫 문자를 escape한 리터럴을 부분 서식으로 읽지 않는다.
                val escapedPrefix = at > 0 && text[at - 1] == open.first() && isMarkdownEscaped(text, at - 1)
                if (escapedPrefix && text[cursor - 1] == open.first() && isMarkdownEscaped(text, cursor - 1)) return fail()
                if (!text[cursor - 1].isWhitespace()) {
                    return InlineToken(at, cursor + close.length, open.length, close.length, this)
                }
                // 안쪽 공백이 붙은 닫는 마커를 넘어 다음 토큰까지 삼키지 않는다.
                val nested = tokenAt(text, cursor, failed) ?: return fail()
                cursor = nested.end
                continue
            }
            // 코드·링크·다른 인라인 서식 내부의 마커는 현재 토큰을 닫지 않는다.
            var nested: InlineToken? = null
            for (kind in entries) {
                if (kind.isEmptyPair || kind == this) continue
                val candidate = kind.tokenAt(text, cursor, failed)
                if (candidate != null) {
                    nested = candidate
                    break
                }
            }
            if (nested != null) {
                cursor = nested.end
            } else if (text[cursor] == '*' || text[cursor] == '~') {
                val marker = text[cursor]
                do { cursor++ } while (cursor < text.length && text[cursor] == marker)
            } else {
                cursor++
            }
        }
        return fail()
    }

    /** 매치 결과를 마커 길이가 계산된 토큰으로 변환 */
    fun toToken(match: MatchResult): InlineToken? {
        val start = match.range.first
        val end = match.range.last + 1
        return when (this) {
            EMPTY_UNDERLINE -> InlineToken(start, end, openLength = 3, closeLength = 4, kind = this)
            // 여는 태그 길이는 색상 유무에 따라 달라지므로 전체에서 `</mark>`를 뺀 만큼
            EMPTY_HIGHLIGHT -> InlineToken(
                start,
                end,
                openLength = (end - start) - 7,
                closeLength = 7,
                kind = this,
            )

            EMPTY_ITALIC_UNDERSCORE, EMPTY_STRIKETHROUGH, EMPTY_BOLD, EMPTY_BOLD_ITALIC -> {
                val half = (end - start) / 2
                InlineToken(start, end, openLength = half, closeLength = half, kind = this)
            }

            LINK -> {
                val innerRange = match.groups[1]?.range ?: return null
                InlineToken(
                    start = start,
                    end = end,
                    openLength = innerRange.first - start,
                    closeLength = match.range.last - innerRange.last,
                    kind = this,
                    argument = match.groups[2]?.value,
                )
            }

            else -> {
                val innerRange = match.groups[innerGroup]?.range ?: return null
                InlineToken(
                    start = start,
                    end = end,
                    openLength = innerRange.first - start,
                    closeLength = match.range.last - innerRange.last,
                    kind = this,
                    argument = if (this == HIGHLIGHT) match.groups[1]?.value else null,
                )
            }
        }
    }

}

/** 모든 범위는 원문 UTF-16 좌표이며 끝 좌표는 제외한다. 자식은 본문 안의 토큰이다. */
internal data class InlineToken(
    val start: Int,
    val end: Int,
    val openLength: Int,
    val closeLength: Int,
    val kind: InlineTokenKind,
    val argument: String? = null,
    val children: List<InlineToken> = emptyList(),
) {
    val innerStart: Int get() = start + openLength
    val innerEnd: Int get() = end - closeLength
}
