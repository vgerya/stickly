package com.stickly.app.photo

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import com.stickly.app.platform.ActivityGate
import com.stickly.ui.photo.PhotoServices
import com.stickly.ui.photo.PhotoSource
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Галерея открывается системным выбором фото, камера — приложением камеры: разрешений не нужно. */
class AndroidPhotoServices(private val context: Context, private val gate: ActivityGate) : PhotoServices {
    val store = PhotoStore(context)

    override val hasCamera: Boolean by lazy { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }

    override suspend fun pick(source: PhotoSource, limit: Int): List<String>? = when (source) {
        PhotoSource.GALLERY -> fromGallery(limit)
        PhotoSource.CAMERA -> fromCamera()
    }

    private suspend fun fromGallery(limit: Int): List<String>? {
        val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        val uris = if (limit > 1) {
            val contract = ActivityResultContracts.PickMultipleVisualMedia(limit)
            val answer = gate.open(contract.createIntent(context, request)) ?: return emptyList()
            contract.parseResult(answer.code, answer.data)
        } else {
            val contract = ActivityResultContracts.PickVisualMedia()
            val answer = gate.open(contract.createIntent(context, request)) ?: return emptyList()
            listOfNotNull(contract.parseResult(answer.code, answer.data))
        }
        return import(uris.take(limit))
    }

    private suspend fun fromCamera(): List<String>? {
        val shot = File(File(context.cacheDir, "camera").apply { mkdirs() }, "shot.jpg").apply { delete() }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", shot)
        val answer = gate.open(
            Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION),
        ) ?: return null
        return (if (answer.code == Activity.RESULT_OK) import(listOf(uri)) else emptyList()).also { shot.delete() }
    }

    /** null — ни одной не вышло. */
    suspend fun import(uris: List<Uri>): List<String>? = withContext(Dispatchers.IO) {
        uris.mapNotNull(store::import).takeIf { it.isNotEmpty() || uris.isEmpty() }
    }

    override suspend fun load(name: String, maxSide: Int): ImageBitmap? = withContext(Dispatchers.IO) { store.load(name, maxSide)?.asImageBitmap() }
}
