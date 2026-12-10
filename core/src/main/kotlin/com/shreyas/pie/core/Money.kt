package com.shreyas.pie.core

/** Rupees the Indian way: 12,50,000 and "Twelve lakh fifty thousand rupees". Amounts are kept in paise. */
object Money {
    /** 1250000 -> "12,50,000" */
    fun group(rupees: Long): String {
        val s = rupees.toString()
        if (s.length <= 3) return s
        val parts = ArrayList<String>()
        var rest = s.dropLast(3)
        while (rest.length > 2) {
            parts.add(0, rest.takeLast(2))
            rest = rest.dropLast(2)
        }
        if (rest.isNotEmpty()) parts.add(0, rest)
        return parts.joinToString(",") + "," + s.takeLast(3)
    }

    /** 125000 paise -> "₹1,250"; 1250 -> "₹12.50" (paise only shown when there are some). */
    fun format(paise: Long, symbol: Boolean = true): String {
        val p = if (paise < 0) -paise else paise
        val body = group(p / 100) + if (p % 100 != 0L) "." + (p % 100).toString().padStart(2, '0') else ""
        return (if (paise < 0) "−" else "") + (if (symbol) "₹" else "") + body
    }

    /** Paise to rupees for the Sheet: 125050 -> 1250.5 */
    fun rupees(paise: Long): Double = paise / 100.0

    /** Rupees from the Sheet to paise, rounded to the nearest paisa. */
    fun paise(rupees: Double): Long = Math.round(rupees * 100.0)

    private val ONES = arrayOf(
        "", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
    )
    private val TENS = arrayOf("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")

    private fun below100(n: Int): String = when {
        n < 20 -> ONES[n]
        n % 10 == 0 -> TENS[n / 10]
        else -> TENS[n / 10] + "-" + ONES[n % 10]
    }

    private fun below1000(n: Int): String {
        val parts = ArrayList<String>()
        if (n >= 100) parts.add(ONES[n / 100] + " hundred")
        if (n % 100 > 0) parts.add(below100(n % 100))
        return parts.joinToString(" ")
    }

    /** 1250000 -> "twelve lakh fifty thousand" (crore, lakh, thousand, hundred). */
    fun numberWords(n: Long): String {
        if (n <= 0L) return "zero"
        val parts = ArrayList<String>()
        val crore = n / 10_000_000
        var rest = n % 10_000_000
        if (crore > 0) parts.add(numberWords(crore) + " crore")
        val lakh = (rest / 100_000).toInt()
        rest %= 100_000
        if (lakh > 0) parts.add(below100(lakh) + " lakh")
        val thousand = (rest / 1_000).toInt()
        rest %= 1_000
        if (thousand > 0) parts.add(below100(thousand) + " thousand")
        if (rest > 0) parts.add(below1000(rest.toInt()))
        return parts.joinToString(" ")
    }

    /** 125050 paise -> "One thousand two hundred fifty rupees and fifty paise"; empty for zero or less. */
    fun words(paise: Long): String {
        if (paise <= 0) return ""
        val r = paise / 100
        val p = (paise % 100).toInt()
        val parts = ArrayList<String>()
        if (r > 0) parts.add(numberWords(r) + if (r == 1L) " rupee" else " rupees")
        if (p > 0) parts.add(below100(p) + if (p == 1) " paisa" else " paise")
        return parts.joinToString(" and ").replaceFirstChar { it.uppercaseChar() }
    }
}
