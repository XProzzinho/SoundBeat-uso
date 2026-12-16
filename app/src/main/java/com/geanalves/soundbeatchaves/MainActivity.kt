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

/** App de chaves do SoundBeat: gera chaves com prazo e cuida das contas. Visual neon roxo/azul. */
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

    private enum class Aba { GERAR, CHAVES, CONTAS }
    private var aba = Aba.GERAR

    // o que foi escolhido na aba Gerar
    private var prazoDias = 30L
    private var quantidade = 1
    private var nota = ""
    private var geradas: List<String> = emptyList()
    private var geradasDias = 30L

    // listas carregadas
    private var chaves: List<Fb.Chave>? = null
    private var contas: List<Fb.Conta>? = null
    private var filtroChaves = 0   // 0 todas, 1 livres, 2 usadas
    private var busca = ""

    private val PRAZOS = listOf(30L to "30 dias", 90L to "90 dias", 365L to "1 ano", 0L to "Vitalício")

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

    private fun copia(s: String, oQue: String = "Chave copiada") {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("chave", s))
        aviso(oQue)
    }
    private fun compartilha(texto: String) {
        try {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, texto), "Mandar chave"))
        } catch (_: Exception) { copia(texto, "Texto copiado") }
    }
    /** o texto que vai para o cliente junto com a chave */
    private fun mensagem(lista: List<String>, dias: Long): String {
        val prazo = if (dias <= 0) "acesso vitalício" else "acesso de ${Fb.prazo(dias)}, contados a partir do dia em que você usar a chave"
        val cab = if (lista.size == 1) "Sua chave do SoundBeat ($prazo):" else "Suas chaves do SoundBeat ($prazo, uma por conta):"
        return cab + "\n\n" + lista.joinToString("\n") +
            "\n\nNo SoundBeat, toque em Criar conta, coloque seu e-mail, uma senha e a chave."
    }

    // ================================================================ entrar
    private fun login() {
        tela.removeAllViews(); roda = null
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(26), d(32), d(26), d(40)) }
        // fundo roxo até embaixo, ondas neon no pé e o conteúdo no meio da tela
        tela.addView(Neon.tela(this, col), FrameLayout.LayoutParams(-1, -1))
        col.addView(ImageView(this).apply { setImageResource(R.drawable.logo_soundbeat) }, lp(d(130), d(130), 6))
        col.addView(txt("Chaves do SoundBeat", 25f, INK, true).apply { gravity = Gravity.CENTER }, lp(-1, -2, 4))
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
            trabalha({ Fb.entrar(e, s) }) { r -> if (r != null) erro(r) else principal() }
        }
        col.addView(botaoLogin, lp(-1, -2, 16).apply { topMargin = d(4) })
    }

    // ================================================================ tela principal
    private lateinit var conteudo: LinearLayout

    private fun principal() {
        tela.removeAllViews(); botaoLogin = null
        window.statusBarColor = BG; window.navigationBarColor = Color.parseColor("#0A0A0A")
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tela.addView(col)

        // topo
        val topo = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(d(18), d(18), d(14), d(6)) }
        topo.addView(ImageView(this).apply { setImageResource(R.drawable.logo_soundbeat) }, LinearLayout.LayoutParams(d(40), d(40)).apply { rightMargin = d(10) })
        val t = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        t.addView(txt("Chaves do SoundBeat", 19f, INK, true)); t.addView(txt(Fb.email, 12f, SOFT))
        topo.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
        roda = ProgressBar(this).apply { visibility = View.GONE; indeterminateTintList = ColorStateList.valueOf(ACC) }
        topo.addView(roda, LinearLayout.LayoutParams(d(26), d(26)).apply { rightMargin = d(8) })
        topo.addView(pequeno("Sair", SOFT) {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Sair da conta?")
                .setPositiveButton("Sair") { _, _ -> Fb.sair(); chaves = null; contas = null; geradas = emptyList(); login() }
                .setNegativeButton("Cancelar", null).show()
        })
        col.addView(topo)

        // abas
        val abas = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(d(14), d(8), d(14), d(8)) }
        for ((a, nome) in listOf(Aba.GERAR to "Gerar", Aba.CHAVES to "Chaves", Aba.CONTAS to "Contas")) {
            abas.addView(pilula(nome, a == aba) { aba = a; busca = ""; principal() },
                LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = d(4); rightMargin = d(4) })
        }
        col.addView(abas)

        val sv = ScrollView(this).apply { isFillViewport = true }
        conteudo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(18), d(8), d(18), d(30)) }
        sv.addView(conteudo)
        col.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))

        when (aba) {
            Aba.GERAR -> abaGerar()
            Aba.CHAVES -> if (chaves == null || contas == null) carrega() else abaChaves()
            Aba.CONTAS -> if (chaves == null || contas == null) carrega() else abaContas()
        }
    }

    /** busca chaves e contas no banco e mostra a aba de novo */
    private fun carrega() {
        conteudo.removeAllViews()
        conteudo.addView(txt("Carregando…", 14f, SOFT).apply { gravity = Gravity.CENTER; setPadding(0, d(30), 0, 0) }, lp(-1, -2))
        trabalha({
            val (ch, e1) = Fb.chaves()
            val (co, e2) = Fb.contas()
            Triple(ch, co, e1 ?: e2)
        }) { (ch, co, erro) ->
            if (erro != null) {
                if (!Fb.logado) { login(); aviso(erro); return@trabalha }
                conteudo.removeAllViews()
                conteudo.addView(txt(erro, 14f, ERRO).apply { gravity = Gravity.CENTER; setPadding(0, d(30), 0, d(16)) }, lp(-1, -2))
                conteudo.addView(botao("Tentar de novo") { carrega() }, lp(-1, -2))
                return@trabalha
            }
            chaves = ch; contas = co
            principal()
        }
    }

    // ================================================================ aba Gerar
    private fun abaGerar() {
        val c = conteudo
        c.addView(titulo("PRAZO DO ACESSO"))
        val linha = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((dias, nome) in PRAZOS) {
            linha.addView(pilula(nome, dias == prazoDias) { prazoDias = dias; principal() }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = d(8) })
        }
        c.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(linha) }, lp(-1, -2, 4))
        c.addView(txt(if (prazoDias <= 0) "A conta usa o SoundBeat para sempre."
            else "O prazo começa a contar no dia em que a pessoa usa a chave.", 12f, SOFT).apply { setPadding(d(4), 0, 0, 0) }, lp(-1, -2, 14))

        c.addView(titulo("QUANTAS CHAVES"))
        val qtd = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val num = txt(quantidade.toString(), 22f, INK, true).apply { gravity = Gravity.CENTER }
        fun muda(n: Int) { quantidade = n.coerceIn(1, 50); num.text = quantidade.toString() }
        qtd.addView(pequeno("  −  ") { muda(quantidade - 1) })
        qtd.addView(num, LinearLayout.LayoutParams(d(70), -2))
        qtd.addView(pequeno("  +  ") { muda(quantidade + 1) })
        qtd.addView(View(this), LinearLayout.LayoutParams(d(10), 1))
        qtd.addView(pequeno("+10") { muda(quantidade + 10) })
        c.addView(qtd, lp(-1, -2, 14))

        c.addView(titulo("ANOTAÇÃO (OPCIONAL)"))
        val campoNota = campo("Ex.: para o João", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, nota)
        campoNota.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { nota = s?.toString().orEmpty() }
        })
        c.addView(campoNota, lp(-1, -2, 18))

        c.addView(botao("Gerar chaves") {
            val dias = prazoDias; val n = quantidade
            trabalha({ Fb.gerar(dias, n, nota) }) { (lista, erro) ->
                if (lista == null) { aviso(erro ?: "Não deu certo."); if (!Fb.logado) login(); return@trabalha }
                geradas = lista; geradasDias = dias; nota = ""; chaves = null
                principal()
            }
        }, lp(-1, -2, 20))

        if (geradas.isNotEmpty()) {
            val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = redondo(CARD, 16, 1, Color.parseColor("#3B2A5C")); setPadding(d(16), d(14), d(16), d(14)) }
            card.addView(txt(if (geradas.size == 1) "Chave criada" else "${geradas.size} chaves criadas", 16f, VERDE, true), lp(-1, -2, 2))
            card.addView(txt("Prazo: ${Fb.prazo(geradasDias)}", 13f, SOFT), lp(-1, -2, 10))
            for (k in geradas) {
                val l = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, d(6), 0, d(6)) }
                l.addView(txt(k, 16f, INK, true, mono = true), LinearLayout.LayoutParams(0, -2, 1f))
                l.addView(pequeno("Copiar") { copia(k) })
                l.addView(View(this), LinearLayout.LayoutParams(d(6), 1))
                l.addView(pequeno("Mandar") { compartilha(mensagem(listOf(k), geradasDias)) })
                card.addView(l)
            }
            if (geradas.size > 1) {
                val l = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, d(10), 0, 0) }
                l.addView(pequeno("Copiar todas") { copia(geradas.joinToString("\n"), "Chaves copiadas") })
                l.addView(View(this), LinearLayout.LayoutParams(d(8), 1))
                l.addView(pequeno("Mandar todas") { compartilha(mensagem(geradas, geradasDias)) })
                card.addView(l)
            }
            c.addView(card, lp(-1, -2))
        }
    }

    // ================================================================ aba Chaves
    private fun caixaBusca(dica: String, refaz: () -> Unit): EditText = campo(dica, InputType.TYPE_CLASS_TEXT, busca).apply {
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { busca = s?.toString().orEmpty(); refaz() }
        })
    }

    private fun abaChaves() {
        val todas = chaves ?: return
        val porChave = (contas ?: emptyList()).associateBy { it.chave }
        val livres = todas.count { !it.usada }
        conteudo.addView(txt("${todas.size} chaves · $livres livres · ${todas.size - livres} usadas", 13f, SOFT).apply { setPadding(d(4), 0, 0, d(8)) })
        val filtros = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Todas", "Livres", "Usadas").forEachIndexed { i, nome ->
            filtros.addView(pilula(nome, i == filtroChaves) { filtroChaves = i; principal() }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = d(8) })
        }
        filtros.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        filtros.addView(pequeno("Atualizar") { chaves = null; contas = null; carrega() })
        conteudo.addView(filtros, lp(-1, -2, 10))
        val ruins = todas.filter { it.defeito != null }
        if (ruins.isNotEmpty()) {
            val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = redondo(CARD2, 14, 1, AMARELO); setPadding(d(16), d(12), d(16), d(12)) }
            card.addView(txt(if (ruins.size == 1) "1 chave não funciona no SoundBeat" else "${ruins.size} chaves não funcionam no SoundBeat", 15f, AMARELO, true))
            card.addView(txt("Foram feitas à mão com algum campo errado (${ruins.first().defeito}). " +
                "Toque em Consertar para elas passarem a funcionar, com o mesmo prazo.", 13f, INK), lp(-1, -2, 8))
            card.addView(pequeno("Consertar") {
                trabalha({ Fb.consertar(ruins) }) { erro ->
                    if (erro != null) aviso(erro) else { aviso("Chaves consertadas"); chaves = null; contas = null; carrega() }
                }
            })
            conteudo.addView(card, lp(-1, -2, 12))
        }
        val lista = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun mostra() {
            lista.removeAllViews()
            val q = busca.trim().lowercase()
            val vistas = todas.filter {
                (filtroChaves == 0 || (filtroChaves == 1) == !it.usada) &&
                    (q.isEmpty() || it.id.lowercase().contains(q) || it.email.lowercase().contains(q) || it.nota.lowercase().contains(q))
            }
            if (vistas.isEmpty()) lista.addView(txt("Nenhuma chave aqui.", 14f, SOFT).apply { setPadding(d(4), d(16), 0, 0) })
            for (k in vistas) lista.addView(linhaChave(k, porChave[k.id]), lp(-1, -2, 8))
        }
        conteudo.addView(caixaBusca("Buscar chave, e-mail ou anotação") { mostra() }, lp(-1, -2, 12))
        conteudo.addView(lista)
        mostra()
    }

    private fun linhaChave(k: Fb.Chave, conta: Fb.Conta?): View {
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = redondo(CARD, 14); setPadding(d(16), d(12), d(16), d(12)) }
        val l1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        l1.addView(txt(k.id, 15f, INK, true, mono = true), LinearLayout.LayoutParams(0, -2, 1f))
        l1.addView(when {
            k.defeito != null -> txt("Com defeito", 12f, AMARELO, true)
            k.usada -> txt("Usada", 12f, SOFT, true)
            else -> txt("Livre", 12f, VERDE, true)
        })
        card.addView(l1)
        val partes = mutableListOf(Fb.prazo(k.dias))
        if (k.nota.isNotBlank()) partes += k.nota
        card.addView(txt(partes.joinToString(" · "), 13f, ACC), lp(-1, -2))
        if (k.usada) {
            val quem = k.email.ifBlank { conta?.email.orEmpty() }
            var s = "Usada por $quem" + if (k.usadaEm > 0) " em ${Fb.data(k.usadaEm)}" else ""
            if (conta != null && conta.chave == k.id) s += "\n" + textoPrazo(conta)
            card.addView(txt(s, 13f, SOFT), lp(-1, -2))
        } else if (k.criadaEm > 0) card.addView(txt("Criada em ${Fb.data(k.criadaEm)}", 12f, SOFT), lp(-1, -2))
        toque(card) { opcoesChave(k) }
        return card
    }

    private fun opcoesChave(k: Fb.Chave) {
        val itens = mutableListOf("Copiar a chave", "Mandar para alguém")
        if (!k.usada) itens += "Apagar a chave"
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(k.id)
            .setItems(itens.toTypedArray()) { _, i ->
                when (i) {
                    0 -> copia(k.id)
                    1 -> compartilha(mensagem(listOf(k.id), k.dias))
                    2 -> AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Apagar a chave ${k.id}?").setMessage("Ninguém vai conseguir usar essa chave depois.")
                        .setPositiveButton("Apagar") { _, _ ->
                            trabalha({ Fb.apagarChave(k.id) }) { erro ->
                                if (erro != null) aviso(erro) else { aviso("Chave apagada"); chaves = chaves?.filter { it.id != k.id }; principal() }
                            }
                        }.setNegativeButton("Cancelar", null).show()
                }
            }.show()
    }

    // ================================================================ aba Contas
    private fun textoPrazo(c: Fb.Conta) = when {
        c.vence <= 0 -> "Acesso vitalício"
        Fb.vencida(c) -> "Venceu em ${Fb.data(c.vence)}"
        else -> "Vence em ${Fb.data(c.vence)}"
    }

    private fun abaContas() {
        val todas = contas ?: return
        val vencidas = todas.count { Fb.vencida(it) }
        val desativadas = todas.count { !it.ativa }
        conteudo.addView(txt("${todas.size} contas · $vencidas vencidas · $desativadas desativadas", 13f, SOFT).apply { setPadding(d(4), 0, 0, d(8)) })
        val topo = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        topo.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        topo.addView(pequeno("Atualizar") { chaves = null; contas = null; carrega() })
        conteudo.addView(topo, lp(-1, -2, 10))
        val lista = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun mostra() {
            lista.removeAllViews()
            val q = busca.trim().lowercase()
            val vistas = todas.filter { q.isEmpty() || it.email.lowercase().contains(q) || it.chave.lowercase().contains(q) }
            if (vistas.isEmpty()) lista.addView(txt("Nenhuma conta aqui.", 14f, SOFT).apply { setPadding(d(4), d(16), 0, 0) })
            for (c in vistas) lista.addView(linhaConta(c), lp(-1, -2, 8))
        }
        conteudo.addView(caixaBusca("Buscar e-mail ou chave") { mostra() }, lp(-1, -2, 12))
        conteudo.addView(lista)
        mostra()
    }

    private fun linhaConta(c: Fb.Conta): View {
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = redondo(CARD, 14); setPadding(d(16), d(12), d(16), d(12)) }
        val l1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        l1.addView(txt(c.email.ifBlank { c.uid }, 15f, INK, true), LinearLayout.LayoutParams(0, -2, 1f))
        val (st, cor) = when {
            !c.ativa -> "Desativada" to ERRO
            Fb.vencida(c) -> "Vencida" to AMARELO
            else -> "Ativa" to VERDE
        }
        l1.addView(txt(st, 12f, cor, true))
        card.addView(l1)
        card.addView(txt(textoPrazo(c), 13f, ACC), lp(-1, -2))
        card.addView(txt("Chave ${c.chave}" + if (c.criadaEm > 0) " · desde ${Fb.data(c.criadaEm)}" else "", 12f, SOFT), lp(-1, -2))
        toque(card) { opcoesConta(c) }
        return card
    }

    private fun opcoesConta(c: Fb.Conta) {
        val acoes = mutableListOf<Pair<String, () -> Unit>>()
        val base = if (c.vence > 0 && !Fb.vencida(c)) "a partir de ${Fb.data(c.vence)}" else "a partir de hoje"
        for ((dias, nome) in PRAZOS.filter { it.first > 0 }) {
            acoes += "Renovar: mais $nome ($base)" to { confirmaRenovar(c, dias) }
        }
        if (c.vence > 0) acoes += "Deixar vitalício" to { confirmaRenovar(c, 0) }
        acoes += (if (c.ativa) "Desativar a conta" else "Reativar a conta") to {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(if (c.ativa) "Desativar ${c.email}?" else "Reativar ${c.email}?")
                .setMessage(if (c.ativa) "A pessoa sai do SoundBeat na próxima vez que o app conferir a conta (até 6 horas, com internet)." else "A pessoa volta a usar o SoundBeat.")
                .setPositiveButton(if (c.ativa) "Desativar" else "Reativar") { _, _ ->
                    trabalha({ Fb.ativar(c, !c.ativa) }) { erro -> if (erro != null) aviso(erro) else { aviso("Pronto"); chaves = null; contas = null; carrega() } }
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
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Renovar o acesso?").setMessage(msg)
            .setPositiveButton("Renovar") { _, _ ->
                trabalha({ Fb.renovar(c, dias) }) { erro -> if (erro != null) aviso(erro) else { aviso("Acesso renovado"); chaves = null; contas = null; carrega() } }
            }.setNegativeButton("Cancelar", null).show()
    }
}
