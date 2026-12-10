package com.bakeitoff.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import com.bakeitoff.R
import com.bakeitoff.data.model.Recipe
import com.bakeitoff.data.model.displayText

/**
 * Draws a recipe as a series of portrait cards (1080 wide, 9:16 by default — see chooseHeight) to share
 * as images. Text keeps a fixed, readable size: when a recipe is long it flows onto more cards
 * instead of shrinking. Ingredients and steps are never split across cards unless one alone is
 * taller than a whole card.
 */
class RecipeCardRenderer(private val context: Context) {

    fun render(recipe: Recipe): List<Bitmap> {
        // A block taller than the smallest card is cut into line ranges up front, so every
        // candidate height below can hold each piece.
        val blocks = buildBlocks(recipe).flatMap {
            if (it is TextBlock) it.split(contentCapacity(MIN_HEIGHT, firstPage = false) - 120) else listOf(it)
        }
        val height = chooseHeight(blocks)
        val pages = paginate(blocks, height) ?: error("A receita não coube nos cartões")
        return pages.mapIndexed { index, page -> drawPage(recipe, page, index, pages.size, height) }
    }

    // Picks one height for all of a recipe's cards. If the 9:16 size would leave a nearly empty
    // last card, cards may stretch up to a tall phone's shape to save that card; then the
    // height shrinks to the least that still fits, so content spreads evenly with no empty
    // space at the bottom. A short recipe ends up as a single card just tall enough for it.
    private fun chooseHeight(blocks: List<Block>): Int {
        val baseCount = paginate(blocks, BASE_HEIGHT)?.size ?: Int.MAX_VALUE
        val tallCount = paginate(blocks, MAX_HEIGHT)?.size ?: Int.MAX_VALUE
        val target = minOf(baseCount, tallCount)
        if (target == Int.MAX_VALUE) return MAX_HEIGHT

        var low = MIN_HEIGHT
        var high = if (target == baseCount) BASE_HEIGHT else MAX_HEIGHT
        while (high - low > 10) {
            val mid = (low + high) / 2
            val count = paginate(blocks, mid)?.size
            if (count != null && count <= target) high = mid else low = mid
        }
        return high
    }

    // ---------- Layout constants (px on a 1080 px wide card) ----------

    private companion object {
        const val WIDTH = 1080
        // Card heights: 9:16 is the default; cards may stretch to a tall phone's 9:19.5 to save a
        // card, and never get shorter than 4:5.
        const val BASE_HEIGHT = 1920
        const val MAX_HEIGHT = 2340
        const val MIN_HEIGHT = 1350
        const val MARGIN = 80
        const val CONTENT_WIDTH = WIDTH - 2 * MARGIN
        const val FIRST_PAGE_TOP = 80
        // Below the running title; the first block's own top gap supplies the spacing.
        const val OTHER_PAGE_TOP = 140
        const val FOOTER_SPACE = 140

        const val BULLET_INDENT = 48
        const val STEP_INDENT = 92
        const val STEP_CIRCLE = 64
        const val CARD_PADDING = 28
        const val HERO_PADDING = 48
        const val MAX_TAGS = 6

        // Palette — same pastel purple/pink as the app.
        const val COLOR_BACKGROUND = 0xFFFAF8FF.toInt()
        const val COLOR_TEXT = 0xFF1B1B21.toInt()
        const val COLOR_TEXT_SECONDARY = 0xFF44464F.toInt()
        const val COLOR_PRIMARY = 0xFF475D92.toInt()
        const val COLOR_PINK = 0xFFF5CFE4.toInt()
        const val COLOR_PINK_STRONG = 0xFFD987B5.toInt()
        const val COLOR_PURPLE = 0xFFD6DCF2.toInt()
        const val COLOR_CARD = 0xFFF0F2F7.toInt()
        const val COLOR_CHIP = 0xCCFFFFFF.toInt()
    }

    private val bodyPaint = textPaint(40f, COLOR_TEXT)
    private val boldBodyPaint = textPaint(40f, COLOR_PRIMARY, Typeface.DEFAULT_BOLD)
    private val titlePaint = textPaint(66f, COLOR_TEXT, Typeface.DEFAULT_BOLD)
    private val metaPaint = textPaint(36f, COLOR_TEXT_SECONDARY)
    private val sectionPaint = textPaint(50f, COLOR_PRIMARY, Typeface.DEFAULT_BOLD)
    private val chipPaint = textPaint(32f, COLOR_PRIMARY, Typeface.create(Typeface.DEFAULT, Typeface.BOLD))
    private val stepNumberPaint = textPaint(34f, COLOR_PRIMARY, Typeface.DEFAULT_BOLD).apply {
        textAlign = Paint.Align.CENTER
    }
    private val footerPaint = textPaint(30f, COLOR_PRIMARY, Typeface.DEFAULT_BOLD)
    private val pageNumberPaint = textPaint(30f, COLOR_TEXT_SECONDARY).apply { textAlign = Paint.Align.RIGHT }
    private val runningTitlePaint = textPaint(32f, COLOR_TEXT_SECONDARY, Typeface.DEFAULT_BOLD)
    private val linkPaint = textPaint(32f, COLOR_TEXT_SECONDARY)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun textPaint(size: Float, color: Int, typeface: Typeface = Typeface.DEFAULT) =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            this.typeface = typeface
        }

    private fun layout(text: CharSequence, paint: TextPaint, width: Int, spacing: Float = 1.2f): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, spacing)
            .setIncludePad(false)
            .build()

    // ---------- Blocks ----------

    private enum class Kind { SECTION, SUBSECTION, INGREDIENT, STEP, TIP, LINK }

    private sealed interface Block {
        val height: Int
        // The section this block belongs to, so a card that starts mid-section can repeat its name.
        val section: String?
        // Headers stay on the same card as the block after them.
        val keepWithNext: Boolean get() = false
        fun draw(canvas: Canvas, top: Int)
    }

    private inner class HeroBlock(recipe: Recipe) : Block {
        private val innerWidth = CONTENT_WIDTH - 2 * HERO_PADDING
        private val title = layout(recipe.title, titlePaint, innerWidth, 1.1f)
        private val meta = recipe.prepTime.takeIf { it.isNotBlank() }
            ?.let { layout("⏱️ $it", metaPaint, innerWidth) }
        // A long tag list would take half the card; the first few say enough.
        private val chips = ChipRows(recipe.tags.filter { it.isNotBlank() }.take(MAX_TAGS), innerWidth)
        override val section: String? = null
        override val height: Int = HERO_PADDING + title.height +
            (meta?.let { 20 + it.height } ?: 0) +
            (if (chips.height > 0) 28 + chips.height else 0) + HERO_PADDING + 40

        override fun draw(canvas: Canvas, top: Int) {
            val boxBottom = top + height - 40
            fillPaint.shader = LinearGradient(
                MARGIN.toFloat(), top.toFloat(), (WIDTH - MARGIN).toFloat(), boxBottom.toFloat(),
                COLOR_PINK, COLOR_PURPLE, Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(RectF(MARGIN.toFloat(), top.toFloat(), (WIDTH - MARGIN).toFloat(), boxBottom.toFloat()), 48f, 48f, fillPaint)
            fillPaint.shader = null

            var y = top + HERO_PADDING
            val x = MARGIN + HERO_PADDING
            drawLayout(canvas, title, x, y); y += title.height
            meta?.let { y += 20; drawLayout(canvas, it, x, y); y += it.height }
            if (chips.height > 0) { y += 28; chips.draw(canvas, x, y) }
        }
    }

    private inner class ChipRows(private val tags: List<String>, private val maxWidth: Int) {
        private val chipHeight = 64
        private val hPad = 28
        private val gap = 16
        private val positions = mutableListOf<Triple<String, Int, Int>>() // tag, x, row
        val height: Int

        init {
            var x = 0
            var row = 0
            tags.forEach { tag ->
                val w = (chipPaint.measureText(tag) + 2 * hPad).toInt().coerceAtMost(maxWidth)
                if (x > 0 && x + w > maxWidth) { x = 0; row++ }
                positions += Triple(tag, x, row)
                x += w + gap
            }
            height = if (tags.isEmpty()) 0 else (row + 1) * chipHeight + row * gap
        }

        fun draw(canvas: Canvas, left: Int, top: Int) {
            positions.forEach { (tag, x, row) ->
                val label = TextUtils.ellipsize(tag, chipPaint, (maxWidth - 2 * hPad).toFloat(), TextUtils.TruncateAt.END).toString()
                val w = chipPaint.measureText(label) + 2 * hPad
                val l = (left + x).toFloat()
                val t = (top + row * (chipHeight + gap)).toFloat()
                fillPaint.color = COLOR_CHIP
                canvas.drawRoundRect(RectF(l, t, l + w, t + chipHeight), chipHeight / 2f, chipHeight / 2f, fillPaint)
                val baseline = t + chipHeight / 2f - (chipPaint.ascent() + chipPaint.descent()) / 2f
                canvas.drawText(label, l + hPad, baseline, chipPaint)
            }
        }
    }

    // A text block that can be cut into line ranges when one item alone is taller than a card.
    private inner class TextBlock(
        val kind: Kind,
        private val text: StaticLayout,
        override val section: String?,
        private val indent: Int = 0,
        private val number: Int? = null,
        private val fromLine: Int = 0,
        private val toLine: Int = text.lineCount
    ) : Block {
        private val gapTop = when (kind) {
            Kind.SECTION -> 32
            Kind.SUBSECTION -> 22
            Kind.INGREDIENT -> 8
            Kind.STEP -> 20
            Kind.TIP -> 16
            Kind.LINK -> 44
        }
        private val gapBottom = when (kind) {
            Kind.SECTION -> 18
            Kind.SUBSECTION -> 4
            else -> 0
        }
        private val cardPad = if (kind == Kind.TIP) CARD_PADDING else 0
        private val textHeight = text.getLineTop(toLine) - text.getLineTop(fromLine)
        private val minHeight = if (kind == Kind.STEP && fromLine == 0) STEP_CIRCLE else 0

        override val keepWithNext = kind == Kind.SECTION || kind == Kind.SUBSECTION
        override val height = gapTop + maxOf(textHeight + 2 * cardPad, minHeight) + gapBottom

        fun split(maxHeight: Int): List<TextBlock> {
            if (height <= maxHeight) return listOf(this)
            val pieces = mutableListOf<TextBlock>()
            var start = fromLine
            while (start < toLine) {
                var end = start + 1
                while (end < toLine &&
                    gapTop + text.getLineTop(end + 1) - text.getLineTop(start) + 2 * cardPad + gapBottom <= maxHeight
                ) end++
                pieces += TextBlock(kind, text, section, indent, number, start, end)
                start = end
            }
            return pieces
        }

        override fun draw(canvas: Canvas, top: Int) {
            val y = top + gapTop
            if (kind == Kind.TIP) {
                fillPaint.color = COLOR_CARD
                canvas.drawRoundRect(
                    RectF(MARGIN.toFloat(), y.toFloat(), (WIDTH - MARGIN).toFloat(), (y + textHeight + 2 * cardPad).toFloat()),
                    32f, 32f, fillPaint
                )
            }
            if (fromLine == 0) drawMarker(canvas, y)
            if (kind == Kind.SECTION) {
                fillPaint.color = COLOR_PINK
                val underline = y + textHeight + 6f
                canvas.drawRoundRect(RectF(MARGIN.toFloat(), underline, MARGIN + 120f, underline + 10f), 5f, 5f, fillPaint)
            }
            canvas.save()
            val textX = MARGIN + indent + cardPad
            val textY = y + cardPad
            canvas.translate(textX.toFloat(), (textY - text.getLineTop(fromLine)).toFloat())
            canvas.clipRect(0, text.getLineTop(fromLine), text.width, text.getLineTop(toLine))
            text.draw(canvas)
            canvas.restore()
        }

        private fun drawMarker(canvas: Canvas, y: Int) {
            when (kind) {
                Kind.INGREDIENT -> {
                    fillPaint.color = COLOR_PINK_STRONG
                    // Roughly the middle of the lowercase letters on the first line.
                    val firstLineMiddle = y + text.getLineBaseline(0) - bodyPaint.textSize * 0.3f
                    canvas.drawCircle(MARGIN + 12f, firstLineMiddle, 9f, fillPaint)
                }
                Kind.STEP -> {
                    fillPaint.color = COLOR_PURPLE
                    val cx = MARGIN + STEP_CIRCLE / 2f
                    val cy = y + STEP_CIRCLE / 2f - 4f
                    canvas.drawCircle(cx, cy, STEP_CIRCLE / 2f, fillPaint)
                    val baseline = cy - (stepNumberPaint.ascent() + stepNumberPaint.descent()) / 2f
                    canvas.drawText(number.toString(), cx, baseline, stepNumberPaint)
                }
                else -> {}
            }
        }
    }

    private fun buildBlocks(recipe: Recipe): List<Block> {
        val blocks = mutableListOf<Block>(HeroBlock(recipe))

        val ingredientsTitle = context.getString(R.string.ingredientes)
        val ingredients = recipe.ingredients.filter { it.displayText().isNotBlank() }
        if (ingredients.isNotEmpty()) {
            blocks += TextBlock(Kind.SECTION, layout(ingredientsTitle, sectionPaint, CONTENT_WIDTH), ingredientsTitle)
            ingredients.groupBy { it.section?.trim().orEmpty() }.forEach { (section, list) ->
                if (section.isNotEmpty()) {
                    blocks += TextBlock(Kind.SUBSECTION, layout(section, boldBodyPaint, CONTENT_WIDTH), ingredientsTitle)
                }
                list.forEach { ingredient ->
                    // The AI sometimes writes a section as an ingredient line ("Massa:").
                    val heading = ingredient.asHeading()
                    if (heading != null) {
                        blocks += TextBlock(Kind.SUBSECTION, layout(heading, boldBodyPaint, CONTENT_WIDTH), ingredientsTitle)
                        return@forEach
                    }
                    blocks += TextBlock(
                        Kind.INGREDIENT,
                        layout(ingredient.displayText(), bodyPaint, CONTENT_WIDTH - BULLET_INDENT),
                        ingredientsTitle,
                        indent = BULLET_INDENT
                    )
                }
            }
        }

        val stepsTitle = context.getString(R.string.modo_de_preparo)
        val steps = recipe.steps.filter { it.isNotBlank() }
        if (steps.isNotEmpty()) {
            blocks += TextBlock(Kind.SECTION, layout(stepsTitle, sectionPaint, CONTENT_WIDTH), stepsTitle)
            steps.forEachIndexed { index, step ->
                blocks += TextBlock(
                    Kind.STEP,
                    layout(step.trim(), bodyPaint, CONTENT_WIDTH - STEP_INDENT),
                    stepsTitle,
                    indent = STEP_INDENT,
                    number = index + 1
                )
            }
        }

        val tipsTitle = context.getString(R.string.dicas_compartilhar)
        val tips = recipe.videoTips.mapNotNull { (it.text as String?)?.trim()?.takeIf(String::isNotEmpty) }
        if (tips.isNotEmpty()) {
            blocks += TextBlock(Kind.SECTION, layout(tipsTitle, sectionPaint, CONTENT_WIDTH), tipsTitle)
            tips.forEach { tip ->
                blocks += TextBlock(
                    Kind.TIP,
                    layout("💡 $tip", bodyPaint, CONTENT_WIDTH - 2 * CARD_PADDING),
                    tipsTitle
                )
            }
        }

        // The images go out without a caption (WhatsApp repeats it on every image), so the
        // original link is written at the end — whoever gets only the images still has it.
        val link = (recipe.link as String?)?.trim()?.takeIf { it.isNotEmpty() }
        if (link != null) {
            blocks += TextBlock(Kind.LINK, layout("🔗 $link", linkPaint, CONTENT_WIDTH), section = null)
        }
        return blocks
    }

    private fun com.bakeitoff.data.model.Ingredient.asHeading(): String? {
        val text = displayText().trim()
        val hasAmount = !(quantity as String?).isNullOrBlank() || !(unit as String?).isNullOrBlank()
        return if (!hasAmount && text.endsWith(":") && text.length > 1) text.dropLast(1).trim() else null
    }

    // ---------- Pagination ----------

    private fun contentCapacity(height: Int, firstPage: Boolean) =
        height - FOOTER_SPACE - if (firstPage) FIRST_PAGE_TOP else OTHER_PAGE_TOP

    // Fills cards in order. Returns null when some block can't fit even on an empty card.
    private fun paginate(blocks: List<Block>, height: Int): List<List<Block>>? {
        val pages = mutableListOf<MutableList<Block>>(mutableListOf())
        var used = 0
        fun capacity() = contentCapacity(height, firstPage = pages.size == 1)
        fun newPage() { pages += mutableListOf<Block>(); used = 0 }

        var i = 0
        while (i < blocks.size) {
            val block = blocks[i]
            // A header needs room for itself and the block that follows it.
            val needed = if (block.keepWithNext && i + 1 < blocks.size) block.height + blocks[i + 1].height else block.height
            if (used > 0 && used + needed > capacity()) {
                newPage()
                // Card starting in the middle of a section: repeat the section name.
                val section = block.section
                if (section != null && !(block is TextBlock && block.kind == Kind.SECTION)) {
                    val header = TextBlock(
                        Kind.SECTION,
                        layout(context.getString(R.string.secao_continuacao, section), sectionPaint, CONTENT_WIDTH),
                        section
                    )
                    pages.last() += header
                    used += header.height
                }
            }
            pages.last() += block
            used += block.height
            if (used > capacity()) return null
            i++
        }
        return pages
    }

    // ---------- Drawing ----------

    private fun drawPage(recipe: Recipe, blocks: List<Block>, index: Int, total: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(COLOR_BACKGROUND)

        var y = if (index == 0) FIRST_PAGE_TOP else OTHER_PAGE_TOP
        if (index > 0) {
            // Running title so each card makes sense on its own.
            val title = TextUtils.ellipsize(recipe.title, runningTitlePaint, CONTENT_WIDTH.toFloat(), TextUtils.TruncateAt.END)
            canvas.drawText(title.toString(), MARGIN.toFloat(), 96f, runningTitlePaint)
            fillPaint.color = COLOR_PINK
            canvas.drawRoundRect(RectF(MARGIN.toFloat(), 120f, (WIDTH - MARGIN).toFloat(), 124f), 2f, 2f, fillPaint)
        }
        blocks.forEach { block ->
            block.draw(canvas, y)
            y += block.height
        }

        val footerBaseline = height - 64f
        fillPaint.color = COLOR_PINK
        canvas.drawRoundRect(RectF(MARGIN.toFloat(), height - 120f, (WIDTH - MARGIN).toFloat(), height - 116f), 2f, 2f, fillPaint)
        canvas.drawText(context.getString(R.string.assinatura_compartilhar), MARGIN.toFloat(), footerBaseline, footerPaint)
        if (total > 1) {
            canvas.drawText("${index + 1} / $total", (WIDTH - MARGIN).toFloat(), footerBaseline, pageNumberPaint)
        }
        return bitmap
    }

    private fun drawLayout(canvas: Canvas, layout: StaticLayout, x: Int, y: Int) {
        canvas.save()
        canvas.translate(x.toFloat(), y.toFloat())
        layout.draw(canvas)
        canvas.restore()
    }
}
