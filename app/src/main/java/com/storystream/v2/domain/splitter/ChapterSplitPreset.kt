package com.storystream.v2.domain.splitter

/** Ready-made heading patterns, matched against one line at a time. */
enum class ChapterSplitPreset(val pattern: String) {
    CHAPTER_NUMBER(
        """^\s*(?:Chapter|Ch\.?)\s+(?:\d+|[IVXLCDM]+|One|Two|Three|Four|Five|Six|Seven|Eight|Nine|Ten)\b.*$""",
    ),
    PART_OR_BOOK("""^\s*(?:Part|Book|Act|Volume)\s+(?:\d+|[IVXLCDM]+)\b.*$"""),
    PROLOGUE_CHAPTER_EPILOGUE("""^\s*(?:Prologue|Epilogue|Interlude|(?:Chapter|Ch\.?)\s+\d+)\b.*$"""),
    MARKDOWN_HEADING("""^\s*#{1,3}\s+.+$"""),
}
