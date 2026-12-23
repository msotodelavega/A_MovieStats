package com.movistat.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.drawable.toBitmap
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.movistat.app.MovieEntry
import com.movistat.app.R
import com.movistat.app.ratingText
import java.io.File

/** Tarjeta de 1080×1350 para compartir una película: póster, nota, reseña y el logo de MovieStats. */
object ShareCard {
    private const val W = 1080
    private const val H = 1350

    private suspend fun loadPoster(ctx: Context, path: String?, loader: ImageLoader? = null): Bitmap? {
        if (path == null) return null
        val req = ImageRequest.Builder(ctx)
            .data(if (path.startsWith("http")) path else File(path))
            .allowHardware(false)
            .build()
        val r = (loader ?: ImageLoader(ctx)).execute(req)
        return (r as? SuccessResult)?.drawable?.toBitmap()
    }

    suspend fun render(ctx: Context, e: MovieEntry): Bitmap {
        val m = e.movie
        val poster = loadPoster(ctx, m.posterPath)
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, H.toFloat(), Color.parseColor("#1B1B27"), Color.parseColor("#0E0E14"), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), bg)

        // Póster
        val pw = 400f
        val ph = 600f
        val px = 70f
        val py = 90f
        val rect = RectF(px, py, px + pw, py + ph)
        if (poster != null) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val scale = maxOf(pw / poster.width, ph / poster.height)
            val sw = pw / scale
            val sh = ph / scale
            val sx = (poster.width - sw) / 2f
            val sy = (poster.height - sh) / 2f
            c.save()
            val path = android.graphics.Path().apply { addRoundRect(rect, 24f, 24f, android.graphics.Path.Direction.CW) }
            c.clipPath(path)
            c.drawBitmap(poster, android.graphics.Rect(sx.toInt(), sy.toInt(), (sx + sw).toInt(), (sy + sh).toInt()), rect, p)
            c.restore()
        } else {
            c.drawRoundRect(rect, 24f, 24f, Paint().apply { color = Color.parseColor("#2A2A38") })
        }

        val tx = px + pw + 50f
        val tw = (W - tx - 70f).toInt()
        fun layout(text: String, size: Float, color: Int, bold: Boolean, lines: Int, width: Int = tw): StaticLayout {
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = size
                this.color = color
                typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
            return StaticLayout.Builder.obtain(text, 0, text.length, tp, width)
                .setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.1f).build()
        }
        var y = py
        fun draw(l: StaticLayout, gap: Float) {
            c.save(); c.translate(tx, y); l.draw(c); c.restore(); y += l.height + gap
        }
        draw(layout(m.title, 64f, Color.WHITE, true, 4), 14f)
        val sub = listOfNotNull(m.year?.toString(), m.director.takeIf { it.isNotBlank() }?.substringBefore(",")).joinToString(" · ")
        if (sub.isNotBlank()) draw(layout(sub, 34f, Color.parseColor("#B8B8C6"), false, 2), 26f)
        if (m.rating > 0) {
            val full = m.rating / 2
            val half = m.rating % 2 == 1
            val stars = "★".repeat(full) + (if (half) "½" else "")
            draw(layout("$stars  ${ratingText(m.rating)}/5", 54f, Color.parseColor("#FFB020"), true, 1), 20f)
        }
        if (m.genres.isNotBlank()) draw(layout(m.genres, 30f, Color.parseColor("#B8B8C6"), false, 2), 0f)

        // Reseña
        if (m.review.isNotBlank()) {
            val ry = py + ph + 60f
            val l = layout("“" + m.review.trim() + "”", 40f, Color.parseColor("#E8E8F0"), false, 8, W - 140)
            c.save(); c.translate(70f, ry); l.draw(c); c.restore()
        }

        // Pie con el logo
        val logo = ContextCompat.getDrawable(ctx, R.drawable.ic_launcher_foreground)
        val ls = 150
        val lx = 60
        val ly = H - ls - 40
        val white = Paint().apply { color = Color.WHITE }
        c.drawRoundRect(RectF(lx.toFloat() + 22f, ly + 22f, (lx + ls - 22).toFloat(), (ly + ls - 22).toFloat()), 26f, 26f, white)
        logo?.setBounds(lx, ly, lx + ls, ly + ls)
        logo?.draw(c)
        val brand = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 50f; color = Color.WHITE; typeface = Typeface.DEFAULT_BOLD }
        c.drawText("MovieStats", (lx + ls + 10).toFloat(), ly + ls / 2f + 18f, brand)
        return bmp
    }

    suspend fun share(ctx: Context, e: MovieEntry) {
        val bmp = render(ctx, e)
        val dir = File(ctx.cacheDir, "shared").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, "movistats-${e.movie.id}.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        val text = buildString {
            append(e.movie.title)
            e.movie.year?.let { append(" ($it)") }
            if (e.movie.rating > 0) append(" · ★ ${ratingText(e.movie.rating)}/5")
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "Compartir película").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private const val GW = 1080
    private const val GH = 1920
    private const val PER_PAGE = 9
    /** WhatsApp permite subir hasta 30 imágenes de una vez a un estado. */
    const val MAX_IMAGES = 30

    /** Cuántas películas caben en la galería en cuadrícula (9 por imagen, hasta 30 imágenes). */
    const val MAX_GRID_MOVIES = PER_PAGE * MAX_IMAGES

    private fun paintText(size: Float, color: Int, bold: Boolean = false, italic: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = Typeface.create(Typeface.DEFAULT, when { bold && italic -> Typeface.BOLD_ITALIC; bold -> Typeface.BOLD; italic -> Typeface.ITALIC; else -> Typeface.NORMAL })
    }

    private fun textBlock(text: String, size: Float, color: Int, width: Int, lines: Int, bold: Boolean = false, italic: Boolean = false): StaticLayout {
        val tp = paintText(size, color, bold, italic)
        return StaticLayout.Builder.obtain(text, 0, text.length, tp, width.coerceAtLeast(10))
            .setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.08f).build()
    }

    private fun Canvas.drawBlock(l: StaticLayout, x: Float, y: Float) {
        save(); translate(x, y); l.draw(this); restore()
    }

    private val GOLD = Color.parseColor("#FFB020")
    private val MUTED = Color.parseColor("#C4C4D2")

    private fun drawBackground(c: Canvas, poster: Bitmap?) {
        c.drawRect(0f, 0f, GW.toFloat(), GH.toFloat(), Paint().apply { color = Color.parseColor("#0E0E14") })
        if (poster != null) {
            // Póster reducido y estirado: queda un fondo difuminado con los colores de la película.
            val tiny = Bitmap.createScaledBitmap(poster, 18, 28, true)
            c.drawBitmap(tiny, null, RectF(0f, 0f, GW.toFloat(), GH.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        c.drawRect(
            0f, 0f, GW.toFloat(), GH.toFloat(),
            Paint().apply {
                shader = LinearGradient(
                    0f, 0f, 0f, GH.toFloat(),
                    intArrayOf(Color.parseColor("#CC0E0E14"), Color.parseColor("#E60E0E14"), Color.parseColor("#F20E0E14")),
                    null, Shader.TileMode.CLAMP,
                )
            },
        )
        // Marco dorado
        c.drawRoundRect(
            RectF(28f, 28f, GW - 28f, GH - 28f), 54f, 54f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5f; color = Color.parseColor("#B3FFB020") },
        )
    }

    /** Dibuja un póster con borde y, encima, su título, año y nota sobre un degradado. */
    private fun drawCell(c: Canvas, poster: Bitmap?, rect: RectF, e: MovieEntry, overlay: Boolean = true) {
        val m = e.movie
        val w = rect.width()
        val radius = (w * 0.06f).coerceIn(16f, 36f)
        val clip = android.graphics.Path().apply { addRoundRect(rect, radius, radius, android.graphics.Path.Direction.CW) }
        c.save()
        c.clipPath(clip)
        if (poster != null) {
            val scale = maxOf(rect.width() / poster.width, rect.height() / poster.height)
            val sw = rect.width() / scale
            val sh = rect.height() / scale
            val sx = (poster.width - sw) / 2f
            val sy = (poster.height - sh) / 2f
            c.drawBitmap(poster, android.graphics.Rect(sx.toInt(), sy.toInt(), (sx + sw).toInt(), (sy + sh).toInt()), rect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        } else {
            c.drawRect(rect, Paint().apply { color = Color.parseColor("#2A2A38") })
        }
        if (overlay) {
            val band = rect.height() * 0.42f
            c.drawRect(
                rect.left, rect.bottom - band, rect.right, rect.bottom,
                Paint().apply {
                    shader = LinearGradient(0f, rect.bottom - band, 0f, rect.bottom, Color.TRANSPARENT, Color.parseColor("#F2000000"), Shader.TileMode.CLAMP)
                },
            )
            val pad = w * 0.06f
            val tw = (w - pad * 2).toInt()
            val line2 = listOfNotNull(m.year?.toString(), if (m.rating > 0) "★ ${ratingText(m.rating)}" else null).joinToString("  ·  ")
            val l2 = if (line2.isNotBlank()) textBlock(line2, w * 0.082f, GOLD, tw, 1, bold = true) else null
            val l1 = textBlock(m.title, w * 0.1f, Color.WHITE, tw, 2, bold = true)
            var y = rect.bottom - pad - (l2?.height ?: 0) - l1.height - 6f
            c.drawBlock(l1, rect.left + pad, y)
            y += l1.height + 6f
            l2?.let { c.drawBlock(it, rect.left + pad, y) }
        }
        c.restore()
        c.drawRoundRect(
            rect, radius, radius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = Color.parseColor("#55FFFFFF") },
        )
    }

    /** Repartición equilibrada: 10 películas → 5 + 5 en vez de 9 + 1. */
    private fun balancedPages(list: List<MovieEntry>): List<List<MovieEntry>> {
        if (list.isEmpty()) return emptyList()
        val pages = (list.size + PER_PAGE - 1) / PER_PAGE
        val base = list.size / pages
        val extra = list.size % pages
        var from = 0
        return (0 until pages).map { i ->
            val size = base + if (i < extra) 1 else 0
            list.subList(from, from + size).also { from += size }
        }
    }

    /**
     * Una imagen vertical (9:16, como los estados de WhatsApp e Instagram). La distribución se adapta
     * a cuántas películas lleva: 1 grande con su reseña, 2-3 en tarjetas con datos, 4 en 2×2, 5-6 en
     * 2×3 y 7-9 en 3×3. Cada póster lleva su título, año y nota.
     */
    private suspend fun renderGrid(ctx: Context, loader: ImageLoader, page: List<MovieEntry>, title: String, index: Int, pages: Int): Bitmap {
        val bmp = Bitmap.createBitmap(GW, GH, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val posters = page.map { loadPoster(ctx, it.movie.posterPath, loader) }
        drawBackground(c, posters.firstOrNull { it != null })

        // Cabecera
        val left = 80f
        val inner = GW - 160
        val head = paintText(72f, Color.WHITE, bold = true)
        c.drawText(TextUtils.ellipsize(title, head, inner.toFloat(), TextUtils.TruncateAt.END).toString(), left, 150f, head)
        val rated = page.map { it.movie.rating }.filter { it > 0 }
        val sub = buildString {
            append(if (page.size == 1) "1 película" else "${page.size} películas")
            if (rated.isNotEmpty()) append("  ·  promedio ★ ${String.format(java.util.Locale.US, "%.1f", rated.average() / 2.0)}")
            if (pages > 1) append("  ·  ${index + 1} de $pages")
        }
        c.drawText(sub, left, 214f, paintText(38f, MUTED))
        c.drawRoundRect(RectF(left, 240f, left + 140f, 247f), 4f, 4f, Paint().apply { color = GOLD })

        val top = 290f
        val zoneH = 1440f
        val n = page.size
        when {
            n == 1 -> {
                val e = page[0]
                val pw = 660f
                val ph = 990f
                val rect = RectF((GW - pw) / 2f, top, (GW + pw) / 2f, top + ph)
                drawCell(c, posters[0], rect, e, overlay = false)
                var y = top + ph + 36f
                val m = e.movie
                val l1 = textBlock(m.title, 58f, Color.WHITE, inner, 2, bold = true)
                c.drawBlock(l1, left, y); y += l1.height + 8f
                val meta = listOfNotNull(m.year?.toString(), m.director.takeIf { it.isNotBlank() }?.substringBefore(","), if (m.rating > 0) "★ ${ratingText(m.rating)}/5" else null).joinToString("  ·  ")
                if (meta.isNotBlank()) { val l2 = textBlock(meta, 38f, GOLD, inner, 1, bold = true); c.drawBlock(l2, left, y); y += l2.height + 10f }
                if (m.review.isNotBlank() && y < GH - 260f) {
                    val lines = ((GH - 230f - y) / 46f).toInt().coerceIn(1, 4)
                    c.drawBlock(textBlock("“" + m.review.trim() + "”", 36f, Color.parseColor("#E8E8F0"), inner, lines, italic = true), left, y)
                }
            }
            n <= 3 -> {
                val gap = 36f
                val ch = minOf(660f, (zoneH - (n - 1) * gap) / n)
                val startY = top + (zoneH - (ch * n + gap * (n - 1))) / 2f
                page.forEachIndexed { i, e ->
                    val y = startY + i * (ch + gap)
                    c.drawRoundRect(RectF(60f, y - 14f, GW - 60f, y + ch + 14f), 36f, 36f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#14FFFFFF") })
                    val pw = ch * 2f / 3f
                    drawCell(c, posters[i], RectF(left, y, left + pw, y + ch), e, overlay = false)
                    val tx = left + pw + 36f
                    val tw = (GW - 80f - tx).toInt()
                    val m = e.movie
                    var ty = y + 8f
                    val tsize = if (n == 2) 56f else 46f
                    val lt = textBlock(m.title, tsize, Color.WHITE, tw, 3, bold = true)
                    c.drawBlock(lt, tx, ty); ty += lt.height + 10f
                    val meta = listOfNotNull(m.year?.toString(), m.director.takeIf { it.isNotBlank() }?.substringBefore(",")).joinToString("  ·  ")
                    if (meta.isNotBlank()) { val l = textBlock(meta, tsize * 0.6f, MUTED, tw, 2); c.drawBlock(l, tx, ty); ty += l.height + 14f }
                    if (m.rating > 0) {
                        val l = textBlock("★ ${ratingText(m.rating)}/5", tsize * 0.95f, GOLD, tw, 1, bold = true)
                        c.drawBlock(l, tx, ty); ty += l.height + 14f
                    }
                    if (m.genres.isNotBlank() && ty < y + ch - 60f) {
                        val l = textBlock(m.genres, tsize * 0.5f, MUTED, tw, 1); c.drawBlock(l, tx, ty); ty += l.height + 14f
                    }
                    if (m.review.isNotBlank() && n == 2) {
                        val lines = ((y + ch - ty) / (tsize * 0.8f)).toInt().coerceIn(0, 6)
                        if (lines > 0) c.drawBlock(textBlock("“" + m.review.trim() + "”", tsize * 0.62f, Color.parseColor("#E8E8F0"), tw, lines, italic = true), tx, ty)
                    }
                }
            }
            else -> {
                val cols = if (n == 4 || n >= 7) (if (n == 4) 2 else 3) else 2
                val rows = (n + cols - 1) / cols
                val gap = 30f
                val maxW = (inner - gap * (cols - 1)) / cols
                val maxH = (zoneH - gap * (rows - 1)) / rows
                // Pósters 2:3: el ancho lo limita el espacio disponible en ancho o en alto.
                val cw = minOf(maxW, maxH * 2f / 3f)
                val chh = cw * 1.5f
                val gridW = cw * cols + gap * (cols - 1)
                val gridH = chh * rows + gap * (rows - 1)
                val sx = (GW - gridW) / 2f
                val sy = top + (zoneH - gridH) / 2f
                page.forEachIndexed { i, e ->
                    val x = sx + (i % cols) * (cw + gap)
                    val y = sy + (i / cols) * (chh + gap)
                    drawCell(c, posters[i], RectF(x, y, x + cw, y + chh), e)
                }
            }
        }

        // Pie con el logo
        val logo = ContextCompat.getDrawable(ctx, R.drawable.ic_launcher_foreground)
        val ls = 120
        val brand = paintText(46f, Color.WHITE, bold = true)
        val bw = brand.measureText("MovieStats")
        val lx = ((GW - (ls + 12 + bw)) / 2f).toInt()
        val ly = GH - ls - 56
        c.drawRoundRect(RectF(lx + 18f, ly + 18f, (lx + ls - 18).toFloat(), (ly + ls - 18).toFloat()), 22f, 22f, Paint().apply { color = Color.WHITE })
        logo?.setBounds(lx, ly, lx + ls, ly + ls)
        logo?.draw(c)
        c.drawText("MovieStats", (lx + ls + 12).toFloat(), ly + ls / 2f + 16f, brand)
        return bmp
    }

    /**
     * Crea varias imágenes con las películas elegidas y abre el menú de compartir con todas a la vez
     * (en WhatsApp: elegir WhatsApp y luego «Mi estado»). [grid] = cuadrícula de 9 por imagen; si no,
     * una tarjeta por película. Devuelve cuántas imágenes se crearon.
     */
    suspend fun shareGallery(ctx: Context, entries: List<MovieEntry>, title: String, grid: Boolean): Int {
        val files = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val dir = File(ctx.cacheDir, "shared").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val loader = ImageLoader(ctx)
            val out = ArrayList<File>()
            if (grid) {
                val pages = balancedPages(entries.take(MAX_GRID_MOVIES))
                pages.forEachIndexed { i, page ->
                    val bmp = renderGrid(ctx, loader, page, title, i, pages.size)
                    val f = File(dir, "movistats-galeria-${i + 1}.png")
                    f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bmp.recycle()
                    out += f
                }
            } else {
                entries.take(MAX_IMAGES).forEachIndexed { i, e ->
                    val bmp = render(ctx, e)
                    val f = File(dir, "movistats-pelicula-${i + 1}.png")
                    f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bmp.recycle()
                    out += f
                }
            }
            out
        }
        if (files.isEmpty()) return 0
        val uris = ArrayList(files.map { FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", it) })
        val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/png"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = android.content.ClipData.newRawUri("", uris.first()).also { cd -> uris.drop(1).forEach { cd.addItem(android.content.ClipData.Item(it)) } }
        }
        ctx.startActivity(Intent.createChooser(send, "Compartir galería").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return files.size
    }
}
