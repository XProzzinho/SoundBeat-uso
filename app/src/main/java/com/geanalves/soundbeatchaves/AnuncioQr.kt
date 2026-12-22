package com.geanalves.soundbeatchaves

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** Monta a imagem do anúncio do canto: fundo azul degradê, QR Code do link e o texto. */
object AnuncioQr {
    private const val W = 760
    private const val H = 300

    /** os apps que podem aparecer no anúncio: id, nome e o ícone */
    val APPS = listOf(Triple("soundmusic", "SoundMusic", R.drawable.app_soundmusic), Triple("musictv", "Music TV", R.drawable.app_musictv),
        Triple("musicplayer", "Music Player", R.drawable.app_musicplayer), Triple("painel", "Music Painel", R.drawable.app_painel))

    fun cria(link: String, texto: String, icone: Bitmap? = null, nomeApp: String = "SoundMusic"): Bitmap {
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // fundo: azul-marinho com degradê e uma faixa azul clara embaixo
        p.shader = LinearGradient(0f, 0f, W.toFloat(), H.toFloat(), intArrayOf(Color.parseColor("#0B1430"), Color.parseColor("#132457"), Color.parseColor("#1D4ED8")), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), p)
        p.shader = LinearGradient(0f, 0f, W.toFloat(), 0f, intArrayOf(Color.parseColor("#38BDF8"), Color.parseColor("#3B82F6"), Color.parseColor("#1D4ED8")), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, H - 10f, W.toFloat(), H.toFloat(), p)
        p.shader = null
        // QR Code num quadrado branco
        val lado = 244f; val x0 = 28f; val y0 = (H - 10 - lado) / 2f
        p.color = Color.WHITE
        c.drawRoundRect(RectF(x0, y0, x0 + lado, y0 + lado), 22f, 22f, p)
        try {
            val m = QRCodeWriter().encode(link, BarcodeFormat.QR_CODE, 0, 0,
                mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M))
            val n = m.width; val area = lado - 28f; val k = area / n
            val ox = x0 + 14f; val oy = y0 + 14f
            p.color = Color.parseColor("#0B1430")
            for (yy in 0 until n) for (xx in 0 until n) if (m.get(xx, yy))
                c.drawRect(ox + xx * k, oy + yy * k, ox + (xx + 1) * k + 0.6f, oy + (yy + 1) * k + 0.6f, p)
        } catch (_: Exception) {}
        // textos à direita: o ícone do app com o nome em cima, a frase grande e "aponte a câmera"
        val tx = x0 + lado + 34f; val largura = W - tx - 26f
        var topo = 70f
        if (icone != null) {
            val ic = Bitmap.createScaledBitmap(icone, 64, 64, true)
            val sombra = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(90, 0, 0, 0) }
            c.drawRoundRect(RectF(tx + 2, 24f + 4, tx + 66, 24f + 68), 16f, 16f, sombra)
            c.drawBitmap(ic, tx, 24f, null)
            p.color = Color.WHITE; p.typeface = Typeface.create("sans-serif", Typeface.BOLD); p.textSize = 28f; p.letterSpacing = 0.02f
            c.drawText(nomeApp, tx + 80, 68f, p)
            topo = 104f
        } else {
            p.color = Color.parseColor("#7DD3FC"); p.typeface = Typeface.create("sans-serif", Typeface.BOLD); p.textSize = 22f; p.letterSpacing = 0.18f
            c.drawText(nomeApp.uppercase(), tx, 70f, p)
        }
        // a frase: diminui a letra até caber inteira (no máximo 3 linhas)
        p.letterSpacing = 0f; p.color = Color.WHITE; p.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        val frase = texto.ifBlank { "Baixe o $nomeApp" }
        val espaco = (H - 70f) - topo
        var tam = 46f; var linhas = quebra(frase, p.apply { textSize = tam }, largura)
        while (tam > 24f && (linhas.size > 3 || linhas.size * tam * 1.12f > espaco)) { tam -= 2f; p.textSize = tam; linhas = quebra(frase, p, largura) }
        var y = topo + tam
        for (ln in linhas.take(3)) { c.drawText(ln, tx, y, p); y += tam * 1.12f }
        p.typeface = Typeface.create("sans-serif", Typeface.NORMAL); p.textSize = 24f; p.color = Color.parseColor("#BFDBFE")
        c.drawText("📱 Aponte a câmera do celular", tx, H - 40f, p)
        return b
    }

    /** quebra o texto em linhas que cabem na largura */
    private fun quebra(s: String, p: Paint, larg: Float): List<String> {
        val out = ArrayList<String>(); var linha = ""
        for (w in s.split(' ')) {
            val t = if (linha.isEmpty()) w else "$linha $w"
            if (p.measureText(t) <= larg || linha.isEmpty()) linha = t else { out += linha; linha = w }
        }
        if (linha.isNotEmpty()) out += linha
        return out
    }
}
