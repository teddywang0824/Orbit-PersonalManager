package com.orbit.personalmanager.backup

/**
 * A small JSON reader and writer for backup files, kept in plain Kotlin so the format can be tested on
 * the JVM. Values are null, Boolean, Long (whole numbers), Double, String, List<Any?> and
 * Map<String, Any?> (insertion order kept). Anything else is refused rather than guessed.
 */
internal object BackupJson {
    fun write(value: Any?): String = StringBuilder().also { it.appendValue(value) }.toString()

    /** Throws [BackupFormatException] for anything that is not one complete JSON value. */
    fun read(text: String): Any? {
        val reader = Reader(text)
        reader.skipSpace()
        val value = reader.value(depth = 0)
        reader.skipSpace()
        if (!reader.atEnd()) reader.fail("extra text after the JSON value")
        return value
    }

    private fun StringBuilder.appendValue(value: Any?) {
        when (value) {
            null -> append("null")
            is Boolean -> append(value)
            is Int, is Long, is Short, is Byte -> append(value)
            is Double -> {
                require(value.isFinite()) { "JSON cannot hold $value" }
                append(value)
            }
            is Float -> appendValue(value.toDouble())
            is String -> appendString(value)
            is Map<*, *> -> {
                append('{')
                value.entries.forEachIndexed { index, (key, item) ->
                    if (index > 0) append(',')
                    appendString(key as? String ?: throw IllegalArgumentException("JSON keys must be strings"))
                    append(':')
                    appendValue(item)
                }
                append('}')
            }
            is Iterable<*> -> {
                append('[')
                value.forEachIndexed { index, item ->
                    if (index > 0) append(',')
                    appendValue(item)
                }
                append(']')
            }
            else -> throw IllegalArgumentException("JSON cannot hold ${value::class.simpleName}")
        }
    }

    private fun StringBuilder.appendString(text: String) {
        append('"')
        for (char in text) {
            when (char) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                else -> if (char < ' ') append("\\u%04x".format(char.code)) else append(char)
            }
        }
        append('"')
    }

    private const val MAX_DEPTH = 32

    private class Reader(private val text: String) {
        private var index = 0

        fun atEnd() = index >= text.length

        fun fail(message: String): Nothing = throw BackupFormatException("JSON: $message at $index")

        fun skipSpace() {
            while (index < text.length && text[index] in " \t\r\n") index++
        }

        fun value(depth: Int): Any? {
            if (depth > MAX_DEPTH) fail("nesting too deep")
            if (atEnd()) fail("unexpected end")
            return when (val char = text[index]) {
                '{' -> objectValue(depth)
                '[' -> arrayValue(depth)
                '"' -> stringValue()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (char == '-' || char.isDigit()) numberValue() else fail("unexpected '$char'")
            }
        }

        private fun literal(word: String, result: Any?): Any? {
            if (!text.startsWith(word, index)) fail("expected $word")
            index += word.length
            return result
        }

        private fun objectValue(depth: Int): Map<String, Any?> {
            index++
            val result = LinkedHashMap<String, Any?>()
            skipSpace()
            if (peek() == '}') { index++; return result }
            while (true) {
                skipSpace()
                if (peek() != '"') fail("expected a key")
                val key = stringValue()
                if (key in result) fail("duplicate key \"$key\"")
                skipSpace()
                expect(':')
                skipSpace()
                result[key] = value(depth + 1)
                skipSpace()
                when (next()) {
                    ',' -> continue
                    '}' -> return result
                    else -> fail("expected ',' or '}'")
                }
            }
        }

        private fun arrayValue(depth: Int): List<Any?> {
            index++
            val result = ArrayList<Any?>()
            skipSpace()
            if (peek() == ']') { index++; return result }
            while (true) {
                skipSpace()
                result += value(depth + 1)
                skipSpace()
                when (next()) {
                    ',' -> continue
                    ']' -> return result
                    else -> fail("expected ',' or ']'")
                }
            }
        }

        private fun stringValue(): String {
            expect('"')
            val result = StringBuilder()
            while (true) {
                if (atEnd()) fail("unterminated string")
                val char = text[index++]
                when {
                    char == '"' -> return result.toString()
                    char == '\\' -> result.append(escape())
                    char < ' ' -> fail("control character in string")
                    else -> result.append(char)
                }
            }
        }

        private fun escape(): Char {
            if (atEnd()) fail("unterminated escape")
            return when (val char = text[index++]) {
                '"' -> '"'
                '\\' -> '\\'
                '/' -> '/'
                'b' -> '\b'
                'f' -> '\u000C'
                'n' -> '\n'
                'r' -> '\r'
                't' -> '\t'
                'u' -> {
                    if (index + 4 > text.length) fail("short unicode escape")
                    val code = text.substring(index, index + 4).toIntOrNull(16) ?: fail("bad unicode escape")
                    index += 4
                    code.toChar()
                }
                else -> fail("bad escape '\\$char'")
            }
        }

        private fun numberValue(): Any {
            val start = index
            if (peek() == '-') index++
            digits()
            var whole = true
            if (peek() == '.') { whole = false; index++; digits() }
            if (peek() == 'e' || peek() == 'E') {
                whole = false
                index++
                if (peek() == '+' || peek() == '-') index++
                digits()
            }
            val literal = text.substring(start, index)
            return if (whole) literal.toLongOrNull() ?: fail("number out of range")
            else literal.toDouble().takeIf { it.isFinite() } ?: fail("number out of range")
        }

        private fun digits() {
            val start = index
            while (index < text.length && text[index].isDigit()) index++
            if (index == start) fail("expected a digit")
        }

        private fun peek(): Char? = text.getOrNull(index)

        private fun next(): Char? = text.getOrNull(index)?.also { index++ }

        private fun expect(char: Char) {
            if (next() != char) fail("expected '$char'")
        }
    }
}

/** The backup file cannot be used: not JSON, not an Orbit backup, a newer format or inconsistent data. */
internal class BackupFormatException(message: String, val newer: Boolean = false) : Exception(message)
