package app.iris.textbridge

data class Identity(
    val owner: String,
    val window: Int,
    val source: Int,
    val viewId: String?,
    val generation: Long
)

data class Selection(
    val identity: Identity,
    val text: String,
    val start: Int,
    val end: Int,
    val editable: Boolean
) {
    val hasRange: Boolean get() = start >= 0 && end > start && end <= text.length
    val selected: String get() = if (hasRange) text.substring(start, end) else text

    fun apply(value: String): Selection {
        val full = if (hasRange) text.replaceRange(start, end, value) else value
        val cursor = if (hasRange) {
            start + value.length
        } else {
            (start + value.length - text.length).coerceIn(0, full.length)
        }
        return copy(text = full, start = cursor, end = cursor)
    }

    fun matches(other: Selection?): Boolean = editable && other == this
}

data class Receipt(val before: Selection, val after: Selection)
