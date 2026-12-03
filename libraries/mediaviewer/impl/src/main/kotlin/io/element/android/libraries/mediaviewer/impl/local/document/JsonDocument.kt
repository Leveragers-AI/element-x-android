/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.local.document

import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet

/**
 * Leveragers: reads JSON for the document page, as in the iOS app (JSONDocumentRenderer.swift). A list of records
 * shows as a table, anything else as a tree whose first levels are open. Keys keep the order of the file.
 */
object JsonDocument {
    /** A parsed JSON value, objects keeping the order of their members. */
    sealed interface Value {
        data class Object(val members: List<Pair<String, Value>>) : Value
        data class Array(val elements: List<Value>) : Value
        data class Str(val value: String) : Value

        /** The number as written in the file, so that it shows exactly as it was sent. */
        data class Number(val text: String) : Value
        data class Bool(val value: Boolean) : Value
        data object Null : Value
    }

    /** Containers deeper than this start closed in the tree. */
    private const val OPEN_DEPTH = 2

    /** The document of the given JSON, null when it isn't valid JSON. */
    fun document(text: String): FormattedDocument? {
        val value = parse(text) ?: return null
        return recordsTable(value) ?: FormattedDocument.JsonTree(treeNode(label = null, value = value, depth = 0, ids = IdCounter()))
    }

    /** The value of the given JSON text (RFC 8259), null when it isn't valid JSON. */
    fun parse(text: String): Value? = Parser(text).parseDocument()

    /** A table with a column per key when the value is a list of objects, null otherwise. */
    private fun recordsTable(value: Value): FormattedDocument.Table? {
        if (value !is Value.Array || value.elements.isEmpty()) return null
        val records = value.elements.map { (it as? Value.Object)?.members ?: return null }
        val columns = records.flatMap { members -> members.map { it.first } }.distinct()
        val rows = records.take(FormattedDocument.MAXIMUM_ROW_COUNT).map { members ->
            members.reversed().toMap()
        }
        val numericColumns = columns.indices.filter { column ->
            val values = rows.mapNotNull { it[columns[column]] }
            values.isNotEmpty() && values.all { it is Value.Number }
        }
        return FormattedDocument.Table(
            header = columns.toImmutableList(),
            rows = rows.map { row -> columns.map { column -> row[column]?.let(::cellText).orEmpty() }.toImmutableList() }.toImmutableList(),
            numericColumns = numericColumns.toImmutableSet(),
            hiddenRowCount = records.size - rows.size,
        )
    }

    private fun cellText(value: Value): String = when (value) {
        is Value.Str -> value.value
        is Value.Number -> value.text
        else -> compactText(value)
    }

    private class IdCounter {
        private var next = 0

        fun next() = next++
    }

    private fun treeNode(label: FormattedDocument.JsonTreeNode.Label?, value: Value, depth: Int, ids: IdCounter): FormattedDocument.JsonTreeNode {
        val id = ids.next()
        return when (value) {
            is Value.Object -> containerNode(id, label, depth, isObject = true, totalCount = value.members.size) {
                value.members.map { (key, member) -> treeNode(FormattedDocument.JsonTreeNode.Label.Key(key), member, depth + 1, ids) }
            }
            is Value.Array -> containerNode(id, label, depth, isObject = false, totalCount = value.elements.size) {
                value.elements.take(FormattedDocument.MAXIMUM_ROW_COUNT).mapIndexed { index, element ->
                    treeNode(FormattedDocument.JsonTreeNode.Label.Index(index), element, depth + 1, ids)
                }
            }
            is Value.Str -> scalarNode(id, label, depth, "\"${value.value}\"", FormattedDocument.JsonTreeNode.ScalarType.STRING)
            is Value.Number -> scalarNode(id, label, depth, value.text, FormattedDocument.JsonTreeNode.ScalarType.NUMBER)
            is Value.Bool -> scalarNode(id, label, depth, value.value.toString(), FormattedDocument.JsonTreeNode.ScalarType.LITERAL)
            Value.Null -> scalarNode(id, label, depth, "null", FormattedDocument.JsonTreeNode.ScalarType.LITERAL)
        }
    }

    private fun containerNode(
        id: Int,
        label: FormattedDocument.JsonTreeNode.Label?,
        depth: Int,
        isObject: Boolean,
        totalCount: Int,
        children: () -> List<FormattedDocument.JsonTreeNode>,
    ): FormattedDocument.JsonTreeNode {
        val shownChildren = children()
        return FormattedDocument.JsonTreeNode(
            id = id,
            depth = depth,
            label = label,
            container = FormattedDocument.JsonTreeNode.Container(
                isObject = isObject,
                count = totalCount,
                children = shownChildren.toImmutableList(),
                hiddenCount = totalCount - shownChildren.size,
                isInitiallyOpen = depth < OPEN_DEPTH,
            ),
        )
    }

    private fun scalarNode(
        id: Int,
        label: FormattedDocument.JsonTreeNode.Label?,
        depth: Int,
        text: String,
        type: FormattedDocument.JsonTreeNode.ScalarType,
    ) = FormattedDocument.JsonTreeNode(id = id, depth = depth, label = label, scalar = FormattedDocument.JsonTreeNode.Scalar(text, type))

    /** The value written back as JSON on one line, cut short when long, for a table cell. */
    internal fun compactText(value: Value, limit: Int = 120): String {
        val text = compactJson(value)
        return if (text.length > limit) text.take(limit) + "…" else text
    }

    private fun compactJson(value: Value): String = when (value) {
        is Value.Object -> value.members.joinToString(",", "{", "}") { (key, member) -> "${quoted(key)}:${compactJson(member)}" }
        is Value.Array -> value.elements.joinToString(",", "[", "]") { compactJson(it) }
        is Value.Str -> quoted(value.value)
        is Value.Number -> value.text
        is Value.Bool -> value.value.toString()
        Value.Null -> "null"
    }

    private fun quoted(string: String) = "\"" + string.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    /** A JSON parser (RFC 8259) keeping the order of object members. */
    private class Parser(private val text: String) {
        private var index = 0
        private var depth = 0

        fun parseDocument(): Value? {
            skipWhitespace()
            val value = parseValue() ?: return null
            skipWhitespace()
            return value.takeIf { index == text.length }
        }

        private val current: Char? get() = text.getOrNull(index)

        private fun parseValue(): Value? = when (current) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()?.let { Value.Str(it) }
            't' -> parseLiteral("true", Value.Bool(true))
            'f' -> parseLiteral("false", Value.Bool(false))
            'n' -> parseLiteral("null", Value.Null)
            null -> null
            else -> parseNumber()
        }

        private fun parseObject(): Value? {
            if (++depth > MAXIMUM_DEPTH) return null
            index++
            val members = mutableListOf<Pair<String, Value>>()
            skipWhitespace()
            if (current == '}') {
                index++
                depth--
                return Value.Object(members)
            }
            while (true) {
                skipWhitespace()
                if (current != '"') return null
                val key = parseString() ?: return null
                skipWhitespace()
                if (current != ':') return null
                index++
                skipWhitespace()
                val value = parseValue() ?: return null
                members.add(key to value)
                skipWhitespace()
                when (current) {
                    ',' -> index++
                    '}' -> {
                        index++
                        depth--
                        return Value.Object(members)
                    }
                    else -> return null
                }
            }
        }

        private fun parseArray(): Value? {
            if (++depth > MAXIMUM_DEPTH) return null
            index++
            val elements = mutableListOf<Value>()
            skipWhitespace()
            if (current == ']') {
                index++
                depth--
                return Value.Array(elements)
            }
            while (true) {
                skipWhitespace()
                elements.add(parseValue() ?: return null)
                skipWhitespace()
                when (current) {
                    ',' -> index++
                    ']' -> {
                        index++
                        depth--
                        return Value.Array(elements)
                    }
                    else -> return null
                }
            }
        }

        private fun parseString(): String? {
            index++
            val result = StringBuilder()
            while (true) {
                val character = current ?: return null
                index++
                when {
                    character == '"' -> return result.toString()
                    character == '\\' -> {
                        val escaped = current ?: return null
                        index++
                        when (escaped) {
                            '"', '\\', '/' -> result.append(escaped)
                            'b' -> result.append('\b')
                            'f' -> result.append('\u000C')
                            'n' -> result.append('\n')
                            'r' -> result.append('\r')
                            't' -> result.append('\t')
                            'u' -> result.append(parseHexCode() ?: return null)
                            else -> return null
                        }
                    }
                    character < ' ' -> return null
                    else -> result.append(character)
                }
            }
        }

        // UTF-16 code units: a surrogate pair written as two escapes joins up in the string like any other pair.
        private fun parseHexCode(): Char? {
            if (index + 4 > text.length) return null
            val code = text.substring(index, index + 4).toIntOrNull(16) ?: return null
            index += 4
            return code.toChar()
        }

        private fun parseLiteral(literal: String, value: Value): Value? {
            if (!text.startsWith(literal, index)) return null
            index += literal.length
            return value
        }

        private fun parseNumber(): Value? {
            val match = numberPattern.matchAt(text, index) ?: return null
            index = match.range.last + 1
            return Value.Number(match.value)
        }

        private fun skipWhitespace() {
            while (current in WHITESPACE) index++
        }

        companion object {
            /** Deeper nesting is rejected rather than risking the stack. */
            private const val MAXIMUM_DEPTH = 256
            private val WHITESPACE = setOf(' ', '\t', '\n', '\r')
            private val numberPattern = Regex("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?")
        }
    }
}
