package com.stickly.app.platform

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import com.stickly.app.photo.PhotoStore
import com.stickly.ui.DeepLink
import com.stickly.ui.NewDraft
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShareAndPhotoTest {
    private val app = RuntimeEnvironment.getApplication()
    private fun send(text: String?, subject: String? = null, stream: Uri? = null) = SharedContent.of(
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_STREAM, stream), app.packageName,
    )

    @Test fun `короткий текст — дело, ссылка — заметка`() {
        assertEquals(NewDraft("Завтра в 9 к врачу"), send("Завтра в 9 к врачу")?.draft(emptyList()))
        assertEquals(NewDraft("Рецепт борща", "https://site.ua/borsch"), send("https://site.ua/borsch", "Рецепт борща")?.draft(emptyList()))
        assertEquals(NewDraft("", "https://site.ua"), send("https://site.ua")?.draft(emptyList()))
        assertEquals("Рецепт", send("Рецепт\nhttps://site.ua")?.draft(emptyList())?.text)
        assertNull(send(null))
        assertNull(SharedContent.of(Intent(Intent.ACTION_MAIN), app.packageName))
    }

    @Test fun `чужой доступ к файлам приложения не проходит`() {
        assertNull(send(null, stream = Uri.parse("file:///data/user_de/0/com.stickly.app/databases/stickly.db")))
        assertNull(send(null, stream = Uri.parse("content://com.stickly.app.files/camera/shot.jpg")))
        assertEquals(1, send(null, stream = Uri.parse("content://media/external/images/media/1"))?.pictures?.size)
    }

    @Test fun `черновик переживает пересоздание экрана`() {
        val link = DeepLink.New(5, NewDraft("Дело", "Заметка", listOf("a.jpg"), listen = true))
        assertEquals(link, Intents.deepLink(Intents.activityIntent(app, link)))
    }

    @Test fun `фото уменьшается, копируется и убирается, когда не нужно`() {
        val store = PhotoStore(app)
        val source = Uri.parse("content://pictures/1")
        val bytes = ByteArrayOutputStream().also { Bitmap.createBitmap(4000, 3000, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
        shadowOf(app.contentResolver).registerInputStreamSupplier(source) { ByteArrayInputStream(bytes) }
        val name = assertNotNull(store.import(source))
        assertEquals(1600 to 1200, store.load(name, 5000)!!.run { width to height })
        assertTrue(store.load(name, 200)!!.width <= 200)
        assertNull(store.load("../databases/stickly.db", 200))
        val file = File(File(app.createDeviceProtectedStorageContext().filesDir, "photos"), name)
        store.clean(emptySet())
        assertTrue(file.isFile) // сутки на «Отменить»
        store.clean(setOf(name), now = System.currentTimeMillis() + 3 * 86_400_000L)
        assertTrue(file.isFile)
        store.clean(emptySet(), now = System.currentTimeMillis() + 3 * 86_400_000L)
        assertTrue(!file.exists())
        shadowOf(app.contentResolver).registerInputStreamSupplier(source) { ByteArrayInputStream("не картинка".toByteArray()) }
        assertNull(store.import(source))
    }
}
