package com.shreyas.pie.core

/**
 * What the keypad has typed: one amount, or a few joined by + and − like a shop calculator
 * ("120+45" adds two items from one bill). Kept as text so the screen shows exactly what was pressed.
 */
data class Expr(val text: String = "") {
    val isEmpty: Boolean get() = text.isEmpty()

    /** True once the amount has a + or − in it (the screen then also shows the total). */
    val hasOperator: Boolean get() = text.any { it == '+' || it == '-' }

    fun press(key: String): Expr {
        val t = text
        val cur = t.substring(lastOp(t) + 1)
        return when (key) {
            CLEAR -> Expr("")
            BACK -> Expr(t.dropLast(1))
            PLUS, MINUS -> when {
                t.isEmpty() -> this
                t.last() == '+' || t.last() == '-' -> Expr(t.dropLast(1) + key)
                t.last() == '.' -> Expr(t.dropLast(1) + key)
                terms(t) >= MAX_TERMS || t.length >= MAX_LEN -> this
                else -> Expr(t + key)
            }
            DOT -> when {
                cur.contains('.') || t.length >= MAX_LEN -> this
                cur.isEmpty() -> Expr(t + "0.")
                else -> Expr("$t.")
            }
            DOUBLE_ZERO -> if (cur.isEmpty() || cur == "0") this else press("0").press("0")
            else -> {
                if (key.length != 1 || key[0] !in '0'..'9') return this
                val dot = cur.indexOf('.')
                when {
                    t.length >= MAX_LEN -> this
                    dot >= 0 && cur.length - dot - 1 >= 2 -> this   // two decimals already
                    dot < 0 && cur == "0" -> Expr(t.dropLast(1) + key)  // no leading zeros
                    dot < 0 && cur.length >= MAX_DIGITS -> this
                    else -> Expr(t + key)
                }
            }
        }
    }

    /** The total in paise, or null when nothing has been typed. Can be zero or negative (Save stays off then). */
    fun paise(): Long? {
        if (text.isEmpty()) return null
        var total = 0L
        var sign = 1L
        var any = false
        val num = StringBuilder()
        fun flush() {
            val s = num.toString()
            if (s.isNotEmpty() && s != ".") {
                total += sign * toPaise(s)
                any = true
            }
            num.setLength(0)
        }
        for (c in text) {
            if (c == '+' || c == '-') {
                flush()
                sign = if (c == '+') 1L else -1L
            } else {
                num.append(c)
            }
        }
        flush()
        return if (any) total else null
    }

    /** "1200+45.5" -> "1,200 + 45.5" (with a proper minus sign). */
    fun display(): String {
        val out = StringBuilder()
        val num = StringBuilder()
        fun flush() {
            if (num.isEmpty()) return
            val s = num.toString()
            val dot = s.indexOf('.')
            val whole = if (dot >= 0) s.substring(0, dot) else s
            out.append(if (whole.isEmpty()) "0" else Money.group(whole.toLong()))
            if (dot >= 0) out.append(s.substring(dot))
            num.setLength(0)
        }
        for (c in text) {
            if (c == '+' || c == '-') {
                flush()
                out.append(if (c == '+') " + " else " − ")
            } else {
                num.append(c)
            }
        }
        flush()
        return out.toString()
    }

    companion object {
        const val PLUS = "+"
        const val MINUS = "-"
        const val DOT = "."
        const val DOUBLE_ZERO = "00"
        const val BACK = "back"
        const val CLEAR = "clear"
        /** Up to ₹99,99,99,999 in one number. */
        const val MAX_DIGITS = 9
        const val MAX_TERMS = 12
        const val MAX_LEN = 80
        /** The most one entry can be. */
        const val MAX_PAISE = 99_99_99_999_99L

        /** The keypad text for a saved amount, for editing: 125050 -> "1250.5". */
        fun of(paise: Long): Expr {
            if (paise <= 0) return Expr("")
            val f = paise % 100
            val dec = if (f == 0L) "" else "." + f.toString().padStart(2, '0').trimEnd('0')
            return Expr((paise / 100).toString() + dec)
        }

        private fun lastOp(t: String): Int = maxOf(t.lastIndexOf('+'), t.lastIndexOf('-'))

        private fun terms(t: String): Int = 1 + t.count { it == '+' || it == '-' }

        private fun toPaise(s: String): Long {
            val dot = s.indexOf('.')
            val whole = (if (dot >= 0) s.substring(0, dot) else s).ifEmpty { "0" }.toLong()
            val frac = if (dot >= 0) s.substring(dot + 1).padEnd(2, '0').take(2).toLong() else 0L
            return whole * 100 + frac
        }
    }
}
