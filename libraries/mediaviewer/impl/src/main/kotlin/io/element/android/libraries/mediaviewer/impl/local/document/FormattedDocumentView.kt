/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.local.document

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.theme.Theme
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.core.extensions.ensureEndsLeftToRight
import io.element.android.libraries.core.extensions.filterDirectionOverrides
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.designsystem.components.dialogs.ConfirmationDialog
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.htmlrenderer.api.BlockNode
import io.element.android.libraries.htmlrenderer.api.CodeBlockNode
import io.element.android.libraries.htmlrenderer.api.DocumentNode
import io.element.android.libraries.htmlrenderer.api.HeaderNode
import io.element.android.libraries.htmlrenderer.api.ParagraphNode
import io.element.android.libraries.htmlrenderer.api.ui.HtmlMessageContent
import io.element.android.libraries.mediaviewer.api.local.LocalMedia
import io.element.android.libraries.mediaviewer.impl.R
import io.element.android.libraries.mediaviewer.impl.viewer.topAppBarHeight
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Leveragers: a file shown formatted in the media viewer, as in the iOS app: a page on the app's cream background,
 * always light like a sheet of paper, with the message styles of Element Web. [fallback] shows the file as Element
 * does, with the given modifier, when it can't be formatted (too large, not UTF-8 text…).
 */
@Composable
fun FormattedDocumentView(
    localMedia: LocalMedia?,
    kind: FormattedDocument.Kind,
    parser: FormattedDocumentParser,
    bottomPaddingInPixels: Int,
    modifier: Modifier = Modifier,
    fallback: @Composable (Modifier) -> Unit,
) {
    val context = LocalContext.current
    var document by remember { mutableStateOf<AsyncData<FormattedDocument?>>(AsyncData.Uninitialized) }
    LaunchedEffect(localMedia?.uri, kind) {
        val uri = localMedia?.uri ?: return@LaunchedEffect
        document = AsyncData.Loading()
        document = AsyncData.Success(
            withContext(Dispatchers.IO) {
                runCatchingExceptions {
                    context.contentResolver.openInputStream(uri)?.use { parser.parse(kind, it) }
                }.getOrNull()
            }
        )
    }
    val loadedDocument = document
    val formattedDocument = loadedDocument.dataOrNull()
    when {
        formattedDocument != null -> FormattedDocumentPage(
            document = formattedDocument,
            bottomPaddingInPixels = bottomPaddingInPixels,
            modifier = modifier,
        )
        loadedDocument is AsyncData.Success -> fallback(modifier)
        else -> Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    }
}

@Composable
private fun FormattedDocumentPage(
    document: FormattedDocument,
    bottomPaddingInPixels: Int,
    modifier: Modifier = Modifier,
) {
    val bottomPadding = with(LocalDensity.current) { bottomPaddingInPixels.toDp() }
    // Always light, like the page of a document, whatever the viewer's dark theme.
    ElementTheme(theme = Theme.Light, applySystemBarsUpdate = false) {
        val pageModifier = modifier
            .fillMaxSize()
            .background(DocumentBackground)
        when (document) {
            is FormattedDocument.Markdown -> MarkdownPage(
                document = document,
                topPadding = topAppBarHeight,
                bottomPadding = bottomPadding,
                modifier = pageModifier,
            )
            is FormattedDocument.Table -> DocumentTablePage(
                table = document,
                topPadding = topAppBarHeight,
                bottomPadding = bottomPadding,
                modifier = pageModifier,
            )
            is FormattedDocument.JsonTree -> DocumentJsonTreePage(
                tree = document,
                topPadding = topAppBarHeight,
                bottomPadding = bottomPadding,
                modifier = pageModifier,
            )
        }
    }
}

/**
 * A Markdown file as a list of its blocks, so that only the ones on screen are laid out: a file near the size limit
 * holds thousands of them, too many to lay out at once without freezing the viewer.
 */
@Composable
private fun MarkdownPage(
    document: FormattedDocument.Markdown,
    topPadding: Dp,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val sections = remember(document) { document.node.sections() }
    var linkToConfirm by remember { mutableStateOf<Pair<String, String>?>(null) }
    val onLinkClick: (String, String) -> Unit = { url, text ->
        if (DocumentLink.opensWithoutAsking(url = url, text = text)) {
            runCatchingExceptions { uriHandler.openUri(url) }
        } else {
            linkToConfirm = url to text
        }
    }
    ProvideTextStyle(ElementTheme.typography.fontBodyLgRegular.copy(color = ElementTheme.colors.textPrimary)) {
        LazyColumn(
            modifier = modifier,
            contentPadding = PaddingValues(top = topPadding + 24.dp, bottom = bottomPadding + 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            // The spacing between blocks in a message.
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(sections) { section ->
                Box(
                    modifier = Modifier
                        .widthIn(max = DocumentMaxWidth)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                ) {
                    HtmlMessageContent(node = section, onLinkClick = onLinkClick)
                }
            }
        }
    }
    linkToConfirm?.let { (url, text) ->
        ConfirmationDialog(
            title = stringResource(R.string.leveragers_document_link_confirm_title),
            content = stringResource(
                R.string.leveragers_document_link_confirm_message,
                text.ensureEndsLeftToRight(),
                url.filterDirectionOverrides(),
            ),
            submitText = stringResource(CommonStrings.action_continue),
            onSubmitClick = {
                linkToConfirm = null
                runCatchingExceptions { uriHandler.openUri(url) }
            },
            onDismiss = { linkToConfirm = null },
        )
    }
}

/**
 * The document cut into the items of [MarkdownPage]: one per block, a heading staying with the block above it so that
 * the message view still gives it its extra room above (it gives none to the first block it draws).
 */
internal fun DocumentNode.sections(): ImmutableList<DocumentNode> {
    val sections = mutableListOf<MutableList<BlockNode>>()
    children.forEach { block ->
        if (block is HeaderNode && sections.isNotEmpty()) sections.last().add(block) else sections.add(mutableListOf(block))
    }
    return sections.map { DocumentNode(it.toImmutableList()) }.toImmutableList()
}

/** The app's cream background, as on iOS and Element Web. */
private val DocumentBackground = Color(0xFFFAF8F4)

/** About 46 characters of text a line at most, as on iOS, so that a tablet doesn't stretch the lines. */
private val DocumentMaxWidth = 720.dp

@PreviewsDayNight
@Composable
internal fun FormattedDocumentPagePreview(
    @PreviewParameter(FormattedDocumentPreviewParam::class) document: FormattedDocument,
) = ElementPreview {
    FormattedDocumentPage(document = document, bottomPaddingInPixels = 0)
}

internal class FormattedDocumentPreviewParam : PreviewParameterProvider<FormattedDocument> {
    override val values: Sequence<FormattedDocument>
        get() = sequenceOf(
            FormattedDocument.Markdown(
                DocumentNode(
                    persistentListOf(
                        HeaderNode(level = 1, text = AnnotatedString("Weekly report")),
                        ParagraphNode(AnnotatedString("The agents answered 128 requests this week, 12 more than last week.")),
                        HeaderNode(level = 2, text = AnnotatedString("Next steps")),
                        CodeBlockNode("curl https://example.org/report.json", language = "Bash"),
                    )
                )
            ),
            DelimitedText.table(
                "Agent;State;Requests;Last run\nWriter;Idle;128;Yesterday\nAnalyst;Running;1 024;Today\n" +
                    "Assistant;Waiting for the weekly report from the finance team;7;Last week",
                separator = ';',
            )!!,
            DelimitedText.table("Name,Total\n" + (1..1002).joinToString("\n") { "Row $it,$it €" }, separator = ',')!!,
            JsonDocument.document(
                """{"agent": "Writer", "active": true, "runs": [{"day": "Monday", "requests": 12}, {"day": "Tuesday", "requests": 18}], "owner": null}"""
            )!!,
        )
}
