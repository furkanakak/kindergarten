package app.kres.server.seed

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.random.Random

/**
 * Demo fotoğrafları ve çocuk avatarları. İnternetten görsel indirmek yerine Java2D ile çizilir:
 * telif sorunu yok, çevrimdışı çalışır ve her çalıştırmada aynı görüntüler üretilir.
 */
object DemoImages {
    init { System.setProperty("java.awt.headless", "true") }

    private val palettes = listOf(
        listOf(0x8FD3F4, 0x84FAB0, 0xF6D365), listOf(0xFFD3A5, 0xFD6585, 0xFFF1EB), listOf(0xA1C4FD, 0xC2E9FB, 0xFBC2EB),
        listOf(0xD4FC79, 0x96E6A1, 0xFFE29F), listOf(0xFCCB90, 0xD57EEB, 0xE0C3FC), listOf(0x89F7FE, 0x66A6FF, 0xFFFFFF),
    )
    private val shirtColors = listOf(0xE0645C, 0xF2B84B, 0x4BA3C7, 0x7C6BC4, 0x5BB381, 0xF28FB1)

    /** Sınıf etkinliği sahnesi: gökyüzü, güneş, çimen, birkaç çocuk figürü ve altta açıklama. */
    fun activityPhoto(caption: String, seed: Int, width: Int = 1280, height: Int = 960): ByteArray {
        val r = Random(seed)
        val img = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)

        val p = palettes[seed.mod(palettes.size)]
        g.paint = GradientPaint(0f, 0f, Color(p[0]), 0f, height * 0.7f, Color(p[1]))
        g.fillRect(0, 0, width, height)

        // Güneş
        g.color = Color(255, 236, 140)
        val sun = 110 + r.nextInt(60)
        g.fill(Ellipse2D.Double(width * (0.7 + r.nextDouble() * 0.2), height * 0.08, sun.toDouble(), sun.toDouble()))

        // Bulutlar
        g.color = Color(255, 255, 255, 210)
        repeat(3) {
            val x = r.nextInt(width - 300).toDouble(); val y = 40.0 + r.nextInt(180)
            g.fill(Ellipse2D.Double(x, y, 160.0, 70.0)); g.fill(Ellipse2D.Double(x + 70, y - 25, 140.0, 80.0)); g.fill(Ellipse2D.Double(x + 140, y, 150.0, 65.0))
        }

        // Çimen
        g.paint = GradientPaint(0f, height * 0.62f, Color(0x7BC67B), 0f, height.toFloat(), Color(0x4E9F5A))
        g.fillRect(0, (height * 0.62).toInt(), width, height)

        // Çocuk figürleri
        val count = 2 + r.nextInt(4)
        repeat(count) { i ->
            val cx = width * (i + 1.0) / (count + 1) + r.nextInt(60) - 30
            val scale = 0.8 + r.nextDouble() * 0.4
            val groundY = height * 0.78 + r.nextInt(40)
            drawChild(g, cx, groundY, scale, Color(shirtColors[r.nextInt(shirtColors.size)]), r)
        }

        // Açıklama şeridi
        g.color = Color(0, 0, 0, 120)
        g.fill(RoundRectangle2D.Double(40.0, height - 130.0, width - 80.0, 90.0, 36.0, 36.0))
        g.color = Color.WHITE
        g.font = Font(Font.SANS_SERIF, Font.BOLD, 44)
        val fm = g.fontMetrics
        g.drawString(caption, ((width - fm.stringWidth(caption)) / 2).coerceAtLeast(60), height - 72)
        g.dispose()
        return img.toBytes("jpg")
    }

    private fun drawChild(g: java.awt.Graphics2D, cx: Double, groundY: Double, scale: Double, shirt: Color, r: Random) {
        val head = 70 * scale
        val bodyH = 120 * scale
        val skin = listOf(Color(0xF5D0B5), Color(0xE8B894), Color(0xC98E6B))[r.nextInt(3)]
        val hair = listOf(Color(0x3B2A20), Color(0x6B4A2B), Color(0xC9A15B), Color(0x1E1E1E))[r.nextInt(4)]
        // Bacaklar
        g.color = Color(0x34495E)
        g.stroke = BasicStroke((14 * scale).toFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.drawLine((cx - 18 * scale).toInt(), (groundY - 70 * scale).toInt(), (cx - 22 * scale).toInt(), groundY.toInt())
        g.drawLine((cx + 18 * scale).toInt(), (groundY - 70 * scale).toInt(), (cx + 22 * scale).toInt(), groundY.toInt())
        // Gövde
        g.color = shirt
        g.fill(RoundRectangle2D.Double(cx - 40 * scale, groundY - 70 * scale - bodyH, 80 * scale, bodyH, 30 * scale, 30 * scale))
        // Kollar (yukarı kalkık: oyun anı)
        g.color = skin
        val armUp = r.nextBoolean()
        val shoulderY = groundY - 70 * scale - bodyH + 20 * scale
        g.drawLine((cx - 38 * scale).toInt(), shoulderY.toInt(), (cx - 75 * scale).toInt(), (shoulderY + if (armUp) -50 * scale else 50 * scale).toInt())
        g.drawLine((cx + 38 * scale).toInt(), shoulderY.toInt(), (cx + 75 * scale).toInt(), (shoulderY - 50 * scale).toInt())
        // Baş
        val headY = groundY - 70 * scale - bodyH - head + 8 * scale
        g.fill(Ellipse2D.Double(cx - head / 2, headY, head, head))
        g.color = hair
        g.fill(Ellipse2D.Double(cx - head / 2, headY - 6 * scale, head, head * 0.5))
        // Gülümseme
        g.color = Color(0x5A3A2E)
        g.stroke = BasicStroke((3 * scale).toFloat())
        g.drawArc((cx - 14 * scale).toInt(), (headY + head * 0.45).toInt(), (28 * scale).toInt(), (18 * scale).toInt(), 200, 140)
        g.fill(Ellipse2D.Double(cx - 14 * scale, headY + head * 0.38, 6 * scale, 6 * scale))
        g.fill(Ellipse2D.Double(cx + 8 * scale, headY + head * 0.38, 6 * scale, 6 * scale))
    }

    /** Baş harflerden yuvarlak avatar (çocuğun gerçek fotoğrafı yerine). */
    fun avatar(initials: String, colorHex: String, size: Int = 256): ByteArray {
        val img = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        val base = Color.decode(colorHex)
        g.paint = GradientPaint(0f, 0f, base.brighter(), size.toFloat(), size.toFloat(), base)
        g.fill(Ellipse2D.Double(0.0, 0.0, size.toDouble(), size.toDouble()))
        g.color = Color.WHITE
        g.font = Font(Font.SANS_SERIF, Font.BOLD, size * 2 / 5)
        val fm = g.fontMetrics
        g.drawString(initials, (size - fm.stringWidth(initials)) / 2, (size - fm.height) / 2 + fm.ascent)
        g.dispose()
        return img.toBytes("png")
    }

    private fun BufferedImage.toBytes(format: String): ByteArray =
        ByteArrayOutputStream().also { ImageIO.write(this, format, it) }.toByteArray()
}
