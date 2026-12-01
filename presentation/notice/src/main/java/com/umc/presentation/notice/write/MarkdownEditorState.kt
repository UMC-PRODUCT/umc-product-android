package com.umc.presentation.notice.write

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.collections.immutable.toImmutableSet

/** null은 원문 서식에 따름, 빈 집합은 사용자가 명시적으로 서식을 끈 상태다. */
data class MarkdownEditorFormatting(
    val pendingStyles: Set<MarkdownStyle>? = null,
    val runs: List<MarkdownManagedRun> = emptyList(),
)

/** 원문과 서식 메타데이터를 함께 갱신하는 순수 편집 상태. 서버에는 메타데이터를 보내지 않는다. */
data class MarkdownEditorState(
    val value: TextFieldValue = TextFieldValue(),
    val formatting: MarkdownEditorFormatting = MarkdownEditorFormatting(),
) {
    internal fun serialized(): MarkdownSerialized = MarkdownWriteSerializer.serialize(value.text, formatting.runs)

    fun committed(): MarkdownEditorState = MarkdownEditorState(serialized().value(value))

    fun activeStyles(): MarkdownActiveStyles {
        val masked = MarkdownWriteSerializer.mask(value.text, formatting.runs)
        val at = value.selection.min
        val tokens = MarkdownParser.descendants(MarkdownParser.parseInline(masked))
            .filter { at in it.innerStart..it.innerEnd }.toList()
        val parsed = if (tokens.any { it.kind == InlineTokenKind.CODE }) setOf(MarkdownStyle.CODE)
            else tokens.flatMap { it.kind.editStyles }.toSet()
        val source = MarkdownScanner.activeStyles(value.copy(text = masked)).copy(inline = parsed.toImmutableSet())
        val run = formatting.runs.lastOrNull { value.selection.min > it.start && value.selection.min <= it.end }
        return source.copy(inline = (formatting.pendingStyles ?: run?.styles ?: source.inline).toImmutableSet())
    }

    fun toggle(style: MarkdownStyle): MarkdownEditorState {
        if (!value.selection.collapsed) {
            val committed = committed().value.endComposition()
            val next = when (style) {
                MarkdownStyle.BOLD -> MarkdownEditActions.toggleBold(committed)
                MarkdownStyle.ITALIC -> MarkdownEditActions.toggleItalic(committed)
                MarkdownStyle.UNDERLINE -> MarkdownEditActions.toggleUnderline(committed)
                MarkdownStyle.STRIKETHROUGH -> MarkdownEditActions.toggleStrikethrough(committed)
                else -> committed
            }
            return MarkdownEditorState(next)
        }
        val styles = activeStyles().inline.toMutableSet()
        val at = value.selection.min
        val inUrl = MarkdownParser.descendants(MarkdownParser.parseInline(value.text))
            .any { it.kind == InlineTokenKind.LINK && at > it.innerEnd && at < it.end }
        if (MarkdownStyle.CODE in styles || inUrl) return this
        if (!styles.remove(style)) styles.add(style)
        return copy(value = value.endComposition(), formatting = formatting.copy(pendingStyles = styles.toSet()))
    }

    fun transform(action: (TextFieldValue) -> TextFieldValue): MarkdownEditorState =
        MarkdownEditorState(action(committed().value.endComposition()))

    fun change(incoming: TextFieldValue): MarkdownEditorState {
        if (incoming.text == value.text) {
            if (incoming.selection != value.selection) {
                if (incoming.composition != null) return copy(value = incoming)
                if (formatting.runs.isEmpty()) return MarkdownEditorState(incoming)
                return MarkdownEditorState(serialized().value(incoming))
            }
            return copy(value = incoming)
        }
        val edit = changedRange(value, incoming)
        // 조합 중이거나 조합을 확정하는 다문자 변경은 붙여넣기처럼 정규화하지 않는다.
        val bulkInput = edit.inserted.length > 1 && value.composition == null && incoming.composition == null
        val hiddenEscapeDeletion = if (formatting.runs.none { it.start < edit.end && it.end > edit.start - 1 })
            MarkdownEditActions.deleteHiddenEscapeOnBackspace(value, incoming) else null
        if (hiddenEscapeDeletion != null) {
            // 직렬화 좌표는 이스케이프 중간 경계를 보존하지 않으므로 삭제 범위를 먼저 쌍 전체로 넓힌다.
            return processCommittedChange(edit.copy(start = edit.start - 1), hiddenEscapeDeletion)
        }
        if ('\n' in edit.inserted || bulkInput) {
            return processCommittedChange(edit, incoming)
        }
        val pending = formatting.pendingStyles
        if (pending == null && formatting.runs.isEmpty()) {
            return MarkdownEditorState(MarkdownEditActions.processContentChange(value, incoming))
        }
        val delta = edit.inserted.length - (edit.end - edit.start)
        val updated = buildList {
            formatting.runs.forEach { run ->
                if (run.end <= edit.start) add(run)
                else if (run.start >= edit.end) add(run.copy(start = run.start + delta, end = run.end + delta))
                else {
                    if (run.start < edit.start) add(run.copy(end = edit.start))
                    if (run.end > edit.end) add(run.copy(start = edit.start + edit.inserted.length, end = run.end + delta))
                }
            }
            if (edit.inserted.isNotEmpty()) {
                val styles = pending ?: formatting.runs.lastOrNull { edit.start in it.start..it.end }?.styles ?: emptySet()
                val masked = MarkdownWriteSerializer.mask(value.text, formatting.runs)
                val inherited = MarkdownParser.descendants(MarkdownParser.parseInline(masked))
                    .any { edit.start in it.innerStart..it.innerEnd && it.kind.editStyles.isNotEmpty() }
                if (styles.isNotEmpty() || inherited) add(MarkdownManagedRun(edit.start, edit.start + edit.inserted.length, styles))
            }
        }.filter { it.start < it.end }.sortedBy { it.start }
        val merged = mutableListOf<MarkdownManagedRun>()
        updated.forEach { run ->
            val last = merged.lastOrNull()
            if (last != null && last.end == run.start && last.styles == run.styles) merged[merged.lastIndex] = last.copy(end = run.end)
            else merged += run
        }
        return copy(value = incoming, formatting = formatting.copy(runs = merged.toList()))
    }

    private fun processCommittedChange(edit: Edit, incoming: TextFieldValue): MarkdownEditorState {
        // 관리 구간이 없으면 기존 원문을 보존하고 대기 서식만 종료한다.
        if (formatting.runs.isEmpty()) {
            return MarkdownEditorState(MarkdownEditActions.processContentChange(value, incoming))
        }
        val serialized = serialized()
        val before = serialized.value(value).endComposition()
        val start = serialized.map(edit.start)
        val end = serialized.map(edit.end)
        val delta = edit.inserted.length - (end - start)
        fun mapIncoming(offset: Int): Int = when {
            offset <= edit.start -> serialized.map(offset)
            offset < edit.start + edit.inserted.length -> start + offset - edit.start
            else -> serialized.map(offset - edit.inserted.length + edit.end - edit.start) + delta
        }
        val next = TextFieldValue(
            text = before.text.replaceRange(start, end, edit.inserted),
            selection = TextRange(mapIncoming(incoming.selection.start), mapIncoming(incoming.selection.end)),
        )
        return MarkdownEditorState(MarkdownEditActions.processContentChange(before, next))
    }

    private data class Edit(val start: Int, val end: Int, val inserted: String)

    private fun changedRange(before: TextFieldValue, after: TextFieldValue): Edit {
        val start = before.selection.min
        val end = before.selection.max
        val prefix = before.text.substring(0, start)
        val suffix = before.text.substring(end)
        if (after.text.length >= prefix.length + suffix.length && after.text.startsWith(prefix) && after.text.endsWith(suffix)) {
            return Edit(start, end, after.text.substring(start, after.text.length - suffix.length))
        }
        if (start == end && start > 0 && before.text.removeRange(start - 1, start) == after.text) return Edit(start - 1, start, "")
        var left = 0
        while (left < minOf(before.text.length, after.text.length) && before.text[left] == after.text[left]) left++
        var right = 0
        while (right < minOf(before.text.length, after.text.length) - left &&
            before.text[before.text.lastIndex - right] == after.text[after.text.lastIndex - right]) right++
        return Edit(left, before.text.length - right, after.text.substring(left, after.text.length - right))
    }
}
