package com.storystream.v2.domain.text

/** Words whose trailing period does not end a sentence. Ported from v1; matching ignores case. */
object Abbreviations {
    /**
     * Abbreviations that often close a sentence: unlike a title, they do end one when a capitalized
     * word follows. "U.S" is left out because "U.S. Army" and the like are far more common.
     */
    val mayEndSentence: List<String> = listOf("etc", "U.S.A", "U.K", "Inc", "Ltd", "a.m", "p.m")

    val known: List<String> = listOf(
        // Titles
        "Mr", "Mrs", "Ms", "Dr", "Prof", "Rev", "Sr", "Jr", "St",
        "Gen", "Gov", "Sgt", "Cpl", "Pvt", "Capt", "Lt", "Col", "Maj",
        "Cmdr", "Adm", "Supt",
        // Academic / professional
        "Ph", "Ed", "B.A", "M.A", "B.S", "M.S", "M.D", "J.D", "D.D.S",
        // Common Latin / English
        "etc", "vs", "approx", "dept", "est", "vol", "avg",
        "a.m", "p.m",
        // Months and days
        "Jan", "Feb", "Mar", "Apr", "Jun", "Jul", "Aug", "Sep", "Sept",
        "Oct", "Nov", "Dec",
        "Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun",
        // Addresses / places
        "Ave", "Blvd", "Rd", "Ln", "Ct", "Sq", "Pkwy", "Hwy", "Ft", "Mt",
        // Units
        "ft", "in", "oz", "lb", "lbs", "kg", "cm", "mm", "km", "ml",
        "pt", "qt", "gal", "hr", "min", "sec", "yr", "yrs",
        // Organizations / country codes
        "U.S", "U.S.A", "U.K", "E.U", "U.N",
        "Inc", "Ltd", "Corp", "Co", "Assn",
        // Common in prose
        "e.g", "i.e", "al", "fig", "no", "nos", "p", "pp", "ch", "para",
    )
}
