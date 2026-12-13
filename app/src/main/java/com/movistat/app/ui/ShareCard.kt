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

    private suspend fun loadPoster(ctx: Context, path: String?): Bitmap? {
        if (path == null) return null
        val req = ImageRequest.Builder(ctx)
            .data(if (path.startsWith("http")) path else File(path))
            .allowHardware(false)
            .build()
        val r = ImageLoader(ctx).execute(req)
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
}
