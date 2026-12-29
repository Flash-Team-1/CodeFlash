package dev.ide.ui.editor

/**
 * How the editor draws the caret (Settings → Editor → Caret style). The id is what the settings store
 * persists, so renaming an entry is fine and changing an [id] is not.
 */
enum class CaretStyle(val id: String) {
    /** The thin vertical bar, the default. */
    Line("line"),
    /** A translucent box over the character after the caret, as in a terminal. */
    Block("block"),
    /** A bar under the character after the caret. */
    Underline("underline"),
    ;

    companion object {
        /** The style persisted as [id], or [Line] for anything unknown — including a stored "candle"
         *  from an older build, which migrates to the line. */
        fun fromId(id: String?): CaretStyle = entries.firstOrNull { it.id == id } ?: Line
    }
}
