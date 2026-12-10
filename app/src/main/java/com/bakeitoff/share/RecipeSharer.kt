package com.bakeitoff.share

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.bakeitoff.MainActivity
import com.bakeitoff.R
import com.bakeitoff.data.model.Recipe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Turns a recipe into card images (see RecipeCardRenderer) and opens Android's share sheet
 * with all of them at once, without a caption (the title and link are copied instead). The files live in the app's cache, never in the gallery, and the
 * previous share's files are replaced each time.
 */
object RecipeSharer {

    private const val FOLDER = "shared_recipes"

    suspend fun share(context: Context, recipe: Recipe) {
        val uris = withContext(Dispatchers.Default) {
            val bitmaps = RecipeCardRenderer(context).render(recipe)
            withContext(Dispatchers.IO) { writeImages(context, recipe, bitmaps) }
        }

        // No caption on the images: with several images WhatsApp repeats it on each one. The
        // title is on the first card and the link on the last; title + clickable link go to the
        // clipboard so she can paste them as a single message if she wants.
        val caption = listOfNotNull(recipe.title, recipe.link?.trim()?.takeIf { it.isNotEmpty() }).joinToString("\n")
        context.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText(recipe.title, caption))
        Toast.makeText(context, R.string.legenda_copiada, Toast.LENGTH_LONG).show()

        val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/png"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            // Lets the receiving app read the images, and the share sheet show a preview.
            clipData = ClipData.newRawUri(null, uris.first()).apply {
                uris.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, context.getString(R.string.compartilhar_receita))
        // Bake It Off itself accepts shared images; sending a recipe to itself makes no sense.
        chooser.putExtra(
            Intent.EXTRA_EXCLUDE_COMPONENTS,
            arrayOf(ComponentName(context, MainActivity::class.java))
        )
        if (context !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    private fun writeImages(context: Context, recipe: Recipe, bitmaps: List<Bitmap>): List<Uri> {
        val folder = File(context.cacheDir, FOLDER)
        folder.deleteRecursively()
        folder.mkdirs()

        val baseName = recipe.title
            .lowercase()
            .replace(Regex("[^\\p{L}\\p{N}]+"), "-")
            .trim('-')
            .take(40)
            .ifEmpty { "receita" }

        return bitmaps.mapIndexed { index, bitmap ->
            val file = File(folder, "$baseName-${index + 1}.png")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
    }
}
