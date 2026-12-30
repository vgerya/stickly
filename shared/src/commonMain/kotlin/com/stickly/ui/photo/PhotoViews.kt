package com.stickly.ui.photo

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.stickly.res.Res
import com.stickly.res.photo_camera
import com.stickly.res.photo_close
import com.stickly.res.photo_failed
import com.stickly.res.photo_gallery
import com.stickly.res.photo_number
import com.stickly.res.photo_remove
import com.stickly.res.photo_title
import com.stickly.ui.components.HeaderAction
import com.stickly.ui.components.Island
import com.stickly.ui.components.SettingRow
import com.stickly.ui.theme.SticklyShapes
import com.stickly.ui.theme.SticklySpacing
import com.stickly.ui.theme.SticklyTheme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
private fun rememberPhoto(photos: PhotoServices, name: String, maxSide: Int): ImageBitmap? {
    var picture by remember(photos, name, maxSide) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(photos, name, maxSide) { picture = photos.load(name, maxSide) }
    return picture
}

/** [onClick] == null — часть карточки, нажатие достаётся ей. */
@Composable
private fun PhotoTile(photos: PhotoServices, name: String, size: Dp, label: String?, onClick: (() -> Unit)?) {
    val picture = rememberPhoto(photos, name, with(LocalDensity.current) { size.roundToPx() * 2 })
    Box(
        Modifier.size(size).clip(SticklyShapes.inner).background(SticklyTheme.colors.inset)
            .then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick))
            .then(if (label == null) Modifier else Modifier.semantics { contentDescription = label }),
    ) { if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}

/** Снимки на карточке списка. */
@Composable
fun PhotoStrip(names: List<String>, modifier: Modifier = Modifier) {
    val photos = LocalPhotos.current ?: return
    if (names.isEmpty()) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) { names.take(4).forEach { PhotoTile(photos, it, 52.dp, null, null) } }
}

/** Фото в редакторе: посмотреть, добавить, убрать. */
@Composable
internal fun PhotosIsland(photos: PhotoServices, names: List<String>, onChange: ((List<String>) -> List<String>) -> Unit, onMessage: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val failed = stringResource(Res.string.photo_failed)
    var busy by remember { mutableStateOf(false) }
    var shown by rememberSaveable { mutableStateOf<String?>(null) }
    val room = MAX_PHOTOS - names.size

    fun pick(source: PhotoSource) {
        if (busy) return
        busy = true
        scope.launch {
            val added = try { photos.pick(source, room) } finally { busy = false }
            if (added == null) onMessage(failed) else if (added.isNotEmpty()) onChange { (it + added).take(MAX_PHOTOS) }
        }
    }
    Island {
        if (names.isNotEmpty()) Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(SticklySpacing.l),
            horizontalArrangement = Arrangement.spacedBy(SticklySpacing.s),
        ) {
            names.forEachIndexed { i, name -> PhotoTile(photos, name, 92.dp, stringResource(Res.string.photo_number, i + 1)) { shown = name } }
        }
        if (room > 0) Row(verticalAlignment = Alignment.CenterVertically) {
            SettingRow(
                stringResource(Res.string.photo_title), Modifier.weight(1f), icon = Icons.Rounded.PhotoLibrary,
                stateText = stringResource(Res.string.photo_gallery), onClick = { pick(PhotoSource.GALLERY) },
            )
            if (photos.hasCamera) HeaderAction(
                Icons.Rounded.PhotoCamera, stringResource(Res.string.photo_camera), { pick(PhotoSource.CAMERA) }, Modifier.padding(end = SticklySpacing.s),
            )
        }
    }
    shown?.takeIf { it in names }?.let { name ->
        PhotoViewer(photos, name, onRemove = { shown = null; onChange { it - name } }, onDismiss = { shown = null })
    }
}

@Composable
private fun PhotoViewer(photos: PhotoServices, name: String, onRemove: () -> Unit, onDismiss: () -> Unit) {
    val picture = rememberPhoto(photos, name, 1600)
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (picture != null) Image(picture, stringResource(Res.string.photo_title), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            Row(Modifier.fillMaxWidth().padding(SticklySpacing.s), horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton(onDismiss, Modifier.clip(SticklyShapes.button).background(Color.Black.copy(alpha = 0.5f))) {
                    Icon(Icons.Rounded.Close, stringResource(Res.string.photo_close), tint = Color.White)
                }
                IconButton(onRemove, Modifier.clip(SticklyShapes.button).background(Color.Black.copy(alpha = 0.5f))) {
                    Icon(Icons.Rounded.Delete, stringResource(Res.string.photo_remove), tint = Color.White)
                }
            }
        }
    }
}
