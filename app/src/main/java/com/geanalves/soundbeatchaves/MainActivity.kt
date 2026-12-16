package com.geanalves.soundbeatchaves

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

/** Painel do dono do SoundBeat: quem tem conta, quem está online, quanto tempo usou e se está ativo. Visual neon roxo/azul. */
class MainActivity : Activity() {
    private val BG = Color.parseColor("#121212")
    private val CARD = Color.parseColor("#1E1E24")
    private val CARD2 = Color.parseColor("#2A2140")
    private val INK = Color.parseColor("#F1F5FF")
    private val SOFT = Color.parseColor("#B3B3B3")
    private val ACC = Color.parseColor("#C084FC")
    private val ROXO = Color.parseColor("#6D28D9")
    private val AZUL = Color.parseColor("#2563EB")
    private val VERDE = Color.parseColor("#86EFAC")
    private val ERRO = Color.parseColor("#FB7185")
    private val AMARELO = Color.parseColor("#FCD34D")

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var tela: FrameLayout
    private var ocupado = false

    // contas carregadas
    private var contas: List<Fb.Conta>? = null
    private var filtro = 0   // 0 todas, 1 online, 2 ativas, 3 paradas
    private var busca = ""
    private var naTela = false

    private val PRAZOS = listOf(30L to "30 dias", 90L to "90 dias", 365L to "1 ano")

    private fun d(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        Fb.init(this)
        window.statusBarColor = BG; window.navigationBarColor = Color.parseColor("#0A0A0A")
        tela = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.parseColor("#1A0B33"), BG, BG))
        }
        setContentView(tela)
        if (Fb.logado) principal() else login()
    }

    // ================================================================ peças
    private fun txt(s: CharSequence, size: Float = 14f, color: Int = INK, bold: Boolean = false, mono: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color)
        typeface = if (mono) Typeface.create(Typeface.MONOSPACE, if (bold) Typeface.BOLD else Typeface.NORMAL)
            else Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
    }
    private fun redondo(cor: Int, r: Int, borda: Int = 0, corBorda: Int = 0) = GradientDrawable().apply {
        setColor(cor); cornerRadius = d(r).toFloat(); if (borda > 0) setStroke(d(borda), corBorda)
    }
    private fun degrade(r: Int = 99) = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(ROXO, AZUL)).apply { cornerRadius = d(r).toFloat() }
    private fun lp(w: Int, h: Int, baixo: Int = 0) = LinearLayout.LayoutParams(w, h).apply { bottomMargin = d(baixo) }
    private fun toque(v: View, f: () -> Unit) { v.isClickable = true; v.setOnClickListener { if (!ocupado) f() } }

    private fun botao(s: String, f: () -> Unit) = TextView(this).apply {
        text = s; textSize = 16f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
        background = degrade(); setPadding(0, d(15), 0, d(15)); elevation = d(6).toFloat()
        toque(this, f)
    }
    private fun pilula(s: String, marcada: Boolean, f: () -> Unit) = TextView(this).apply {
        text = s; textSize = 14f; gravity = Gravity.CENTER
        setTextColor(if (marcada) Color.WHITE else SOFT)
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
        background = if (marcada) degrade() else redondo(CARD, 99, 1, Color.parseColor("#3B2A5C"))
        setPadding(d(16), d(10), d(16), d(10))
        toque(this, f)
    }
    private fun pequeno(s: String, cor: Int = ACC, f: () -> Unit) = txt(s, 13f, cor, true).apply {
        background = redondo(CARD2, 99); setPadding(d(14), d(8), d(14), d(8)); toque(this, f)
    }
    private fun campo(dica: String, tipo: Int, valor: String = "") = EditText(this).apply {
        hint = dica; setHintTextColor(Color.parseColor("#6B7280")); setTextColor(INK); textSize = 16f
        isSingleLine = true; inputType = tipo; setText(valor)
        background = redondo(CARD, 14, 1, Color.parseColor("#3B2A5C")); setPadding(d(16), d(14), d(16), d(14))
        setOnFocusChangeListener { v, foco -> v.background = redondo(CARD, 14, if (foco) 2 else 1, if (foco) ACC else Color.parseColor("#3B2A5C")) }
    }
    private fun titulo(s: String) = txt(s, 13f, ACC, true).apply { setPadding(d(4), d(8), 0, d(8)) }

    private fun esconde() {
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(tela.windowToken, 0)
    }
    private fun aviso(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private var roda: ProgressBar? = null
    private var botaoLogin: Neon.Botao? = null
    /** roda f fora da tela e depois chama pronto com o resultado */
    private fun <T> trabalha(f: () -> T, pronto: (T) -> Unit) {
        ocupado = true; roda?.visibility = View.VISIBLE; botaoLogin?.espera(true); esconde()
        thread { val r = f(); ui.post { ocupado = false; roda?.visibility = View.GONE; botaoLogin?.espera(false); if (!isFinishing) pronto(r) } }
    }

    // ================================================================ entrar
    private fun login() {
        tela.removeAllViews(); roda = null
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(26), d(32), d(26), d(40)) }
        // fundo roxo até embaixo, ondas neon no pé e o conteúdo no meio da tela
        tela.addView(Neon.tela(this, col), FrameLayout.LayoutParams(-1, -1))
        col.addView(ImageView(this).apply { setImageResource(R.drawable.logo_soundbeat) }, lp(d(130), d(130), 6))
        col.addView(txt("Painel do SoundBeat", 25f, INK, true).apply { gravity = Gravity.CENTER }, lp(-1, -2, 4))
        col.addView(txt("Entre com a sua conta de administrador", 14f, SOFT).apply { gravity = Gravity.CENTER }, lp(-1, -2, 24))
        val email = campo("E-mail", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, Fb.email)
        val senha = campo("Senha", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        col.addView(Neon.caixa(this, email, R.drawable.ic_email), lp(-1, -2, 12))
        col.addView(Neon.caixa(this, senha, R.drawable.ic_lock, senha = true), lp(-1, -2, 4))
        val msg = Neon.Aviso(this)
        col.addView(msg, lp(-1, -2, 14).apply { topMargin = d(10) })
        fun erro(s: String) = msg.erro(s)
        if (!Fb.configurado) erro(Fb.problemaConfig)
        botaoLogin = Neon.Botao(this, "Entrar") {
            if (ocupado) return@Botao
            val e = email.text.toString().trim(); val s = senha.text.toString()
            if (e.isEmpty() || s.isEmpty()) { erro("Coloca o e-mail e a senha."); return@Botao }
            msg.some()
            trabalha({ Fb.entrar(e, s) }) { r -> if (r != null) erro(r) else { contas = null; principal() } }
        }
        col.addView(botaoLogin, lp(-1, -2, 16).apply { topMargin = d(4) })
    }

    // ================================================================ tela principal
    private lateinit var conteudo: LinearLayout

    override fun onResume() { super.onResume(); naTela = true; ui.removeCallbacks(atualizaSozinho); ui.postDelayed(atualizaSozinho, 30_000) }
    override fun onPause() { super.onPause(); naTela = false; ui.removeCallbacks(atualizaSozinho) }

    /** a cada 30 segundos, com o painel aberto, busca as contas de novo (para o "online agora" ficar certo) */
    private val atualizaSozinho = object : Runnable {
        override fun run() {
            if (!naTela) return
            if (Fb.logado && !ocupado && ::conteudo.isInitialized && contas != null) {
                thread {
                    val (co, erro) = Fb.contas()
                    ui.post { if (erro == null && co != null && naTela && !ocupado) { contas = co; principal() } }
                }
            }
            ui.postDelayed(this, 30_000)
        }
    }

    private fun principal() {
        tela.removeAllViews(); botaoLogin = null
        window.statusBarColor = BG; window.navigationBarColor = Color.parseColor("#0A0A0A")
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tela.addView(col)

        // topo
        val topo = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(d(18), d(18), d(14), d(6)) }
        topo.addView(ImageView(this).apply { setImageResource(R.drawable.logo_soundbeat) }, LinearLayout.LayoutParams(d(40), d(40)).apply { rightMargin = d(10) })
        val t = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        t.addView(txt("Painel do SoundBeat", 19f, INK, true)); t.addView(txt(Fb.email, 12f, SOFT))
        topo.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
        roda = ProgressBar(this).apply { visibility = View.GONE; indeterminateTintList = ColorStateList.valueOf(ACC) }
        topo.addView(roda, LinearLayout.LayoutParams(d(26), d(26)).apply { rightMargin = d(8) })
        topo.addView(pequeno("Sair", SOFT) {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Sair da conta?")
                .setPositiveButton("Sair") { _, _ -> Fb.sair(); contas = null; login() }
                .setNegativeButton("Cancelar", null).show()
        })
        col.addView(topo)

        val sv = ScrollView(this).apply { isFillViewport = true }
        conteudo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(18), d(8), d(18), d(30)) }
        sv.addView(conteudo)
        col.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))

        if (contas == null) carrega() else abaContas()
    }

    /** busca as contas no banco e mostra de novo */
    private fun carrega() {
        conteudo.removeAllViews()
        conteudo.addView(txt("Carregando…", 14f, SOFT).apply { gravity = Gravity.CENTER; setPadding(0, d(30), 0, 0) }, lp(-1, -2))
        trabalha({ Fb.contas() }) { (co, erro) ->
            if (erro != null || co == null) {
                if (!Fb.logado) { login(); aviso(erro ?: "Entre de novo."); return@trabalha }
                conteudo.removeAllViews()
                conteudo.addView(txt(erro ?: "Não deu certo.", 14f, ERRO).apply { gravity = Gravity.CENTER; setPadding(0, d(30), 0, d(16)) }, lp(-1, -2))
                conteudo.addView(botao("Tentar de novo") { carrega() }, lp(-1, -2))
                return@trabalha
            }
            contas = co
            principal()
        }
    }

    // ================================================================ contas
    private fun caixaBusca(dica: String, refaz: () -> Unit): EditText = campo(dica, InputType.TYPE_CLASS_TEXT, busca).apply {
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { busca = s?.toString().orEmpty(); refaz() }
        })
    }

    /** um quadradinho com um número grande e o nome embaixo */
    private fun numero(n: Int, nome: String, cor: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
        background = redondo(CARD, 14); setPadding(d(4), d(12), d(4), d(12))
        addView(txt(n.toString(), 22f, cor, true).apply { gravity = Gravity.CENTER })
        addView(txt(nome, 11f, SOFT).apply { gravity = Gravity.CENTER })
    }

    private fun textoPrazo(c: Fb.Conta) = when {
        c.vence <= 0 -> "Acesso vitalício"
        Fb.vencida(c) -> "Venceu em ${Fb.data(c.vence)}"
        else -> "Vence em ${Fb.data(c.vence)}"
    }

    private fun abaContas() {
        val todas = contas ?: return
        val online = todas.count { Fb.online(it) }
        val ativas = todas.count { Fb.atividade(it) == Fb.Atividade.ATIVA }
        val paradas = todas.count { Fb.atividade(it) == Fb.Atividade.PARADA }

        val nums = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((i, v) in listOf(numero(todas.size, "contas", INK), numero(online, "online agora", VERDE),
                numero(ativas, "ativas (7 dias)", ACC), numero(paradas, "paradas", SOFT)).withIndex()) {
            nums.addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) leftMargin = d(8) })
        }
        conteudo.addView(nums, lp(-1, -2, 12))

        val filtros = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Todas", "Online", "Ativas", "Paradas").forEachIndexed { i, nome ->
            filtros.addView(pilula(nome, i == filtro) { filtro = i; principal() }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = d(8) })
        }
        filtros.addView(pequeno("Atualizar") { contas = null; carrega() })
        conteudo.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(filtros) }, lp(-1, -2, 10))

        val lista = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun mostra() {
            lista.removeAllViews()
            val q = busca.trim().lowercase()
            val vistas = todas.filter {
                when (filtro) {
                    1 -> Fb.online(it)
                    2 -> Fb.atividade(it) == Fb.Atividade.ATIVA
                    3 -> Fb.atividade(it) == Fb.Atividade.PARADA
                    else -> true
                } && (q.isEmpty() || it.email.lowercase().contains(q) || it.aparelho.lowercase().contains(q))
            }
            if (vistas.isEmpty()) lista.addView(txt("Nenhuma conta aqui.", 14f, SOFT).apply { setPadding(d(4), d(16), 0, 0) })
            for (c in vistas) lista.addView(linhaConta(c), lp(-1, -2, 8))
        }
        conteudo.addView(caixaBusca("Buscar e-mail ou aparelho") { mostra() }, lp(-1, -2, 12))
        conteudo.addView(lista)
        mostra()
    }

    private fun bolinha(cor: Int) = View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(cor) } }

    private fun linhaConta(c: Fb.Conta): View {
        val on = Fb.online(c)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = redondo(CARD, 14, if (on) 1 else 0, VERDE); setPadding(d(16), d(12), d(16), d(12))
        }
        val l1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        l1.addView(bolinha(if (on) VERDE else Color.parseColor("#4B5563")), LinearLayout.LayoutParams(d(10), d(10)).apply { rightMargin = d(10) })
        l1.addView(txt(c.email.ifBlank { c.uid }, 15f, INK, true).apply { isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.END },
            LinearLayout.LayoutParams(0, -2, 1f))
        val (st, cor) = when {
            !c.ativa -> "Desativada" to ERRO
            Fb.vencida(c) -> "Vencida" to AMARELO
            else -> when (Fb.atividade(c)) {
                Fb.Atividade.ATIVA -> "Ativa" to VERDE
                Fb.Atividade.POUCO -> "Pouco ativa" to AMARELO
                Fb.Atividade.PARADA -> "Parada" to SOFT
            }
        }
        l1.addView(txt(st, 12f, cor, true).apply { background = redondo(CARD2, 99); setPadding(d(10), d(4), d(10), d(4)) })
        card.addView(l1)
        card.addView(txt(if (on) "Online agora" else Fb.vistoTexto(c), 13f, if (on) VERDE else SOFT, on).apply { setPadding(d(20), d(4), 0, 0) }, lp(-1, -2))
        card.addView(txt("Usou ${Fb.tempo(c.minutosUso)} no total" + if (c.criadaEm > 0) " · desde ${Fb.data(c.criadaEm)}" else "", 13f, ACC)
            .apply { setPadding(d(20), d(2), 0, 0) }, lp(-1, -2))
        val extra = listOf(c.aparelho, if (c.versao.isNotBlank()) "v${c.versao}" else "", if (c.vence > 0) textoPrazo(c) else "").filter { it.isNotBlank() }
        if (extra.isNotEmpty()) card.addView(txt(extra.joinToString(" · "), 12f, SOFT).apply { setPadding(d(20), d(2), 0, 0) }, lp(-1, -2))
        toque(card) { opcoesConta(c) }
        return card
    }

    private fun opcoesConta(c: Fb.Conta) {
        val acoes = mutableListOf<Pair<String, () -> Unit>>()
        val base = if (c.vence > 0 && !Fb.vencida(c)) "a partir de ${Fb.data(c.vence)}" else "a partir de hoje"
        for ((dias, nome) in PRAZOS) acoes += "Pôr prazo: $nome ($base)" to { confirmaRenovar(c, dias) }
        if (c.vence > 0) acoes += "Deixar vitalício" to { confirmaRenovar(c, 0) }
        acoes += (if (c.ativa) "Desativar a conta" else "Reativar a conta") to {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(if (c.ativa) "Desativar ${c.email}?" else "Reativar ${c.email}?")
                .setMessage(if (c.ativa) "A pessoa sai do SoundBeat em até 15 minutos (com internet)." else "A pessoa volta a usar o SoundBeat.")
                .setPositiveButton(if (c.ativa) "Desativar" else "Reativar") { _, _ ->
                    trabalha({ Fb.ativar(c, !c.ativa) }) { erro -> if (erro != null) aviso(erro) else { aviso("Pronto"); contas = null; carrega() } }
                }.setNegativeButton("Cancelar", null).show()
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(c.email)
            .setItems(acoes.map { it.first }.toTypedArray()) { _, i -> acoes[i].second() }.show()
    }

    private fun confirmaRenovar(c: Fb.Conta, dias: Long) {
        val msg = if (dias <= 0) "${c.email} vai usar o SoundBeat para sempre."
        else {
            val base = maxOf(Fb.agora(), c.vence)
            "O acesso de ${c.email} vai até ${Fb.data(base + dias * 86_400_000L)}."
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(if (dias <= 0) "Deixar vitalício?" else "Pôr prazo?").setMessage(msg)
            .setPositiveButton("Confirmar") { _, _ ->
                trabalha({ Fb.renovar(c, dias) }) { erro -> if (erro != null) aviso(erro) else { aviso("Pronto"); contas = null; carrega() } }
            }.setNegativeButton("Cancelar", null).show()
    }
}
