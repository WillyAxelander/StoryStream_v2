package com.storystream.v2.domain.cleaning

enum class DiffKind { UNCHANGED, REMOVED, ADDED }

/** A removed line break inside a joined line has the text "↵". */
data class DiffToken(val text: String, val kind: DiffKind)

data class DiffLine(val tokens: List<DiffToken>, val hasChanges: Boolean)

/** [removedCount] and [addedCount] count the removed and added tokens, each a contiguous span. */
data class TextDiffResult(
    val lines: List<DiffLine>,
    val removedCount: Int,
    val addedCount: Int,
    val changedLineCount: Int,
)

/** An inline before/after diff for previewing what cleaning does to a chapter. */
object TextDiffEngine {
    /** Longer texts skip the line LCS and are aligned in one forward pass. */
    private const val MAX_LCS_LINES = 400

    /** How far ahead the forward pass looks for the source of a line. */
    private const val LOOKAHEAD = 200
    private const val BLANK_LOOKAHEAD = 3
    private const val SIMILAR_LOOKAHEAD = 5

    /** How many unrelated lines, such as a page number, may sit inside a joined line. */
    private const val MAX_INTERRUPTION = 5
    private const val MIN_SIMILARITY = 0.4

    /** Larger comparisons are shown as a plain replacement. */
    private const val MAX_CELLS = 4_000_000L

    private val TOKEN = Regex("[\\p{L}\\p{M}]+|\\p{N}+|\n|[ \t ]+|.")

    fun diff(before: String, after: String): TextDiffResult {
        val beforeLines = linesOf(before)
        val afterLines = linesOf(after)
        val lines = mutableListOf<DiffLine>()

        if (beforeLines.size > MAX_LCS_LINES || afterLines.size > MAX_LCS_LINES) {
            align(beforeLines, afterLines, lines)
        } else {
            var i = 0
            var j = 0
            for ((x, y) in commonPairs(beforeLines.map(::key), afterLines.map(::key))) {
                align(beforeLines.subList(i, x), afterLines.subList(j, y), lines)
                lines += inlineLine(beforeLines[x], afterLines[y])
                i = x + 1
                j = y + 1
            }
            align(beforeLines.drop(i), afterLines.drop(j), lines)
        }

        val tokens = lines.flatMap { it.tokens }
        return TextDiffResult(
            lines = lines,
            removedCount = tokens.count { it.kind == DiffKind.REMOVED },
            addedCount = tokens.count { it.kind == DiffKind.ADDED },
            changedLineCount = lines.count { it.hasChanges },
        )
    }

    private fun linesOf(text: String): List<String> =
        if (text.isEmpty()) emptyList() else text.replace("\r\n", "\n").replace('\r', '\n').split('\n')

    /** What cleaning leaves alone: the letters and digits, or the symbols of a line without any. */
    private fun key(text: String): String = text.filter(Char::isLetterOrDigit).ifEmpty { text.trim() }

    /**
     * Pairs each line of [after] with the line, or the run of joined lines, of [before] that it came
     * from. Unpaired lines are shown whole, removals ahead of additions.
     */
    private fun align(before: List<String>, after: List<String>, out: MutableList<DiffLine>) {
        val keys = before.map(::key)
        val added = mutableListOf<DiffLine>()
        var next = 0

        fun removeUpTo(end: Int) {
            while (next < end) out += wholeLine(before[next++], DiffKind.REMOVED)
        }

        for (line in after) {
            val source = findSource(before, keys, next, line)
            if (source == null) {
                added += wholeLine(line, DiffKind.ADDED)
                continue
            }
            removeUpTo(source.first())
            out += added
            added.clear()
            out += inlineLine(source.joinToString("\n") { before[it] }, line)
            // Lines that interrupted a join are listed after the joined line.
            val used = source.toSet()
            (source.first()..source.last())
                .filterNot { it in used }
                .forEach { out += wholeLine(before[it], DiffKind.REMOVED) }
            next = source.last() + 1
        }
        removeUpTo(before.size)
        out += added
    }

    private fun findSource(before: List<String>, keys: List<String>, from: Int, line: String): List<Int>? {
        val target = key(line)
        val hasWords = line.any(Char::isLetterOrDigit)
        val reach = if (hasWords) LOOKAHEAD else BLANK_LOOKAHEAD
        for (start in from until minOf(before.size, from + reach)) {
            if (keys[start] == target) return listOf(start)
            if (hasWords) joinedSource(keys, start, target)?.let { return it }
        }
        if (!hasWords) return null
        return (from until minOf(before.size, from + SIMILAR_LOOKAHEAD))
            .firstOrNull { similarity(before[it], line) >= MIN_SIMILARITY }
            ?.let(::listOf)
    }

    /** The lines from [start] whose keys add up to [target], or null. */
    private fun joinedSource(keys: List<String>, start: Int, target: String): List<Int>? {
        if (keys[start].isEmpty() || !target.startsWith(keys[start])) return null
        val used = mutableListOf(start)
        var matched = keys[start].length
        var interruption = 0
        var index = start + 1
        while (matched < target.length && index < keys.size && interruption <= MAX_INTERRUPTION) {
            val part = keys[index]
            if (target.startsWith(part, matched)) {
                used += index
                matched += part.length
                if (part.isNotEmpty()) interruption = 0
            } else {
                interruption++
            }
            index++
        }
        return used.takeIf { matched == target.length }
    }

    /** The share of the longer line's non-space characters that both lines have in common. */
    private fun similarity(first: String, second: String): Double {
        val a = tokensOf(first)
        val b = tokensOf(second)
        fun weight(token: String) = token.count { !it.isWhitespace() }
        val longer = maxOf(a.sumOf(::weight), b.sumOf(::weight))
        if (longer == 0 || a.size.toLong() * b.size > MAX_CELLS) return 0.0
        return commonPairs(a, b).sumOf { (i, _) -> weight(a[i]) }.toDouble() / longer
    }

    private fun tokensOf(text: String): List<String> = TOKEN.findAll(text).map { it.value }.toList()

    private fun wholeLine(text: String, kind: DiffKind) = DiffLine(listOf(DiffToken(text, kind)), true)

    private fun inlineLine(before: String, after: String): DiffLine {
        if (before == after) return DiffLine(listOf(DiffToken(after, DiffKind.UNCHANGED)), false)
        val tokens = mutableListOf<DiffToken>()

        /** Merges neighbours of one kind, so that each token is a whole span. */
        fun emit(text: String, kind: DiffKind) {
            if (text.isEmpty()) return
            val shown = text.replace("\n", "↵")
            val last = tokens.lastOrNull()
            if (last?.kind == kind) {
                tokens[tokens.lastIndex] = DiffToken(last.text + shown, kind)
            } else {
                tokens += DiffToken(shown, kind)
            }
        }

        walk(tokensOf(before), tokensOf(after), ::emit) { removed, added ->
            // The same word broken differently, as in "compre-↵hensive", is compared by character.
            if (key(removed) == key(added) && removed.any(Char::isLetterOrDigit)) {
                walk(removed.map(Char::toString), added.map(Char::toString), ::emit) { gone, new ->
                    emit(gone, DiffKind.REMOVED)
                    emit(new, DiffKind.ADDED)
                }
            } else {
                emit(removed, DiffKind.REMOVED)
                emit(added, DiffKind.ADDED)
            }
        }
        return DiffLine(tokens, tokens.any { it.kind != DiffKind.UNCHANGED })
    }

    /** Emits the common pieces and hands each differing stretch between them to [replace]. */
    private fun walk(
        a: List<String>,
        b: List<String>,
        emit: (String, DiffKind) -> Unit,
        replace: (removed: String, added: String) -> Unit,
    ) {
        var i = 0
        var j = 0
        val pairs = if (a.size.toLong() * b.size > MAX_CELLS) emptyList() else commonPairs(a, b)
        for ((x, y) in pairs + (a.size to b.size)) {
            if (x > i || y > j) {
                replace(a.subList(i, x).joinToString(""), b.subList(j, y).joinToString(""))
            }
            if (x < a.size) emit(a[x], DiffKind.UNCHANGED)
            i = x + 1
            j = y + 1
        }
    }

    /** The index pairs of a longest common subsequence, in order. */
    private fun commonPairs(a: List<String>, b: List<String>): List<Pair<Int, Int>> {
        val length = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices.reversed()) {
            for (j in b.indices.reversed()) {
                length[i][j] =
                    if (a[i] == b[j]) length[i + 1][j + 1] + 1 else maxOf(length[i + 1][j], length[i][j + 1])
            }
        }
        val pairs = mutableListOf<Pair<Int, Int>>()
        var i = 0
        var j = 0
        while (i < a.size && j < b.size) {
            when {
                a[i] == b[j] -> pairs += i++ to j++
                length[i + 1][j] >= length[i][j + 1] -> i++
                else -> j++
            }
        }
        return pairs
    }
}
