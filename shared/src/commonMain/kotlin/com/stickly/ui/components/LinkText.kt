package com.stickly.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.stickly.res.Res
import com.stickly.res.link_open
import com.stickly.ui.format.findLinks
import com.stickly.ui.format.linkLabel
import com.stickly.ui.theme.SticklyShapes
import com.stickly.ui.theme.SticklySizes
import com.stickly.ui.theme.SticklyTheme
import org.jetbrains.compose.resources.stringResource

/** Браузера может не быть — это не повод падать. Чужих схем здесь быть не может: их отсеивает [findLinks]. */
private fun UriHandler.openSafely(url: String) {
    try { openUri(url) } catch (_: Exception) { }
}

/** Текст, в котором нажимаются ссылки http(s); нажатие мимо них достаётся родителю. */
@Composable
private fun linkified(text: String, linkColor: Color): AnnotatedString {
    val handler = LocalUriHandler.current
    return remember(text, linkColor, handler) {
        val links = findLinks(text)
        if (links.isEmpty()) AnnotatedString(text) else buildAnnotatedString {
            append(text)
            val styles = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
            links.forEach { link -> addLink(LinkAnnotation.Url(link.url, styles) { handler.openSafely(link.url) }, link.start, link.end) }
        }
    }
}

/** Заметка на карточке: ссылки открываются, нажатие мимо них открывает карточку. */
@Composable
internal fun NoteText(notes: String, color: Color, linkColor: Color, maxLines: Int) {
    val usual = LocalViewConfiguration.current
    // Обычная зона касания 48dp у ссылки накрыла бы соседние строки, и карточка не открывалась бы.
    val tight = remember(usual) {
        object : ViewConfiguration by usual { override val minimumTouchTargetSize = DpSize(48.dp, 32.dp) }
    }
    CompositionLocalProvider(LocalViewConfiguration provides tight) {
        Text(linkified(notes, linkColor), style = MaterialTheme.typography.bodyMedium, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/** Чип найденной ссылки под полем заметки. */
@Composable
fun LinkChip(url: String, modifier: Modifier = Modifier) {
    val handler = LocalUriHandler.current
    val label = linkLabel(url)
    val spoken = stringResource(Res.string.link_open, label)
    val color = MaterialTheme.colorScheme.primary
    Row(
        modifier.heightIn(min = SticklySizes.touch).clip(SticklyShapes.button).background(SticklyTheme.colors.inset)
            .clickable(role = Role.Button) { handler.openSafely(url) }.semantics { contentDescription = spoken }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Link, null, Modifier.size(18.dp), tint = color)
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
