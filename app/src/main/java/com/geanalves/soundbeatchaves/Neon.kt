package com.geanalves.soundbeatchaves

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.sin

/** Peças do visual neon das telas de login: fundo, onda animada, campos com ícone, aviso e botão. */
object Neon {
    val CARD = Color.parseColor("#161616")
    val CARD_FOCO = Color.parseColor("#1C1C1A")
    val BORDA = Color.parseColor("#26324D")
    val INK = Color.parseColor("#F5F5F0")
    val SOFT = Color.parseColor("#A3A39A")
    val ACC = Color.parseColor("#38BDF8")
    val ROXO = Color.parseColor("#1D4ED8")
    val AZUL = Color.parseColor("#7DD3FC")
    val ERRO = Color.parseColor("#FB7185")
    val VERDE = Color.parseColor("#86EFAC")
    val TOPO = Color.parseColor("#0B1A4A")
    val BASE = Color.parseColor("#0C0C0C")

    fun d(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()
    fun d(c: Context, v: Float) = v * c.resources.displayMetrics.density
    private fun alfa(cor: Int, a: Int) = Color.argb(a, Color.red(cor), Color.green(cor), Color.blue(cor))

    /** degradê roxo que vai do topo até o fim da tela */
    fun fundo() = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(TOPO, Color.parseColor("#0C0C0C"), Color.parseColor("#0C0C0C"), BASE))

    /** monta a tela inteira: fundo, ondas embaixo e o conteúdo centralizado por cima (rola se não couber) */
    fun tela(a: Activity, conteudo: LinearLayout): View {
        a.window.statusBarColor = TOPO
        a.window.navigationBarColor = BASE
        conteudo.gravity = Gravity.CENTER
        val raiz = FrameLayout(a).apply { background = fundo() }
        raiz.addView(Onda(a), FrameLayout.LayoutParams(-1, d(a, 230), Gravity.BOTTOM))
        val sv = ScrollView(a).apply { isFillViewport = true; isVerticalScrollBarEnabled = false }
        sv.addView(conteudo, ViewGroup.LayoutParams(-1, -2))
        raiz.addView(sv, FrameLayout.LayoutParams(-1, -1))
        return raiz
    }

    /** três ondas neon que se mexem devagar no pé da tela */
    class Onda(c: Context) : View(c) {
        private val linha = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        private val brilho = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val caminho = Path()
        private val inicio = SystemClock.uptimeMillis()

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            linha.shader = LinearGradient(0f, 0f, w.toFloat(), 0f, intArrayOf(ROXO, ACC, AZUL), null, Shader.TileMode.CLAMP)
            brilho.shader = LinearGradient(0f, h * 0.35f, 0f, h.toFloat(), alfa(ROXO, 70), alfa(AZUL, 0), Shader.TileMode.CLAMP)
        }

        private fun onda(w: Float, h: Float, base: Float, amp: Float, comp: Float, fase: Float, fecha: Boolean) {
            caminho.reset()
            var x = 0f
            caminho.moveTo(0f, base + amp * sin(fase))
            while (x <= w) {
                caminho.lineTo(x, base + amp * sin(2 * PI.toFloat() * x / comp + fase))
                x += 6f
            }
            if (fecha) { caminho.lineTo(w, h); caminho.lineTo(0f, h); caminho.close() }
        }

        override fun onDraw(cv: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val t = (SystemClock.uptimeMillis() - inicio) / 1000f
            // brilho embaixo da primeira onda
            onda(w, h, h * 0.55f, h * 0.10f, w * 1.1f, t * 0.9f, true)
            cv.drawPath(caminho, brilho)
            val ondas = arrayOf(
                floatArrayOf(0.55f, 0.10f, 1.1f, 0.9f, 3f, 230f),
                floatArrayOf(0.62f, 0.08f, 0.8f, -1.2f, 2f, 150f),
                floatArrayOf(0.70f, 0.06f, 1.5f, 0.6f, 1.5f, 90f),
            )
            for (o in ondas) {
                onda(w, h, h * o[0], h * o[1], w * o[2], t * o[3] + o[0] * 7f, false)
                linha.strokeWidth = d(context, o[4]); linha.alpha = o[5].toInt()
                cv.drawPath(caminho, linha)
            }
            if (isAttachedToWindow && windowVisibility == VISIBLE) postInvalidateOnAnimation()
        }

        override fun onWindowVisibilityChanged(v: Int) {
            super.onWindowVisibilityChanged(v)
            if (v == VISIBLE) postInvalidateOnAnimation()
        }
    }

    /** fundo do campo: com foco ganha um brilho roxo em volta */
    private fun fundoCampo(c: Context, foco: Boolean): LayerDrawable {
        val r = d(c, 16f)
        val fora = GradientDrawable().apply {
            cornerRadius = r + d(c, 3f); setColor(Color.TRANSPARENT)
            setStroke(d(c, 4), if (foco) alfa(ACC, 70) else Color.TRANSPARENT)
        }
        val dentro = GradientDrawable().apply {
            cornerRadius = r; setColor(if (foco) CARD_FOCO else CARD)
            setStroke(d(c, if (foco) 2 else 1), if (foco) ACC else BORDA)
        }
        val i = d(c, 3)
        return LayerDrawable(arrayOf(fora, dentro)).apply { setLayerInset(1, i, i, i, i) }
    }

    /** coloca o campo dentro de uma caixa com ícone na esquerda e, na senha, o olho para mostrar */
    fun caixa(c: Context, campo: EditText, icone: Int, senha: Boolean = false): LinearLayout {
        val caixa = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val ic = ImageView(c).apply { setImageResource(icone); imageTintList = ColorStateList.valueOf(SOFT) }
        fun pinta(foco: Boolean) {
            caixa.background = fundoCampo(c, foco)
            caixa.setPadding(d(c, 17), d(c, 3), d(c, if (senha) 7 else 17), d(c, 3))
            ic.imageTintList = ColorStateList.valueOf(if (foco) ACC else SOFT)
        }
        caixa.addView(ic, LinearLayout.LayoutParams(d(c, 20), d(c, 20)))
        campo.background = null
        campo.setPadding(d(c, 12), d(c, 15), d(c, 8), d(c, 15))
        caixa.addView(campo, LinearLayout.LayoutParams(0, -2, 1f))
        if (senha) {
            val olho = ImageView(c).apply {
                setImageResource(R.drawable.ic_olho_fechado); imageTintList = ColorStateList.valueOf(SOFT)
                setPadding(d(c, 9), d(c, 9), d(c, 9), d(c, 9)); contentDescription = "Mostrar senha"
            }
            var mostrando = false
            olho.setOnClickListener {
                mostrando = !mostrando
                val fim = campo.selectionEnd
                campo.inputType = InputType.TYPE_CLASS_TEXT or
                    if (mostrando) InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD else InputType.TYPE_TEXT_VARIATION_PASSWORD
                campo.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                campo.setSelection(fim.coerceIn(0, campo.text.length))
                olho.setImageResource(if (mostrando) R.drawable.ic_olho else R.drawable.ic_olho_fechado)
                olho.contentDescription = if (mostrando) "Esconder senha" else "Mostrar senha"
            }
            caixa.addView(olho, LinearLayout.LayoutParams(d(c, 40), d(c, 40)))
        }
        campo.setOnFocusChangeListener { _, foco -> pinta(foco) }
        caixa.setOnClickListener {
            campo.requestFocus()
            (c.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(campo, 0)
        }
        pinta(campo.hasFocus())
        return caixa
    }

    /** cartão pequeno com ícone para avisar um erro (vermelho) ou que deu certo (verde) */
    class Aviso(c: Context) : LinearLayout(c) {
        private val ic = ImageView(c)
        private val texto = TextView(c).apply { textSize = 13.5f; setLineSpacing(0f, 1.1f) }

        init {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; visibility = GONE
            setPadding(d(c, 14), d(c, 12), d(c, 14), d(c, 12))
            addView(ic, LayoutParams(d(c, 20), d(c, 20)).apply { rightMargin = d(c, 10) })
            addView(texto, LayoutParams(0, -2, 1f))
        }

        private fun mostra(s: String, cor: Int, icone: Int) {
            background = GradientDrawable().apply { cornerRadius = d(context, 14f); setColor(alfa(cor, 30)); setStroke(d(context, 1), alfa(cor, 110)) }
            ic.setImageResource(icone); ic.imageTintList = ColorStateList.valueOf(cor)
            texto.text = s; texto.setTextColor(INK)
            if (visibility != VISIBLE) { alpha = 0f; translationY = -d(context, 6f); visibility = VISIBLE }
            animate().alpha(1f).translationY(0f).setDuration(180).start()
        }

        fun erro(s: String) = mostra(s, ERRO, R.drawable.ic_alerta)
        fun ok(s: String) = mostra(s, VERDE, R.drawable.ic_certo)
        fun some() { animate().cancel(); visibility = GONE }
    }

    /** botão roxo/azul que brilha ao tocar e mostra uma rodinha enquanto confere */
    @SuppressLint("ClickableViewAccessibility")
    class Botao(c: Context, s: String, f: () -> Unit) : FrameLayout(c) {
        private val texto = TextView(c).apply {
            text = s; textSize = 16f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        private val roda = ProgressBar(c).apply {
            visibility = GONE; isIndeterminate = true; indeterminateTintList = ColorStateList.valueOf(Color.WHITE)
        }
        private val luz = GradientDrawable().apply { cornerRadius = d(c, 99f); setColor(Color.argb(40, 255, 255, 255)) }
        var carregando = false
            private set

        init {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.parseColor("#38BDF8"), Color.parseColor("#3B82F6"), Color.parseColor("#1D4ED8")))
                .apply { cornerRadius = d(c, 99f) }
            elevation = d(c, 8f)
            if (Build.VERSION.SDK_INT >= 28) { outlineSpotShadowColor = ACC; outlineAmbientShadowColor = ACC }
            addView(texto, LayoutParams(-1, -2, Gravity.CENTER).apply { topMargin = d(c, 15); bottomMargin = d(c, 15) })
            addView(roda, LayoutParams(d(c, 24), d(c, 24), Gravity.CENTER))
            isClickable = true; isFocusable = true; contentDescription = s
            setOnClickListener { if (!carregando) f() }
            setOnTouchListener { _, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        animate().scaleX(0.97f).scaleY(0.97f).translationZ(d(c, 6f)).setDuration(90).start()
                        foreground = luz
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        animate().scaleX(1f).scaleY(1f).translationZ(0f).setDuration(160).start()
                        foreground = null
                    }
                }
                false
            }
        }

        fun espera(sim: Boolean) {
            carregando = sim
            texto.visibility = if (sim) INVISIBLE else VISIBLE
            roda.visibility = if (sim) VISIBLE else GONE
            alpha = if (sim) 0.85f else 1f
        }
    }
}
