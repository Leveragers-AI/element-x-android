/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.local.document

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.mediaviewer.impl.R

/**
 * Leveragers: a JSON file other than a list of records on the document page, as in the iOS app: a tree in a monospaced
 * font whose objects and arrays open and close with a tap, the first two levels open, the order of the file's keys
 * kept, strings, numbers and literals in colour.
 */
@Composable
internal fun DocumentJsonTreePage(
    tree: FormattedDocument.JsonTree,
    topPadding: Dp,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    var openIds by remember(tree) { mutableStateOf(initiallyOpenIds(tree.root)) }
    val lines = remember(tree, openIds) { buildList { addLines(tree.root, openIds) } }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = topPadding + 24.dp, bottom = bottomPadding + 24.dp),
    ) {
        items(lines, key = { it.key }) { line ->
            when (line) {
                is TreeLine.Node -> NodeLine(
                    node = line.node,
                    isOpen = line.node.id in openIds,
                    onToggle = { id -> openIds = if (id in openIds) openIds - id else openIds + id },
                )
                is TreeLine.Note -> Text(
                    text = stringResource(R.string.leveragers_document_rows_not_shown, line.hiddenCount),
                    style = ElementTheme.typography.fontBodySmRegular,
                    color = CountText,
                    modifier = Modifier.padding(start = indent(line.depth) + ChevronWidth, top = 2.dp, bottom = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun NodeLine(
    node: FormattedDocument.JsonTreeNode,
    isOpen: Boolean,
    onToggle: (Int) -> Unit,
) {
    val container = node.container
    val canOpen = container != null && container.children.isNotEmpty()
    val text = buildAnnotatedString {
        when (val label = node.label) {
            is FormattedDocument.JsonTreeNode.Label.Key -> {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(label.key) }
                append(": ")
            }
            is FormattedDocument.JsonTreeNode.Label.Index -> {
                withStyle(SpanStyle(color = CountText)) { append(label.index.toString()) }
                append(": ")
            }
            null -> Unit
        }
        when {
            container != null && !canOpen -> append(if (container.isObject) "{}" else "[]")
            container != null -> withStyle(SpanStyle(color = CountText)) {
                append(if (container.isObject) "{ ${container.count} }" else "[ ${container.count} ]")
            }
            node.scalar != null -> withStyle(SpanStyle(color = node.scalar.type.color())) { append(node.scalar.text) }
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (canOpen) Modifier.clickable(role = Role.Button) { onToggle(node.id) } else Modifier)
            .padding(start = indent(node.depth), top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(modifier = Modifier.size(ChevronWidth, 20.dp), contentAlignment = Alignment.Center) {
            if (canOpen) {
                Icon(
                    imageVector = CompoundIcons.ChevronRight(),
                    contentDescription = null,
                    tint = CountText,
                    modifier = Modifier
                        .size(16.dp)
                        .rotate(if (isOpen) 90f else 0f),
                )
            }
        }
        Text(
            text = text,
            style = ElementTheme.typography.fontBodySmRegular.copy(fontFamily = FontFamily.Monospace),
            color = ElementTheme.colors.textPrimary,
        )
    }
}

private sealed interface TreeLine {
    val key: String

    data class Node(val node: FormattedDocument.JsonTreeNode) : TreeLine {
        override val key = "node-${node.id}"
    }

    data class Note(val parentId: Int, val depth: Int, val hiddenCount: Int) : TreeLine {
        override val key = "note-$parentId"
    }
}

private fun initiallyOpenIds(node: FormattedDocument.JsonTreeNode): Set<Int> = buildSet {
    fun visit(node: FormattedDocument.JsonTreeNode) {
        val container = node.container ?: return
        if (container.isInitiallyOpen) add(node.id)
        container.children.forEach(::visit)
    }
    visit(node)
}

private fun MutableList<TreeLine>.addLines(node: FormattedDocument.JsonTreeNode, openIds: Set<Int>) {
    add(TreeLine.Node(node))
    val container = node.container ?: return
    if (node.id !in openIds) return
    container.children.forEach { addLines(it, openIds) }
    if (container.hiddenCount > 0) add(TreeLine.Note(parentId = node.id, depth = node.depth + 1, hiddenCount = container.hiddenCount))
}

private fun FormattedDocument.JsonTreeNode.ScalarType.color(): Color = when (this) {
    FormattedDocument.JsonTreeNode.ScalarType.STRING -> Color(0xFF1F6B43)
    FormattedDocument.JsonTreeNode.ScalarType.NUMBER -> Color(0xFF1D4E89)
    FormattedDocument.JsonTreeNode.ScalarType.LITERAL -> Color(0xFF7A3E9D)
}

private fun indent(depth: Int): Dp = IndentWidth * depth

private val CountText = Color(0xFF0F1627).copy(alpha = 0.45f)
private val IndentWidth = 16.dp
private val ChevronWidth = 20.dp
