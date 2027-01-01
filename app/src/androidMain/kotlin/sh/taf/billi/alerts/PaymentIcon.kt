package sh.taf.billi.alerts

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.unit.Density
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.decodeToImageVector
import org.jetbrains.compose.resources.getDrawableResourceBytes
import org.jetbrains.compose.resources.getSystemResourceEnvironment
import sh.taf.billi.data.IconRef
import sh.taf.billi.data.TransactionWithDetails
import sh.taf.billi.ui.components.BrandLogos
import sh.taf.billi.ui.components.CategoryVisuals
import sh.taf.billi.ui.components.MerchantIcons
import sh.taf.billi.ui.theme.BadgeShape
import sh.taf.billi.widget.shapeBitmap

/**
 * The picture beside a payment in its alert: the same one the app's lists
 * show, drawn without Compose. The user's own icon for the merchant, then its
 * logo, then the category's symbol on the category's color.
 */
internal object PaymentIcon {
    private const val SIZE = 192
    private const val CATEGORY_FALLBACK = 0xFFFFDFBA.toInt()

    /** Pastel category colors read best with a soft dark symbol, as in the app. */
    private val INK = Color.argb(158, 0, 0, 0)

    suspend fun draw(payment: TransactionWithDetails, icons: MerchantIcons, shape: BadgeShape): Bitmap {
        val merchant = payment.merchantName
        val own = when (val ref = icons.find(merchant)) {
            is IconRef.Brand -> BrandLogos.byKey(ref.key)?.let { logo(it) }
            is IconRef.Image -> icons.picture(ref.id)?.asAndroidBitmap()
            is IconRef.Symbol -> return category(ref.name, "", null, shape)
            null -> null
        }
        val picture = own ?: merchant?.let(BrandLogos::find)?.let { logo(it) }
            ?: return category(payment.categoryIcon, payment.categoryName, payment.categoryColor, shape)
        return clipped(shape, Color.WHITE) { it.drawBitmap(picture, null, coverOf(picture), Paint(Paint.FILTER_BITMAP_FLAG)) }
    }

    private fun category(icon: String?, name: String, color: String?, shape: BadgeShape): Bitmap {
        val fill = CategoryVisuals.color(color)?.toArgb() ?: CATEGORY_FALLBACK
        return clipped(shape, fill) { canvas ->
            if (CategoryVisuals.isEmoji(icon)) {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = SIZE * 0.5f; textAlign = Paint.Align.CENTER }
                canvas.drawText(icon.orEmpty(), SIZE / 2f, SIZE / 2f - (paint.ascent() + paint.descent()) / 2f, paint)
            } else {
                val side = SIZE * 0.5f
                canvas.translate((SIZE - side) / 2f, (SIZE - side) / 2f)
                drawVector(canvas, CategoryVisuals.icon(icon, name), side, INK)
            }
        }
    }

    /** Null when the artwork can't be read, so the category's symbol shows instead. */
    private suspend fun logo(resource: DrawableResource): Bitmap? = runCatching {
        val bytes = getDrawableResourceBytes(getSystemResourceEnvironment(), resource)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888).also {
            drawVector(Canvas(it), bytes.decodeToImageVector(Density(1f)), SIZE.toFloat(), tint = null)
        }
    }.getOrNull()

    private fun clipped(shape: BadgeShape, fill: Int, draw: (Canvas) -> Unit): Bitmap {
        val art = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        Canvas(art).apply { drawColor(fill) }.also(draw)
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(shapeBitmap(shape, SIZE, SIZE), 0f, 0f, null)
        canvas.drawBitmap(art, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN) })
        return out
    }

    /** Fills the square and crops the rest, like ContentScale.Crop. */
    private fun coverOf(picture: Bitmap): RectF {
        val scale = maxOf(SIZE.toFloat() / picture.width, SIZE.toFloat() / picture.height)
        val w = picture.width * scale
        val h = picture.height * scale
        return RectF((SIZE - w) / 2f, (SIZE - h) / 2f, (SIZE + w) / 2f, (SIZE + h) / 2f)
    }

    private fun drawVector(canvas: Canvas, vector: ImageVector, side: Float, tint: Int?) {
        canvas.save()
        canvas.scale(side / vector.viewportWidth, side / vector.viewportHeight)
        drawGroup(canvas, vector.root, tint)
        canvas.restore()
    }

    private fun drawGroup(canvas: Canvas, group: VectorGroup, tint: Int?) {
        canvas.save()
        canvas.concat(Matrix().apply {
            postTranslate(-group.pivotX, -group.pivotY)
            postScale(group.scaleX, group.scaleY)
            postRotate(group.rotation)
            postTranslate(group.translationX + group.pivotX, group.translationY + group.pivotY)
        })
        for (node in group) {
            when (node) {
                is VectorGroup -> drawGroup(canvas, node, tint)
                is VectorPath -> drawPath(canvas, node, tint)
            }
        }
        canvas.restore()
    }

    private fun drawPath(canvas: Canvas, node: VectorPath, tint: Int?) {
        val path = PathParser().addPathNodes(node.pathData).toPath()
        path.fillType = node.pathFillType
        fun paint(color: Int, alpha: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.alpha = (Color.alpha(color) * alpha).toInt()
        }
        (node.fill as? SolidColor)?.let {
            canvas.drawPath(path.asAndroidPath(), paint(tint ?: it.value.toArgb(), node.fillAlpha))
        }
        (node.stroke as? SolidColor)?.let {
            canvas.drawPath(path.asAndroidPath(), paint(tint ?: it.value.toArgb(), node.strokeAlpha).apply {
                style = Paint.Style.STROKE
                strokeWidth = node.strokeLineWidth
            })
        }
    }
}
