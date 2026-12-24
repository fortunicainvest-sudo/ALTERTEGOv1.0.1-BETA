package com.homoauctus.alterego.hh.localintent

/**
 * Strict JSON parser for untrusted model output.
 *
 * Differences from a lenient parser, on purpose: duplicate object keys are rejected (a later key must not silently
 * override an earlier one), input size and nesting depth are bounded, trailing content is rejected, and numbers must
 * be finite. Values come back as plain Kotlin types: Map<String, Any?>, List<Any?>, String, Long, Double, Boolean, null.
 */
object StrictJson {
    const val MAX_CHARS = 16_384
    const val MAX_DEPTH = 8

    class ParseException(message: String) : Exception(message)

    fun parse(text: String, maxChars: Int = MAX_CHARS, maxDepth: Int = MAX_DEPTH): Any? {
        if (text.length > maxChars) throw ParseException("input too long")
        val parser = Parser(text, maxDepth)
        parser.skipWs()
        val value = parser.value(0)
        parser.skipWs()
        if (!parser.atEnd()) throw ParseException("trailing content at ${parser.pos}")
        return value
    }

    private class Parser(private val s: String, private val maxDepth: Int) {
        var pos = 0

        fun atEnd() = pos >= s.length

        fun skipWs() {
            while (pos < s.length && (s[pos] == ' ' || s[pos] == '\t' || s[pos] == '\n' || s[pos] == '\r')) pos++
        }

        fun value(depth: Int): Any? {
            if (depth > maxDepth) throw ParseException("nesting too deep")
            if (atEnd()) throw ParseException("unexpected end of input")
            val c = s[pos]
            return when {
                c == '{' -> obj(depth)
                c == '[' -> arr(depth)
                c == '"' -> str()
                c == 't' -> literal("true", true)
                c == 'f' -> literal("false", false)
                c == 'n' -> literal("null", null)
                c == '-' || c in '0'..'9' -> num()
                else -> throw ParseException("unexpected '$c' at $pos")
            }
        }

        private fun literal(word: String, result: Any?): Any? {
            if (!s.startsWith(word, pos)) throw ParseException("invalid literal at $pos")
            pos += word.length
            return result
        }

        private fun expect(ch: Char) {
            if (atEnd() || s[pos] != ch) throw ParseException("expected '$ch' at $pos")
            pos++
        }

        private fun obj(depth: Int): Map<String, Any?> {
            pos++ // {
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (!atEnd() && s[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWs()
                if (atEnd() || s[pos] != '"') throw ParseException("expected string key at $pos")
                val key = str()
                if (map.containsKey(key)) throw ParseException("duplicate key '$key'")
                skipWs()
                expect(':')
                skipWs()
                map[key] = value(depth + 1)
                skipWs()
                if (atEnd()) throw ParseException("unterminated object")
                when (s[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw ParseException("expected ',' or '}' at $pos")
                }
            }
        }

        private fun arr(depth: Int): List<Any?> {
            pos++ // [
            val list = ArrayList<Any?>()
            skipWs()
            if (!atEnd() && s[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                skipWs()
                list.add(value(depth + 1))
                skipWs()
                if (atEnd()) throw ParseException("unterminated array")
                when (s[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw ParseException("expected ',' or ']' at $pos")
                }
            }
        }

        private fun str(): String {
            pos++ // opening quote
            val sb = StringBuilder()
            while (true) {
                if (atEnd()) throw ParseException("unterminated string")
                val c = s[pos++]
                if (c == '"') return sb.toString()
                if (c == '\\') {
                    if (atEnd()) throw ParseException("unterminated escape")
                    when (val e = s[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > s.length) throw ParseException("short unicode escape")
                            val hex = s.substring(pos, pos + 4)
                            if (!hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
                                throw ParseException("bad unicode escape")
                            }
                            sb.append(hex.toInt(16).toChar())
                            pos += 4
                        }
                        else -> throw ParseException("bad escape '\\$e'")
                    }
                } else if (c < ' ') {
                    throw ParseException("control character in string")
                } else {
                    sb.append(c)
                }
            }
        }

        private fun digits(): Int {
            val start = pos
            while (!atEnd() && s[pos] in '0'..'9') pos++
            return pos - start
        }

        private fun num(): Any {
            val start = pos
            if (s[pos] == '-') pos++
            if (atEnd()) throw ParseException("incomplete number")
            if (s[pos] == '0') {
                pos++
            } else if (s[pos] in '1'..'9') {
                digits()
            } else {
                throw ParseException("invalid number at $start")
            }
            var integral = true
            if (!atEnd() && s[pos] == '.') {
                integral = false
                pos++
                if (digits() == 0) throw ParseException("invalid fraction at $start")
            }
            if (!atEnd() && (s[pos] == 'e' || s[pos] == 'E')) {
                integral = false
                pos++
                if (!atEnd() && (s[pos] == '+' || s[pos] == '-')) pos++
                if (digits() == 0) throw ParseException("invalid exponent at $start")
            }
            val text = s.substring(start, pos)
            if (integral) text.toLongOrNull()?.let { return it }
            val d = text.toDouble()
            if (!d.isFinite()) throw ParseException("number out of range")
            return d
        }
    }
}
