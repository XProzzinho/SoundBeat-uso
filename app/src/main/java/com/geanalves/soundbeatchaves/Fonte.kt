package com.geanalves.soundbeatchaves

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

/**
 * Fonte do SoundBeat (Space Grotesk) em todos os textos deste app, igual ao SoundBeat.
 * Fica em assets/fonts. Se não abrir, deixa a fonte do aparelho.
 */
object Fonte {
    private var normal: Typeface? = null
    private var media: Typeface? = null
    private var negrito: Typeface? = null
    private var carregou = false

    private fun carrega(c: Context) {
        if (carregou) return
        carregou = true
        fun abre(n: String) = try { Typeface.createFromAsset(c.assets, "fonts/$n") } catch (_: Exception) { null }
        normal = abre("SpaceGrotesk-Regular.ttf"); media = abre("SpaceGrotesk-Medium.ttf"); negrito = abre("SpaceGrotesk-Bold.ttf")
    }

    fun de(c: Context, peso: Int = 400): Typeface? { carrega(c); return if (peso >= 700) negrito else if (peso >= 500) media ?: normal else normal }

    /** troca a fonte de todos os textos dentro desta tela */
    fun aplica(v: View) {
        if (v is TextView) {
            val atual = v.typeface
            if (atual !== normal && atual !== negrito && atual !== media) {
                val bold = atual?.isBold == true
                (if (bold) negrito else normal)?.let { v.typeface = it }
            }
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) aplica(v.getChildAt(i))
    }

    /** liga na tela: sempre que algo novo aparece, ganha a fonte do SoundBeat */
    fun liga(a: Activity) {
        carrega(a)
        if (normal == null) return
        val raiz = a.window.decorView
        raiz.viewTreeObserver.addOnGlobalLayoutListener { aplica(raiz) }
    }
}
