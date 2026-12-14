package app.kres.server.core

import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.math.min

/**
 * Logonun baskın rengi. Beyaz, siyah ve gri pikseller (düşük doygunluk, çok açık ya da çok koyu) ve saydam
 * pikseller sayılmaz: logoların çoğu beyaz zemin üzerinde siyah yazı ile tek bir marka renginden oluşur.
 * Kalan pikseller ton dilimlerine ayrılır; en kalabalık dilimin ortalama rengi döner. Renkli piksel yoksa null.
 * PNG ve JPEG okunur; WebP okunamazsa null döner (renk elle seçilir).
 */
object LogoColors {
    private const val SAMPLE = 96
    private const val HUE_BUCKETS = 24

    fun dominant(bytes: ByteArray): String? {
        val image = runCatching { ImageIO.read(ByteArrayInputStream(bytes)) }.getOrNull() ?: return null
        return dominant(image)
    }

    fun dominant(image: BufferedImage): String? {
        val stepX = max(1, image.width / SAMPLE)
        val stepY = max(1, image.height / SAMPLE)
        val count = IntArray(HUE_BUCKETS)
        val sums = Array(HUE_BUCKETS) { LongArray(3) }
        var y = 0
        while (y < image.height) {
            var x = 0
            while (x < image.width) {
                val argb = image.getRGB(x, y)
                val a = argb ushr 24 and 0xFF
                val r = argb shr 16 and 0xFF
                val g = argb shr 8 and 0xFF
                val b = argb and 0xFF
                if (a >= 128) {
                    val mx = max(r, max(g, b)) / 255.0
                    val mn = min(r, min(g, b)) / 255.0
                    val l = (mx + mn) / 2
                    val s = if (mx == mn) 0.0 else (mx - mn) / (1 - kotlin.math.abs(2 * l - 1))
                    // Beyaz, siyah ve gri: renk sayılmaz.
                    if (s >= 0.25 && l in 0.12..0.92) {
                        val bucket = ((hue(r, g, b) / 360.0) * HUE_BUCKETS).toInt().coerceIn(0, HUE_BUCKETS - 1)
                        count[bucket]++
                        sums[bucket][0] += r.toLong(); sums[bucket][1] += g.toLong(); sums[bucket][2] += b.toLong()
                    }
                }
                x += stepX
            }
            y += stepY
        }
        val best = count.indices.maxBy { count[it] }
        if (count[best] == 0) return null
        val n = count[best]
        return "#%02X%02X%02X".format(sums[best][0] / n, sums[best][1] / n, sums[best][2] / n)
    }

    private fun hue(r: Int, g: Int, b: Int): Double {
        val rf = r / 255.0; val gf = g / 255.0; val bf = b / 255.0
        val mx = max(rf, max(gf, bf)); val mn = min(rf, min(gf, bf))
        if (mx == mn) return 0.0
        val d = mx - mn
        val h = when (mx) {
            rf -> (gf - bf) / d + (if (gf < bf) 6 else 0)
            gf -> (bf - rf) / d + 2
            else -> (rf - gf) / d + 4
        }
        return h * 60
    }
}
