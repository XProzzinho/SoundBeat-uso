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
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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
    private val BG = Color.parseColor("#0C0C0C")
    private val CARD = Color.parseColor("#161616")
    private val CARD2 = Color.parseColor("#1C1C1A")
    private val INK = Color.parseColor("#F5F5F0")
    private val SOFT = Color.parseColor("#A3A39A")
    private val ACC = Color.parseColor("#38BDF8")
    private val ROXO = Color.parseColor("#1D4ED8")
    private val AZUL = Color.parseColor("#7DD3FC")
    private val VERDE = Color.parseColor("#86EFAC")
    private val ERRO = Color.parseColor("#FB7185")
    private val AMARELO = Color.parseColor("#FCD34D")

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var tela: FrameLayout
    private var ocupado = false

    // contas carregadas
    private var contas: List<Fb.Conta>? = null
    private var filtro = 0   // 0 todas, 1 online, 2 ativas, 3 paradas
    private var ordem = 0    // 0 online primeiro, 1 mais tempo de uso, 2 mais novas
    private enum class Aba { INICIO, SOUNDMUSIC, TV, TODOS, CLIENTES }
    private var subClientes = 0   // 0 pessoas, 1 bares com TV
    private var festaBox: LinearLayout? = null
    private var recados: List<Fb.Recado>? = null
    private var aba = Aba.INICIO
    private var detalhe: String? = null   // uid da conta aberta
    private var busca = ""
    private var naTela = false
    private val beatplay by lazy { BeatPlay(this) { if (!isFinishing && Fb.logado && !ocupado) { if (aba == Aba.TV) { mostraFesta(); antigosMudaram() } } } }

    private val PRAZOS = listOf(30L to "30 dias", 90L to "90 dias", 100L to "100 dias", 365L to "1 ano")

    private fun d(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        Fb.init(this)
        window.statusBarColor = BG; window.navigationBarColor = Color.parseColor("#0C0C0C")
        tela = FrameLayout(this).apply {
            setBackgroundColor(BG)
        }
        setContentView(tela); Fonte.liga(this)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        if (Fb.logado) { Aviso.liga(this); principal() } else login()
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
    private fun degrade(r: Int = 99) = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.parseColor("#38BDF8"), Color.parseColor("#3B82F6"), Color.parseColor("#1D4ED8"))).apply { cornerRadius = d(r).toFloat() }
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
        background = if (marcada) degrade() else redondo(CARD, 99, 1, Color.parseColor("#26324D"))
        setPadding(d(16), d(10), d(16), d(10))
        toque(this, f)
    }
    private fun pequeno(s: String, cor: Int = ACC, f: () -> Unit) = txt(s, 13f, cor, true).apply {
        background = redondo(CARD2, 99); setPadding(d(14), d(8), d(14), d(8)); toque(this, f)
    }
    private fun campo(dica: String, tipo: Int, valor: String = "") = EditText(this).apply {
        hint = dica; setHintTextColor(Color.parseColor("#6B7280")); setTextColor(INK); textSize = 16f
        isSingleLine = true; inputType = tipo; setText(valor)
        background = redondo(CARD, 14, 1, Color.parseColor("#26324D")); setPadding(d(16), d(14), d(16), d(14))
        setOnFocusChangeListener { v, foco -> v.background = redondo(CARD, 14, if (foco) 2 else 1, if (foco) ACC else Color.parseColor("#26324D")) }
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
        // nenhum erro aqui fecha o painel: se der problema, só avisa e a tela continua
        thread {
            val r = runCatching { f() }
            ui.post {
                ocupado = false; roda?.visibility = View.GONE; botaoLogin?.espera(false)
                if (isFinishing) return@post
                r.onSuccess { v -> try { pronto(v) } catch (_: Exception) { aviso("Algo deu errado nessa tela. Tenta de novo.") } }
                    .onFailure { aviso("Algo deu errado. Tenta de novo.") }
            }
        }
    }

    // ================================================================ entrar
    private fun login() {
        tela.removeAllViews(); roda = null
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(26), d(32), d(26), d(40)) }
        // fundo roxo até embaixo, ondas neon no pé e o conteúdo no meio da tela
        tela.addView(Neon.tela(this, col), FrameLayout.LayoutParams(-1, -1))
        col.addView(ImageView(this).apply { setImageResource(R.drawable.app_painel) }, lp(d(130), d(130), 6))
        col.addView(txt("Music Painel", 25f, INK, true).apply { gravity = Gravity.CENTER }, lp(-1, -2, 4))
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
            trabalha({ Fb.entrar(e, s) }) { r -> if (r != null) erro(r) else { contas = null; Aviso.liga(this); principal() } }
        }
        col.addView(botaoLogin, lp(-1, -2, 16).apply { topMargin = d(4) })
    }

    // ================================================================ tela principal
    private lateinit var conteudo: LinearLayout

    override fun onResume() { super.onResume(); naTela = true; ui.removeCallbacks(atualizaSozinho); ui.postDelayed(atualizaSozinho, 30_000)
        if (aba == Aba.TV && Fb.logado) { beatplay.liga(); mostraFesta() } }
    override fun onPause() { super.onPause(); naTela = false; ui.removeCallbacks(atualizaSozinho); beatplay.desliga() }

    /** a cada 30 segundos, com o painel aberto, busca as contas de novo (para o "online agora" ficar certo) */
    private val atualizaSozinho = object : Runnable {
        override fun run() {
            if (!naTela) return
            if (Fb.logado && !ocupado && ::conteudo.isInitialized && contas != null) {
                thread {
                    val (co, erro) = try { Fb.contas() } catch (_: Throwable) { null to "erro" }
                    ui.post {
                        try { if (erro == null && co != null && naTela && !ocupado && !isFinishing) { contas = co; Aviso.conhece(this@MainActivity, co); if (aba == Aba.INICIO || (aba == Aba.CLIENTES && subClientes == 0)) principal() } }
                        catch (_: Exception) {}
                    }
                }
            }
            ui.postDelayed(this, 30_000)
        }
    }

    private fun principal() {
        tela.removeAllViews(); botaoLogin = null
        window.statusBarColor = BG; window.navigationBarColor = Color.parseColor("#0C0C0C")
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tela.addView(col)

        // topo
        val topo = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(d(18), d(18), d(14), d(6)) }
        topo.addView(ImageView(this).apply { setImageResource(R.drawable.app_painel) }, LinearLayout.LayoutParams(d(40), d(40)).apply { rightMargin = d(10) })
        val t = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        t.addView(txt("Music Painel", 19f, INK, true)); t.addView(txt(Fb.email, 12f, SOFT))
        topo.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
        roda = ProgressBar(this).apply { visibility = View.GONE; indeterminateTintList = ColorStateList.valueOf(ACC) }
        topo.addView(roda, LinearLayout.LayoutParams(d(26), d(26)).apply { rightMargin = d(8) })
        topo.addView(pequeno("Sair", SOFT) {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Sair da conta?")
                .setPositiveButton("Sair") { _, _ -> Fb.sair(); contas = null; gerais = null; clientes = emptyList(); cliente = null; aba = Aba.INICIO; subClientes = 0; beatplay.desliga(); login() }
                .setNegativeButton("Cancelar", null).show()
        })
        col.addView(topo)

        val sv = ScrollView(this).apply { isFillViewport = true }
        conteudo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(18), d(8), d(18), d(30)) }
        sv.addView(conteudo)
        col.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))

        // barra de baixo azul, igual à do SoundMusic
        window.navigationBarColor = Color.parseColor("#1440A8")
        val abas = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.parseColor("#0B1A4A"), Color.parseColor("#1440A8"), Color.parseColor("#1D4ED8"))) }
        for ((a, par) in listOf(Aba.INICIO to (R.drawable.nav_resumo to "Início"), Aba.SOUNDMUSIC to (R.drawable.nav_cel to "SoundMusic"), Aba.TV to (R.drawable.nav_tv to "TV"),
                Aba.TODOS to (R.drawable.nav_todos to "Todos"), Aba.CLIENTES to (R.drawable.nav_contas to "Clientes"))) {
            val on = a == aba
            val cor = if (on) Color.WHITE else Color.parseColor("#A9C2F2")
            val b = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
            if (on) b.addView(View(this).apply { background = redondo(Color.WHITE, 3) }, LinearLayout.LayoutParams(d(28), d(3)).apply { bottomMargin = d(6) })
            b.addView(ImageView(this).apply { setImageResource(par.first); setColorFilter(cor) }, LinearLayout.LayoutParams(d(24), d(24)))
            b.addView(txt(par.second.uppercase(), 9.5f, cor, true).apply { letterSpacing = 0.06f; gravity = Gravity.CENTER; setPadding(0, d(4), 0, 0) })
            toque(b) { aba = a; detalhe = null; cliente = null; busca = ""; principal() }
            abas.addView(b, LinearLayout.LayoutParams(0, -1, 1f))
        }
        col.addView(abas, LinearLayout.LayoutParams(-1, d(64)))

        if (aba != Aba.TV) { beatplay.desliga(); festaBox = null }
        when {
            aba == Aba.TV -> { beatplay.liga(); if (gerais == null) carregaAnuncios() else { abaTv(); antigosMudaram() } }
            aba == Aba.CLIENTES && subClientes == 1 && detalhe == null -> { if (gerais == null) carregaAnuncios() else abaBares() }
            contas == null -> carrega()
            detalhe != null -> contas!!.firstOrNull { it.uid == detalhe }?.let { telaDetalhe(it) } ?: run { detalhe = null; principal() }
            aba == Aba.INICIO -> abaInicio()
            aba == Aba.SOUNDMUSIC -> abaSoundMusic()
            aba == Aba.TODOS -> abaTodos()
            else -> { abaClientesTopo(); abaContas() }
        }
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
            Aviso.conhece(this, co)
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

    private fun iconeNivel(c: Fb.Conta) = when (c.plano) { "prata" -> "🥈"; "premium" -> "⭐"; "dev" -> "👨‍💻"; else -> "💎" }
    private fun textoPrazo(c: Fb.Conta) = when {
        c.normal && Fb.vencida(c) -> "Plano normal · o Premium acabou em ${Fb.data(c.vence)}"
        c.normal -> "Plano normal (sem Premium)"
        c.vence <= 0 -> "${iconeNivel(c)} Premium ${c.nivel} · vitalício"
        else -> { val n = Fb.diasQueFaltam(c); "${iconeNivel(c)} Premium ${c.nivel} · " + (if (n == 1L) "falta 1 dia" else "faltam $n dias") + " · até ${Fb.data(c.vence)}" }
    }

    /** "vitalício" em dourado, com o símbolo do infinito pequeno na frente */
    private fun dourado(v: TextView, altura: Int) {
        v.setTextColor(Color.parseColor("#E9BC55"))
        v.paint.shader = android.graphics.LinearGradient(0f, 0f, 0f, v.lineHeight.toFloat(), intArrayOf(Color.parseColor("#FFE9A8"), Color.parseColor("#E9BC55"), Color.parseColor("#C8922E")), null, android.graphics.Shader.TileMode.CLAMP)
        val img = getDrawable(R.drawable.infinito_ouro)!!.apply { setBounds(0, 0, d(altura) * intrinsicWidth / intrinsicHeight, d(altura)) }
        v.setCompoundDrawables(img, null, null, null); v.compoundDrawablePadding = d(6); v.gravity = Gravity.CENTER_VERTICAL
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
        conteudo.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(filtros) }, lp(-1, -2, 8))
        val ordens = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        ordens.addView(txt("Ordem:", 12f, SOFT).apply { setPadding(d(4), 0, d(8), 0) })
        listOf("Online primeiro", "Mais tempo de uso", "Mais novas").forEachIndexed { i, nome ->
            ordens.addView(txt(nome, 12f, if (i == ordem) Color.WHITE else SOFT, true).apply {
                background = if (i == ordem) degrade() else redondo(CARD, 99); setPadding(d(12), d(6), d(12), d(6))
                toque(this) { ordem = i; principal() }
            }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = d(6) })
        }
        conteudo.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(ordens) }, lp(-1, -2, 10))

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
                } && (q.isEmpty() || it.email.lowercase().contains(q) || it.aparelho.lowercase().contains(q) || it.nota.lowercase().contains(q))
            }
            if (vistas.isEmpty()) lista.addView(txt("Nenhuma conta aqui.", 14f, SOFT).apply { setPadding(d(4), d(16), 0, 0) })
            val ordenadas = when (ordem) {
                1 -> vistas.sortedByDescending { it.minutosUso }
                2 -> vistas.sortedByDescending { it.criadaEm }
                else -> vistas
            }
            for (c in ordenadas) lista.addView(linhaConta(c), lp(-1, -2, 8))
        }
        conteudo.addView(caixaBusca("Buscar e-mail, anotação ou aparelho") { mostra() }, lp(-1, -2, 12))
        conteudo.addView(lista)
        mostra()
    }

    private fun bolinha(cor: Int) = View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(cor) } }

    /** banners prontos que o dono pode dar (os mesmos que vêm dentro do SoundMusic) */
    private val BANNERS_DONO = listOf("I Am Atomic 4K", "Statue Of God", "Statue Of God Rindo", "Jujutsu Kaisen Luta", "Jujutsu Kaisen Energia", "Ghost na Fumaça", "Palco em Chamas", "Sopro do Dragão")

    private fun escolheBannerPraDar(c: Fb.Conta) {
        trabalha({ try { Fb.liberados(c) } catch (_: Exception) { emptyList() } }) { tem ->
            val faltam = BANNERS_DONO.filter { it !in tem }
            if (faltam.isEmpty()) { aviso("Ela já tem todos os seus banners na biblioteca"); return@trabalha }
            if (c.normal || c.vence > 0) aviso("Fica na biblioteca dela, mas só aparece no app quando a conta for Premium vitalício")
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Adicionar à biblioteca de ${c.email}")
                .setItems(faltam.map { "✨  $it" }.toTypedArray()) { _, i ->
                    trabalha({ Fb.daBanner(c, faltam[i]) }) { e -> aviso(e ?: "“${faltam[i]}” foi pra biblioteca dela 🎬"); visuais.remove(c.uid); principal() }
                }.show()
        }
    }
    private fun escolheBannerPraTirar(c: Fb.Conta) {
        trabalha({ try { Fb.liberados(c) } catch (_: Exception) { emptyList() } }) { tem ->
            if (tem.isEmpty()) { aviso("A biblioteca de banners dela está vazia"); return@trabalha }
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Tirar da biblioteca de ${c.email}")
                .setItems(tem.map { "🗑  $it" }.toTypedArray()) { _, i ->
                    trabalha({ Fb.tiraDaLista(c, tem[i]) }) { e -> aviso(e ?: "Tirado da biblioteca dela"); visuais.remove(c.uid); principal() }
                }.show()
        }
    }

    /** foto e banner de cada conta (lidos uma vez e guardados enquanto o painel está aberto) */
    private val visuais = HashMap<String, Pair<Fb.Visual?, android.graphics.Bitmap?>>()
    private val buscandoVisual = HashSet<String>()
    private fun fotoDe(v: Fb.Visual): android.graphics.Bitmap? = when {
        v.avatar == "foto" && v.foto != null -> android.graphics.BitmapFactory.decodeByteArray(v.foto, 0, v.foto.size)
        v.avatar.startsWith("sb") -> resources.getIdentifier("av_${v.avatar}", "drawable", packageName).takeIf { it != 0 }?.let { android.graphics.BitmapFactory.decodeResource(resources, it) }
        else -> null
    }
    /** um quadro do vídeo do banner (pra mostrar na lista sem pesar) */
    private fun quadroDoBanner(uid: String, b: ByteArray?): android.graphics.Bitmap? {
        if (b == null) return null
        return try {
            val f = java.io.File(cacheDir, "banner_$uid.mp4").apply { writeBytes(b) }
            val r = android.media.MediaMetadataRetriever(); r.setDataSource(f.absolutePath)
            val q = r.getFrameAtTime(1_000_000) ?: r.frameAtTime; r.release(); q
        } catch (_: Exception) { null }
    }
    private fun pintaVisual(c: Fb.Conta, foto: FrameLayout, fundo: ImageView, sombra: View, chip: TextView) {
        val (v, quadro) = visuais[c.uid] ?: return
        if (v == null) return
        fotoDe(v)?.let { bm -> foto.removeAllViews(); foto.addView(ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setImageBitmap(bm) }, FrameLayout.LayoutParams(-1, -1)) }
        if (quadro != null) { fundo.setImageBitmap(quadro); fundo.visibility = View.VISIBLE; sombra.visibility = View.VISIBLE }
        val n = v.bannerNome.ifBlank { if (v.banner != null) "vídeo dela" else "" }
        if (n.isNotBlank() || v.liberados.isNotEmpty()) {
            chip.text = "🎬 " + (if (n.isNotBlank()) n else "sem banner") + (if (v.liberados.isNotEmpty()) "  ·  ${v.liberados.size} na biblioteca" else "")
            chip.visibility = View.VISIBLE
        }
    }

    private fun linhaConta(c: Fb.Conta): View {
        val on = Fb.online(c)
        // cartão: o banner da pessoa fica no fundo do cartão (escurecido pra ler)
        val cartaoConta = FrameLayout(this).apply {
            background = redondo(CARD, 14, if (on) 1 else 0, VERDE)
            outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(vw: View, o: android.graphics.Outline) { o.setRoundRect(0, 0, vw.width, vw.height, d(14).toFloat()) } }
            clipToOutline = true
        }
        val fundo = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; visibility = View.GONE }
        val sombra = View(this).apply { setBackgroundColor(Color.argb(185, 12, 12, 12)); visibility = View.GONE }
        cartaoConta.addView(fundo, FrameLayout.LayoutParams(-1, -1)); cartaoConta.addView(sombra, FrameLayout.LayoutParams(-1, -1))
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(16), d(12), d(16), d(12))
        }
        cartaoConta.addView(card, FrameLayout.LayoutParams(-1, -2))
        val l1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        // foto da pessoa (a que ela colocou no SoundMusic), com a bolinha de online no canto
        val fotoCx = FrameLayout(this)
        val foto = FrameLayout(this).apply {
            background = redondo(CARD2, 99)
            outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(vw: View, o: android.graphics.Outline) { o.setOval(0, 0, vw.width, vw.height) } }
            clipToOutline = true
            addView(txt(c.email.firstOrNull()?.uppercaseChar()?.toString() ?: "?", 16f, SOFT, true).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(-1, -1))
        }
        fotoCx.addView(foto, FrameLayout.LayoutParams(d(40), d(40)))
        fotoCx.addView(bolinha(if (on) VERDE else Color.parseColor("#4B5563")), FrameLayout.LayoutParams(d(12), d(12), Gravity.BOTTOM or Gravity.END))
        l1.addView(fotoCx, LinearLayout.LayoutParams(d(42), d(42)).apply { rightMargin = d(10) })
        l1.addView(txt(c.email.ifBlank { c.uid }, 15f, INK, true).apply { isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.END },
            LinearLayout.LayoutParams(0, -2, 1f))
        val (st, cor) = when {
            !c.ativa -> "Desativada" to ERRO
            Fb.vencida(c) -> "Normal" to AMARELO
            else -> when (Fb.atividade(c)) {
                Fb.Atividade.ATIVA -> "Ativa" to VERDE
                Fb.Atividade.POUCO -> "Pouco ativa" to AMARELO
                Fb.Atividade.PARADA -> "Parada" to SOFT
            }
        }
        l1.addView(txt(st, 12f, cor, true).apply { background = redondo(CARD2, 99); setPadding(d(10), d(4), d(10), d(4)) })
        card.addView(l1)
        card.addView(txt(if (on) "Online agora" else Fb.vistoTexto(c), 13f, if (on) VERDE else SOFT, on).apply { setPadding(d(52), d(4), 0, 0) }, lp(-1, -2))
        card.addView(txt("Usou ${Fb.tempo(c.minutosUso)} no total" + if (c.criadaEm > 0) " · desde ${Fb.data(c.criadaEm)}" else "", 13f, ACC)
            .apply { setPadding(d(52), d(2), 0, 0) }, lp(-1, -2))
        val extra = listOf(c.aparelho, if (c.versao.isNotBlank()) "v${c.versao}" else "", if (c.vence > 0 || c.normal) textoPrazo(c) else "").filter { it.isNotBlank() }
        if (extra.isNotEmpty()) card.addView(txt(extra.joinToString(" · "), 12f, SOFT).apply { setPadding(d(52), d(2), 0, 0) }, lp(-1, -2))
        if (c.nota.isNotBlank()) card.addView(txt("✎ ${c.nota}", 12f, AMARELO).apply { setPadding(d(52), d(4), 0, 0) }, lp(-1, -2))
        val chip = txt("", 12f, Color.WHITE, true).apply { visibility = View.GONE; setPadding(d(52), d(6), 0, 0) }
        card.addView(chip, lp(-1, -2))
        if (visuais.containsKey(c.uid)) pintaVisual(c, foto, fundo, sombra, chip)
        else if (buscandoVisual.add(c.uid)) trabalha({
            val v = try { Fb.visual(c) } catch (_: Exception) { null }
            v to (if (v != null && !v.semPermissao) quadroDoBanner(c.uid, v.banner) else null)
        }) { r -> buscandoVisual.remove(c.uid); visuais[c.uid] = r; pintaVisual(c, foto, fundo, sombra, chip) }
        toque(card) { detalhe = c.uid; principal() }
        card.setOnLongClickListener { opcoesConta(c); true }
        return cartaoConta
    }

    // ================================================================ detalhe de uma conta
    private fun infoLinha(rotulo: String, valor: String, cor: Int = INK): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; setPadding(0, d(9), 0, d(9))
        addView(txt(rotulo, 13f, SOFT), LinearLayout.LayoutParams(d(130), -2))
        addView(txt(valor, 14f, cor, true), LinearLayout.LayoutParams(0, -2, 1f))
    }

    /** foto, nome e banner que a pessoa colocou no SoundMusic (lido da conta dela) */
    private fun mostraVisual(c: Fb.Conta, fotoBox: FrameLayout, nomeApp: TextView, caixaBanner: LinearLayout) {
        trabalha({ try { Fb.visual(c) } catch (_: Exception) { null } }) { v ->
            if (v == null || detalhe != c.uid) return@trabalha
            if (v.semPermissao) {
                caixaBanner.visibility = View.VISIBLE
                caixaBanner.addView(txt("Pra ver a foto e o banner da pessoa aqui, publique as regras novas do banco no Firebase (Firestore › Regras).", 12f, AMARELO).apply {
                    background = redondo(CARD, 12); setPadding(d(14), d(10), d(14), d(10)) })
                return@trabalha
            }
            if (v.nome.isNotBlank()) { nomeApp.text = "“${v.nome}” no SoundMusic"; nomeApp.visibility = View.VISIBLE }
            if (v.liberados.isNotEmpty()) { caixaBanner.visibility = View.VISIBLE
                caixaBanner.addView(txt("✨  Biblioteca de banners dela: " + v.liberados.joinToString(", "), 13f, AMARELO, true).apply { setPadding(d(4), 0, 0, d(8)) }) }
            val avRes = if (v.avatar.startsWith("sb")) resources.getIdentifier("av_${v.avatar}", "drawable", packageName).takeIf { it != 0 } else null
            val bmp = if (v.avatar == "foto" && v.foto != null) android.graphics.BitmapFactory.decodeByteArray(v.foto, 0, v.foto.size) else null
            if (avRes != null || bmp != null) {
                fotoBox.removeAllViews()
                val iv = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; if (bmp != null) setImageBitmap(bmp) else setImageResource(avRes!!) }
                fotoBox.addView(iv, FrameLayout.LayoutParams(-1, -1))
                fotoBox.outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(vw: View, o: android.graphics.Outline) { o.setOval(0, 0, vw.width, vw.height) } }
                fotoBox.clipToOutline = true
            }
            val b = v.banner ?: return@trabalha
            caixaBanner.visibility = View.VISIBLE
            caixaBanner.addView(txt("🎬  Banner do perfil · " + when {
                v.bannerNome.isNotBlank() -> v.bannerNome + (if (v.bannerDoDono) " (você colocou)" else "")
                v.bannerDoDono -> "vídeo que você colocou"
                else -> "vídeo que a pessoa escolheu"
            }, 13f, SOFT, true).apply { setPadding(d(4), 0, 0, d(6)) })
            val f = java.io.File(cacheDir, "banner_${c.uid}.mp4").apply { writeBytes(b) }
            val box = FrameLayout(this).apply {
                background = redondo(CARD, 14)
                outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(vw: View, o: android.graphics.Outline) { o.setRoundRect(0, 0, vw.width, vw.height, d(14).toFloat()) } }
                clipToOutline = true
            }
            box.addView(videoLoop(f), FrameLayout.LayoutParams(-1, -1))
            caixaBanner.addView(box, LinearLayout.LayoutParams(-1, d(130)))
        }
    }

    /** vídeo em loop, sem som, cobrindo o espaço (corta as sobras) */
    private fun videoLoop(f: java.io.File): View = android.view.TextureView(this).apply {
        var mp: android.media.MediaPlayer? = null
        fun acerta(vw: Int, vh: Int) {
            if (vw <= 0 || vh <= 0 || width <= 0 || height <= 0) return
            val k = maxOf(width.toFloat() / vw, height.toFloat() / vh)
            setTransform(android.graphics.Matrix().apply { setScale(vw * k / width, vh * k / height, width / 2f, height / 2f) })
        }
        surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: android.graphics.SurfaceTexture, w: Int, h: Int) {
                try { mp = android.media.MediaPlayer().apply {
                    setDataSource(f.absolutePath); setSurface(android.view.Surface(st)); isLooping = true; setVolume(0f, 0f)
                    setOnVideoSizeChangedListener { _, vw, vh -> acerta(vw, vh) }
                    setOnPreparedListener { it.start(); acerta(it.videoWidth, it.videoHeight) }
                    prepareAsync() } } catch (_: Exception) {}
            }
            override fun onSurfaceTextureSizeChanged(st: android.graphics.SurfaceTexture, w: Int, h: Int) {}
            override fun onSurfaceTextureDestroyed(st: android.graphics.SurfaceTexture): Boolean { try { mp?.release() } catch (_: Exception) {}; mp = null; return true }
            override fun onSurfaceTextureUpdated(st: android.graphics.SurfaceTexture) {}
        }
    }

    private fun telaDetalhe(c: Fb.Conta) {
        val on = Fb.online(c)
        conteudo.addView(pequeno("‹  Voltar", SOFT) { detalhe = null; principal() }.apply { }, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = d(12) })
        // cabeçalho
        val topo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(d(18), d(18), d(18), d(18))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#0B1A4A"), Color.parseColor("#1440A8"), Color.parseColor("#38BDF8"))).apply { cornerRadius = d(16).toFloat() }
        }
        val inicial = c.email.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
        val l1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val fotoBox = FrameLayout(this)
        val nomeApp = txt("", 13f, Color.WHITE, true).apply { visibility = View.GONE }
        val caixaBanner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        mostraVisual(c, fotoBox, nomeApp, caixaBanner)
        l1.addView(fotoBox, LinearLayout.LayoutParams(d(54), d(54)).apply { rightMargin = d(14) })
        fotoBox.addView(txt(inicial, 24f, Color.parseColor("#1D4ED8"), true).apply { gravity = Gravity.CENTER; background = redondo(Color.WHITE, 99) }, FrameLayout.LayoutParams(-1, -1))
        val nt = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        nt.addView(nomeApp)
        nt.addView(txt(c.email.ifBlank { c.uid }, 16f, Color.WHITE, true))
        nt.addView(txt(if (on) "● Online agora" else Fb.vistoTexto(c), 13f, if (on) VERDE else Color.parseColor("#C7D7FA"), on))
        l1.addView(nt, LinearLayout.LayoutParams(0, -2, 1f))
        topo.addView(l1)
        conteudo.addView(topo, lp(-1, -2, 12))
        conteudo.addView(caixaBanner, lp(-1, -2, 12))

        // números
        val nums = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val diasConta = if (c.criadaEm > 0) ((Fb.agora() - c.criadaEm) / 86_400_000L + 1).coerceAtLeast(1) else 1
        nums.addView(numero2(Fb.tempo(c.minutosUso), "tempo total"), LinearLayout.LayoutParams(0, -2, 1f))
        nums.addView(numero2(Fb.tempo(c.minutosUso / diasConta), "média por dia"), LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = d(8) })
        conteudo.addView(nums, lp(-1, -2, 12))

        // informações
        val (st, cor) = when {
            !c.ativa -> "Desativada" to ERRO
            Fb.vencida(c) -> "Normal" to AMARELO
            else -> when (Fb.atividade(c)) {
                Fb.Atividade.ATIVA -> "Ativa (usou nos últimos 7 dias)" to VERDE
                Fb.Atividade.POUCO -> "Pouco ativa (usou nos últimos 30 dias)" to AMARELO
                Fb.Atividade.PARADA -> "Parada" to SOFT
            }
        }
        val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = redondo(CARD, 14); setPadding(d(16), d(6), d(16), d(6)) }
        info.addView(infoLinha("Situação", st, cor))
        info.addView(infoLinha("Acesso", textoPrazo(c)).also { val v = (it as LinearLayout).getChildAt(1) as TextView; if (c.vence <= 0 && !c.normal) dourado(v, 11) else if (!Fb.vencida(c)) v.setTextColor(Color.parseColor("#C9CDD3")) })
        info.addView(infoLinha("Conta desde", if (c.criadaEm > 0) Fb.dataHora(c.criadaEm) else "—"))
        info.addView(infoLinha("Última vez online", if (c.visto > 0) Fb.dataHora(c.visto) else "Nunca"))
        info.addView(infoLinha("Aparelho", c.aparelho.ifBlank { "—" }))
        info.addView(infoLinha("Versão do app", if (c.versao.isNotBlank()) "v${c.versao}" else "—"))
        if (c.nota.isNotBlank()) info.addView(infoLinha("Anotação", c.nota, AMARELO))
        conteudo.addView(info, lp(-1, -2, 14))

        // ações, separadas por assunto
        fun grupo(nome: String, itens: List<Triple<String, String, () -> Unit>>, perigo: Boolean = false) {
            conteudo.addView(titulo(nome))
            val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = redondo(CARD, 16); setPadding(d(4), d(2), d(4), d(2)) }
            itens.forEachIndexed { k, (ic, t, f) ->
                if (k > 0) card.addView(View(this).apply { setBackgroundColor(Color.parseColor("#232B3D")) }, LinearLayout.LayoutParams(-1, 1).apply { leftMargin = d(58) })
                val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(d(12), d(12), d(12), d(12)) }
                r.addView(txt(ic, 18f, Color.WHITE).apply { gravity = Gravity.CENTER
                    background = redondo(if (perigo) Color.parseColor("#3B1220") else Color.parseColor("#172554"), 12) }, LinearLayout.LayoutParams(d(38), d(38)).apply { rightMargin = d(12) })
                r.addView(txt(t, 15f, if (perigo) ERRO else INK, true), LinearLayout.LayoutParams(0, -2, 1f))
                r.addView(txt("›", 22f, if (perigo) ERRO else ACC, true))
                toque(r, f); card.addView(r)
            }
            conteudo.addView(card, lp(-1, -2, 14))
        }
        grupo("PREMIUM · CELULAR + TV", listOf(
            Triple(iconeNivel(c), "Nível: Premium ${c.nivel}") { escolhePlano(c) },
            Triple("⏱", "Prazo: ${textoPrazo(c)}") { opcoesPrazo(c) }))
        grupo("VISUAL DO PERFIL · NO CELULAR", listOf(
            Triple("✨", "Adicionar banner na biblioteca") { escolheBannerPraDar(c) },
            Triple("🗑", "Tirar banner da biblioteca") { escolheBannerPraTirar(c) }))
        grupo("CONTATO · SÓ NO PAINEL", listOf(
            Triple("✎", if (c.nota.isBlank()) "Escrever anotação" else "Mudar anotação") { pedeNota(c) },
            Triple("⧉", "Copiar e-mail") { copia(c.email) },
            Triple("✉", "Mandar e-mail") {
                try { startActivity(Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:" + c.email)).putExtra(Intent.EXTRA_SUBJECT, "SoundMusic")) }
                catch (_: Exception) { aviso("Nenhum app de e-mail encontrado") }
            }))
        grupo("CONTA · CELULAR + TV", listOf(Triple(if (c.ativa) "⛔" else "✓", if (c.ativa) "Desativar a conta" else "Reativar a conta") { confirmaAtivar(c) }), perigo = c.ativa)
    }

    // ================================================================ recados (sugestões e problemas)
    private fun abaRecados() {
        val l = recados
        if (l == null) {
            conteudo.addView(txt("Carregando os recados…", 14f, SOFT).apply { setPadding(d(4), d(10), 0, 0) })
            trabalha({ Fb.recados() }) { (lista, erro) -> if (lista == null) { conteudo.removeAllViews(); conteudo.addView(txt(erro ?: "Não deu pra ler", 14f, ERRO)) } else { recados = lista; principal() } }
            return
        }
        conteudo.addView(titulo("SUGESTÕES E PROBLEMAS"))
        val topo = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        topo.addView(txt(if (l.isEmpty()) "Nenhum recado ainda." else "${l.size} recado${if (l.size == 1) "" else "s"}. Toque num pra ver as opções.", 14f, SOFT), LinearLayout.LayoutParams(0, -2, 1f))
        topo.addView(pequeno("Atualizar") { recados = null; principal() })
        conteudo.addView(topo, lp(-1, -2, 12))
        if (l.isEmpty()) conteudo.addView(txt("Quando alguém mandar uma sugestão ou problema pelo SoundMusic (Configurações › Sugestões e problemas), aparece aqui.", 13f, SOFT))
        for (r in l) {
            val (ic, nomeTipo, cor) = when (r.tipo) { "problema" -> Triple("🐞", "Problema", ERRO); "falta" -> Triple("🧩", "Está faltando", AMARELO); else -> Triple("💡", "Sugestão", ACC) }
            val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = redondo(CARD, 16); setPadding(d(16), d(14), d(16), d(14)) }
            val l1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            l1.addView(txt("$ic  $nomeTipo", 13f, cor, true), LinearLayout.LayoutParams(0, -2, 1f))
            l1.addView(txt(Fb.dataHora(r.quando), 11f, SOFT))
            card.addView(l1)
            card.addView(txt(r.texto, 15f, INK).apply { setPadding(0, d(8), 0, d(8)) })
            val nv = when (r.nivel) { "prata" -> "🥈 Prata"; "ouro" -> "⭐ Ouro"; "diamante" -> "💎 Diamante"; "dev" -> "👨‍💻 Dev"; else -> "Sem Premium" }
            card.addView(txt("${r.nome.ifBlank { r.email }} · $nv · v${r.versao}", 12f, SOFT))
            toque(card) {
                val ops = arrayOf("👤  Abrir a conta dessa pessoa", "⧉  Copiar o texto", "🗑  Apagar o recado")
                AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("$ic  $nomeTipo")
                    .setItems(ops) { _, i ->
                        when (i) {
                            0 -> { aba = Aba.CLIENTES; subClientes = 0; detalhe = r.uid; principal() }
                            1 -> { (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("recado", r.texto)); aviso("Texto copiado") }
                            else -> trabalha({ Fb.apagaRecado(r.id) }) { e -> if (e != null) aviso(e) else { recados = recados?.filter { it.id != r.id }; principal() } }
                        }
                    }.show()
            }
            conteudo.addView(card, lp(-1, -2, 10))
        }
    }

    private fun numero2(valor: String, nome: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; background = redondo(CARD, 14); setPadding(d(14), d(12), d(14), d(12))
        addView(txt(valor, 18f, ACC, true)); addView(txt(nome, 12f, SOFT))
    }

    private fun copia(s: String) {
        (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("email", s))
        aviso("E-mail copiado")
    }

    private fun pedeNota(c: Fb.Conta) {
        val et = campo("Ex.: meu primo, vizinho da rua 3…", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, c.nota)
        val box = FrameLayout(this).apply { setPadding(d(20), d(8), d(20), 0); addView(et) }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Anotação de ${c.email}")
            .setMessage("Só você vê. Serve pra lembrar quem é a pessoa.").setView(box)
            .setPositiveButton("Salvar") { _, _ ->
                val t = et.text.toString().trim().take(120)
                trabalha({ Fb.anotar(c, t) }) { erro -> if (erro != null) aviso(erro) else { aviso("Anotação salva"); contas = null; carrega() } }
            }.setNegativeButton("Cancelar", null).show()
    }

    private fun opcoesPrazo(c: Fb.Conta) {
        val base = if (c.vence > 0 && !Fb.vencida(c)) "a partir de ${Fb.data(c.vence)}" else "a partir de hoje"
        val acoes = mutableListOf<Pair<String, () -> Unit>>()
        acoes += "✏  Premium por quantos dias? (você digita)" to { digitaDias(c) }
        for ((dias, nome) in PRAZOS) acoes += "Mais ${nome} de Premium ($base)" to { confirmaRenovar(c, dias) }
        if (c.vence > 0 || c.normal) acoes += "⭐  Deixar Premium (vitalício)" to { confirmaRenovar(c, 0) }
        if (!c.normal) acoes += "✖  Tirar o Premium" to { confirmaTirar(c) }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Premium de ${c.email}")
            .setItems(acoes.map { it.first }.toTypedArray()) { _, i -> acoes[i].second() }.show()
    }

    private fun confirmaAtivar(c: Fb.Conta) {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (c.ativa) "Desativar ${c.email}?" else "Reativar ${c.email}?")
            .setMessage(if (c.ativa) "A pessoa sai do SoundMusic em até 15 minutos (com internet)." else "A pessoa volta a usar o SoundMusic.")
            .setPositiveButton(if (c.ativa) "Desativar" else "Reativar") { _, _ ->
                trabalha({ Fb.ativar(c, !c.ativa) }) { erro -> if (erro != null) aviso(erro) else { aviso("Pronto"); contas = null; carrega() } }
            }.setNegativeButton("Cancelar", null).show()
    }

    private var antigosVistos = ""
    /** anúncios antigos deste celular: os "Anuncie aqui" saem (agora vão pela internet), os outros aparecem na lista */
    private fun antigosMudaram() {
        if (gerais?.prontos == true) beatplay.anuncios.filter { it.pronto }.forEach { beatplay.tiraAnuncio(it.id) }
        val k = beatplay.anuncios.filter { !it.pronto }.joinToString { it.id + it.ativo }
        if (k != antigosVistos && gerais != null && cliente == null) { antigosVistos = k; principal() }
    }

    // ================================================================ festa (estilo na TV, pelo BeatPlay deste celular)
    private fun mostraFesta() {
        val alvo = festaBox ?: return
        if (alvo.parent == null) return
        alvo.removeAllViews()
        alvo.addView(titulo("ESTILO DA FESTA NA TV"))
        fun recado(s: String, cor: Int = SOFT) = alvo.addView(txt(s, 14f, cor).apply { setPadding(d(4), d(4), d(4), d(14)) }, lp(-1, -2))
        fun baixar(s: String) = alvo.addView(botao(s) {
            try { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/XProzzinho/SoundBeat/releases/latest/download/SoundBeat.apk"))) }
            catch (_: Exception) { aviso("Nenhum navegador encontrado") }
        }, lp(-1, -2))
        when (beatplay.situacao) {
            BeatPlay.Situacao.LIGANDO -> recado("Falando com o SoundMusic…")
            BeatPlay.Situacao.SEM_APP -> { recado("O SoundMusic não está instalado neste celular. O estilo é trocado por ele.", AMARELO); baixar("Baixar o SoundMusic") }
            BeatPlay.Situacao.ANTIGO -> { recado("O SoundMusic deste celular é antigo. Atualize pra trocar o estilo por aqui.", AMARELO); baixar("Atualizar o SoundMusic") }
            BeatPlay.Situacao.PRONTO -> {
                recado("Toque num estilo. As TVs ligadas no SoundMusic deste celular trocam na hora.")
                for (e in beatplay.estilos) {
                    val marcado = e.chave == beatplay.atual
                    val card = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                        background = redondo(if (marcado) CARD2 else CARD, 14, if (marcado) 2 else 1, if (marcado) ACC else Color.parseColor("#26324D"))
                        setPadding(d(16), d(12), d(16), d(12))
                    }
                    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    col.addView(txt(e.nome, 15f, INK, true))
                    if (e.descricao.isNotBlank()) col.addView(txt(e.descricao, 12f, SOFT))
                    card.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
                    if (marcado) card.addView(txt("Na TV", 12f, ACC, true).apply { setPadding(d(10), 0, 0, 0) })
                    toque(card) { if (!marcado && !beatplay.escolhe(e.chave)) aviso("O SoundMusic não respondeu. Tenta de novo.") }
                    alvo.addView(card, lp(-1, -2, 8))
                }
            }
        }
    }

    // ================================================================ anúncios (pela internet, em todos os BeatPlay)
    private var gerais: Fb.Anuncios? = null
    private var divulga: Fb.Divulga? = null
    private var clientes: List<Fb.Cliente> = emptyList()
    private var cliente: String? = null          // cliente aberto
    private var buscaCliente = ""
    private val miniaturas = HashMap<String, android.graphics.Bitmap>()
    private val MAX_ANUNCIOS = 20

    private fun carregaAnuncios() {
        conteudo.removeAllViews()
        conteudo.addView(txt("Carregando…", 14f, SOFT).apply { gravity = Gravity.CENTER; setPadding(0, d(30), 0, 0) }, lp(-1, -2))
        trabalha({
            divulga = try { Fb.divulga() } catch (_: Exception) { null }
            var r = Fb.anunciosEClientes()
            // os dois "Anuncie aqui" que já vêm prontos entram nos gerais uma vez só (se apagar, não voltam)
            if (r.first?.prontos == false) {
                val imgs = listOf("anuncio1.jpg", "anuncio2.jpg").map { n -> assets.open("anuncios/$n").use { it.readBytes() } }
                if (Fb.poeAnuncios(null, imgs, prontos = true) == null) r = Fb.anunciosEClientes()
            }
            r
        }) { (g, cl, erro) ->
            if (aba != Aba.TV && !(aba == Aba.CLIENTES && subClientes == 1)) { if (g != null) { gerais = g; clientes = cl }; return@trabalha }
            if (g == null) {
                if (!Fb.logado) { login(); aviso(erro ?: "Entre de novo."); return@trabalha }
                conteudo.removeAllViews()
                conteudo.addView(txt(erro ?: "Não deu certo.", 14f, ERRO).apply { gravity = Gravity.CENTER; setPadding(0, d(30), 0, d(16)) }, lp(-1, -2))
                conteudo.addView(botao("Tentar de novo") { carregaAnuncios() }, lp(-1, -2))
                return@trabalha
            }
            gerais = g; clientes = cl
            principal()
            val y = rolagem; rolagem = 0
            if (y > 0) (conteudo.parent as? ScrollView)?.let { sv -> sv.post { sv.scrollTo(0, y) } }
        }
    }
    /** faz uma mudança no banco e mostra de novo */
    private fun mudaAnuncio(f: () -> String?) = trabalha(f) { erro -> if (erro != null) aviso(erro) else { rolagem = (conteudo.parent as? ScrollView)?.scrollY ?: 0; carregaAnuncios() } }
    private var rolagem = 0   // depois de uma mudança a tela volta no mesmo lugar

    /** o quadradinho com a imagem: mostra a guardada ou baixa por trás */
    private fun miniatura(a: String, acesa: Boolean) = ImageView(this).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER; setBackgroundColor(Color.BLACK); alpha = if (acesa) 1f else 0.45f
        val pronta = miniaturas[a]
        if (pronta != null) setImageBitmap(pronta) else thread {
            val b = try { Fb.fotoAnuncio(a)?.let { android.graphics.BitmapFactory.decodeFile(it.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }) } } catch (_: Throwable) { null }
            if (b != null) ui.post { miniaturas[a] = b; setImageBitmap(b) }
        }
    }
    private fun cartaoAnuncio(img: ImageView, ativo: Boolean, apaga: String, alterna: () -> Unit, tira: () -> Unit, onde: String? = null, escolhe: () -> Unit = {}) {
        val fora = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = redondo(if (ativo) CARD2 else CARD, 14, if (ativo) 2 else 1, if (ativo) ACC else Color.parseColor("#26324D"))
            setPadding(d(10), d(10), d(12), d(10))
        }
        val card = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fora.addView(card)
        card.addView(img, LinearLayout.LayoutParams(d(128), d(72)).apply { rightMargin = d(12) })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(txt(if (ativo) "Passando" else "Parado", 15f, if (ativo) ACC else SOFT, true))
        col.addView(txt(if (ativo) "Toque pra parar" else "Toque pra passar", 12f, SOFT))
        card.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(pequeno("Apagar", ERRO) {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Apagar este anúncio?").setMessage(apaga)
                .setPositiveButton("Apagar") { _, _ -> tira() }.setNegativeButton("Cancelar", null).show()
        })
        toque(card) { alterna() }
        if (onde != null) fora.addView(txt("Onde passa: $onde  ›", 14f, ACC, true).apply {
            background = redondo(BG, 10); setPadding(d(12), d(11), d(12), d(11)); toque(this, escolhe)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = d(10) })
        conteudo.addView(fora, lp(-1, -2, 8))
    }
    private fun nomeCliente(c: Fb.Cliente) = c.nome.ifBlank { "Cliente ${c.codigo}" }
    /** "todos", "todos, menos Bar do João", "só Bar do João", "3 clientes" */
    private fun ondePassa(a: String, canto: Boolean, g: Fb.Anuncios): String {
        val (sim, nao) = clientes.partition { it.recebe(a, canto, g) }
        return if (a in g.lista(canto)) when (nao.size) { 0 -> "todos os clientes"; 1 -> "todos, menos ${nomeCliente(nao[0])}"; else -> "todos, menos ${nao.size} clientes" }
        else when (sim.size) { 0 -> "nenhum cliente"; 1 -> "só ${nomeCliente(sim[0])}"; else -> "só ${sim.size} clientes" }
    }
    /** a lista pra marcar em quais clientes o anúncio passa */
    private fun pedeOnde(a: String, canto: Boolean, g: Fb.Anuncios) {
        val cl = clientes.toList()
        val nomes = listOf("Clientes novos (quem instalar depois)") + cl.map { it.nome.ifBlank { "Sem nome" } + " · " + it.codigo }
        val marcas = BooleanArray(nomes.size) { if (it == 0) a in g.lista(canto) else cl[it - 1].recebe(a, canto, g) }
        val dlg = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Onde esse anúncio passa?")
            .setMultiChoiceItems(nomes.toTypedArray(), marcas) { _, i, v -> marcas[i] = v }
            .setPositiveButton("Salvar") { _, _ ->
                val marcados = cl.filterIndexed { i, _ -> marcas[i + 1] }.map { it.id }.toSet()
                mudaAnuncio { Fb.escolheOnde(a, canto, marcas[0], marcados, g, cl) }
            }.setNegativeButton("Cancelar", null).setNeutralButton("Marcar todos", null).create()
        dlg.show()
        // este botão não fecha a lista: marca tudo, ou desmarca se já estava tudo marcado
        dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            val v = !marcas.all { it }
            for (i in marcas.indices) { marcas[i] = v; dlg.listView.setItemChecked(i, v) }
        }
    }
    /** na tela do cliente: liga ou desliga nele cada anúncio da lista geral */
    private fun geraisNoCliente(c: Fb.Cliente, g: Fb.Anuncios, canto: Boolean) {
        val ids = g.divididos(canto); if (ids.isEmpty()) return
        conteudo.addView(txt("Da lista geral: toque pra ligar ou desligar neste cliente.", 13f, SOFT).apply { setPadding(d(4), 0, d(4), d(8)) }, lp(-1, -2))
        for (a in ids) {
            val sim = c.recebe(a, canto, g); val parado = a in g.parados
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(d(10), d(8), d(12), d(8))
                background = redondo(if (sim) CARD2 else CARD, 14, 1, if (sim) ACC else Color.parseColor("#26324D"))
            }
            card.addView(miniatura(a, sim && !parado), LinearLayout.LayoutParams(d(96), d(54)).apply { rightMargin = d(12) })
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(txt(if (sim) "✓  Passa aqui" else "Não passa aqui", 15f, if (sim) ACC else SOFT, true))
            if (parado) col.addView(txt("Parado em todos", 12f, AMARELO))
            card.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            toque(card) {
                val marcados = clientes.filter { if (it.id == c.id) !sim else it.recebe(a, canto, g) }.map { it.id }.toSet()
                mudaAnuncio { Fb.escolheOnde(a, canto, a in g.lista(canto), marcados, g, clientes) }
            }
            conteudo.addView(card, lp(-1, -2, 8))
        }
        conteudo.addView(View(this), lp(1, d(10)))
    }
    /** a lista de anúncios dos gerais (alvo = null) ou de um cliente, com o botão de pôr */
    private fun listaAnuncios(c: Fb.Cliente?, g: Fb.Anuncios, canto: Boolean, botaoPor: String) {
        val ids = (if (c == null) g.divididos(canto) else c.proprios(canto, g)).filter { it != divulga?.anuncio }   // o do QR Code fica na seção dele
        val parados = if (c == null) g.parados else c.anuncios.parados
        for (a in ids) {
            val parado = a in parados
            cartaoAnuncio(miniatura(a, !parado), !parado, if (c == null) "Ele sai de todos os clientes." else "Ele sai da TV desse cliente.",
                { mudaAnuncio { Fb.paraAnuncio(c?.id, a, !parado) } }, { mudaAnuncio { Fb.apagaAnuncio(a, canto, g, clientes) } },
                ondePassa(a, canto, g)) { pedeOnde(a, canto, g) }
        }
        if (ids.size < MAX_ANUNCIOS) conteudo.addView(botao(botaoPor) { escolheImagens(c?.id, canto) }, lp(-1, -2, 18).apply { topMargin = d(4) })
    }
    private fun paragrafo(s: String) = conteudo.addView(txt(s, 14f, SOFT).apply { setPadding(d(4), d(2), d(4), d(14)) }, lp(-1, -2))

    /** anúncio do canto com o QR Code do link do app: cola o link, publica, e vai pra todas as TVs */
    private fun secaoDivulga() {
        val atual = divulga
        conteudo.addView(titulo("LINK DO APP (QR CODE)"))
        paragrafo("Cole o link de baixar o app. O painel monta o anúncio com o QR Code e ele passa no canto do vídeo em todas as TVs. Mudou o link? Cole o novo e publique de novo.")
        val prev = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER; adjustViewBounds = true }
        val link = campo("https://… (link do download)", android.text.InputType.TYPE_TEXT_VARIATION_URI or android.text.InputType.TYPE_CLASS_TEXT, atual?.link.orEmpty())
        val texto = campo("Texto (ex.: Baixe o SoundMusic)", android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, atual?.texto?.ifBlank { null } ?: "Baixe o SoundMusic")
        conteudo.addView(link, lp(-1, -2, 8)); conteudo.addView(texto, lp(-1, -2, 10))
        // escolher o ícone do app que aparece no anúncio
        var icone = atual?.icone?.ifBlank { null } ?: "soundmusic"
        conteudo.addView(txt("Ícone do anúncio", 13f, SOFT, true).apply { setPadding(d(4), d(4), 0, d(8)) }, lp(-1, -2))
        val icones = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        conteudo.addView(icones, lp(-1, -2, 12))
        fun bmp(id: String): android.graphics.Bitmap? = AnuncioQr.APPS.firstOrNull { it.first == id }?.let { android.graphics.BitmapFactory.decodeResource(resources, it.third) }
        fun nome(id: String) = AnuncioQr.APPS.firstOrNull { it.first == id }?.second ?: "SoundMusic"
        lateinit var mostra: () -> Unit
        fun pintaIcones() {
            icones.removeAllViews()
            (AnuncioQr.APPS.map { it.first to it.third } + ("" to 0)).forEach { (id, res) ->
                val cx = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(d(4), d(6), d(4), d(6))
                    background = redondo(if (id == icone) CARD2 else Color.TRANSPARENT, 14, if (id == icone) 2 else 0, ACC)
                }
                if (res != 0) cx.addView(ImageView(this).apply { setImageResource(res) }, LinearLayout.LayoutParams(d(46), d(46)))
                else cx.addView(txt("∅", 22f, SOFT, true).apply { gravity = Gravity.CENTER; background = redondo(CARD, 12, 1, Color.parseColor("#26324D")) }, LinearLayout.LayoutParams(d(46), d(46)))
                cx.addView(txt(if (id.isEmpty()) "Sem ícone" else nome(id).removePrefix("Music "), 10f, if (id == icone) ACC else SOFT, true).apply { gravity = Gravity.CENTER; setPadding(0, d(4), 0, 0); maxLines = 1 })
                toque(cx) { icone = id; pintaIcones(); mostra() }
                icones.addView(cx, LinearLayout.LayoutParams(0, -2, 1f))
            }
        }
        conteudo.addView(prev, lp(-1, -2, 10))
        mostra = { val l = link.text.toString().trim(); if (l.length > 4) prev.setImageBitmap(AnuncioQr.cria(l, texto.text.toString().trim(), bmp(icone), nome(icone))) else prev.setImageDrawable(null) }
        pintaIcones()
        val vigia = object : android.text.TextWatcher {
            override fun beforeTextChanged(x: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(x: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(x: android.text.Editable?) { mostra() }
        }
        link.addTextChangedListener(vigia); texto.addTextChangedListener(vigia); mostra()
        if (atual != null && atual.anuncio.isNotBlank()) conteudo.addView(txt("✓  Passando nas TVs: ${atual.link}", 13f, ACC, true).apply { setPadding(d(4), 0, d(4), d(10)) }, lp(-1, -2))
        conteudo.addView(botao(if (atual == null) "Publicar nas TVs" else "Atualizar o anúncio") {
            val l = link.text.toString().trim(); val t = texto.text.toString().trim().ifBlank { "Baixe o SoundMusic" }
            if (!l.startsWith("http://") && !l.startsWith("https://")) { aviso("Cole um link que comece com https://"); return@botao }
            val jpeg = java.io.ByteArrayOutputStream().also { AnuncioQr.cria(l, t, bmp(icone), nome(icone)).compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
            mudaAnuncio { Fb.salvaDivulga(l, t, jpeg, atual?.anuncio, icone) }
        }, lp(-1, -2, 8))
        // vídeo animado do SoundMusic em tela cheia no fim das músicas (revezando com as imagens de tela cheia)
        if (atual != null && atual.link.isNotBlank()) {
            val v = atual.video
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(d(16), d(14), d(16), d(14))
                background = redondo(if (v) CARD2 else CARD, 16, if (v) 2 else 1, if (v) ACC else Color.parseColor("#26324D"))
            }
            val tx = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            tx.addView(txt("🎬  Vídeo do SoundMusic", 16f, INK, true))
            tx.addView(txt(if (v) "Ligado: passa em tela cheia no fim das músicas, com o QR desse link" else "Desligado. Toque pra passar o vídeo de 15 s no fim das músicas",
                12f, if (v) ACC else SOFT).apply { setPadding(0, d(4), 0, 0) })
            card.addView(tx, LinearLayout.LayoutParams(0, -2, 1f))
            card.addView(txt(if (v) "LIGADO" else "LIGAR", 12f, if (v) Color.BLACK else ACC, true).apply {
                setPadding(d(12), d(7), d(12), d(7)); background = redondo(if (v) ACC else Color.TRANSPARENT, 99, if (v) 0 else 1, ACC) })
            toque(card) { mudaAnuncio { Fb.ligaVideo(!v) } }
            conteudo.addView(card, lp(-1, -2, 10))
        }
        if (atual != null && atual.anuncio.isNotBlank()) conteudo.addView(pequeno("Tirar das TVs", Color.parseColor("#FB7185")) { mudaAnuncio { Fb.tiraDivulga(atual.anuncio) } }, lp(-2, -2, 18))
        else conteudo.addView(View(this), lp(1, d(10)))
    }

    private fun abaAnuncios() {
        val g = gerais ?: return
        secaoDivulga()
        conteudo.addView(titulo("TELA CHEIA"))
        paragrafo("Por uns 8 segundos, a cada troca de música. Um anúncio novo passa em todos os clientes; toque em \"Onde passa\" pra escolher.")
        listaAnuncios(null, g, false, "+ Pôr na tela cheia")
        conteudo.addView(titulo("CANTO DO VÍDEO"))
        paragrafo("Pequeno, em cima, à esquerda: 20 segundos a cada 2 minutos de vídeo." + if (g.divididos(true).isEmpty()) " Sem nenhum aqui, o canto usa os da tela cheia." else "")
        listaAnuncios(null, g, true, "+ Pôr no canto do vídeo")

        val antigos = beatplay.anuncios.filter { !it.pronto }
        if (antigos.isNotEmpty()) {
            conteudo.addView(titulo("SÓ NESTE CELULAR"))
            paragrafo("Você pôs antes dos anúncios irem pela internet. Passam só nas suas TVs. Pra mandar pros clientes, ponha a imagem em Tela cheia.")
            for (a in antigos) cartaoAnuncio(ImageView(this).apply { a.foto?.let { setImageBitmap(it) }; scaleType = ImageView.ScaleType.FIT_CENTER; setBackgroundColor(Color.BLACK) }, a.ativo,
                "Ele sai do SoundMusic deste celular.", { if (!beatplay.ligaAnuncio(a.id, !a.ativo)) semBeatPlay() }, { if (!beatplay.tiraAnuncio(a.id)) semBeatPlay() })
        }

    }

    /** Clientes › Bares com TV: cada SoundMusic que manda música pra TV, com o código dele */
    private fun abaBares() {
        val g = gerais ?: return
        val aberto = cliente?.let { id -> clientes.firstOrNull { it.id == id } }
        if (aberto != null) { telaCliente(aberto, g); return }
        cliente = null
        abaClientesTopo()
        conteudo.addView(titulo("BARES COM TV (${clientes.size})"))
        paragrafo(if (clientes.isEmpty()) "Quem tiver o SoundMusic novo aparece aqui sozinho quando abrir o app."
            else "Toque num cliente pra dar o nome, escolher o que passa nele e pôr anúncios só dele. O código é o mesmo que aparece no SoundMusic dele, em Configurações.")
        if (clientes.isEmpty()) return
        val lista = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun mostra() {
            lista.removeAllViews()
            val q = buscaCliente.trim().lowercase(); val qc = q.replace("-", "")
            val v = clientes.filter { q.isEmpty() || it.nome.lowercase().contains(q) || it.aparelho.lowercase().contains(q) || (qc.isNotEmpty() && it.id.startsWith(qc)) }
            if (v.isEmpty()) lista.addView(txt("Nenhum cliente com esse nome ou código.", 14f, SOFT).apply { setPadding(d(4), d(12), 0, 0) })
            for (c in v) lista.addView(linhaCliente(c), lp(-1, -2, 8))
        }
        conteudo.addView(campo("Buscar nome ou código", InputType.TYPE_CLASS_TEXT, buscaCliente).apply {
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { buscaCliente = s?.toString().orEmpty(); mostra() }
            })
        }, lp(-1, -2, 12))
        conteudo.addView(lista)
        mostra()
    }
    private fun vistoCliente(c: Fb.Cliente) = if (c.online) "Online agora" else if (c.visto > 0) "Visto em ${Fb.dataHora(c.visto)}" else "Ainda não deu sinal"
    private fun linhaCliente(c: Fb.Cliente): View {
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = redondo(CARD, 14, if (c.online) 1 else 0, VERDE); setPadding(d(16), d(12), d(16), d(12)) }
        val l = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        l.addView(txt(c.nome.ifBlank { "Cliente sem nome" }, 15f, if (c.nome.isBlank()) AMARELO else INK, true).apply { isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
        l.addView(txt(c.codigo, 13f, ACC, true))
        card.addView(l)
        card.addView(txt(vistoCliente(c), 13f, if (c.online) VERDE else SOFT).apply { setPadding(0, d(3), 0, 0) })
        val g = gerais; val n = if (g == null) 0 else c.proprios(false, g).size + c.proprios(true, g).size
        card.addView(txt(listOf(c.aparelho, if (n == 0) "sem anúncio próprio" else if (n == 1) "1 anúncio próprio" else "$n anúncios próprios").filter { it.isNotBlank() }.joinToString(" · "), 12f, SOFT).apply { setPadding(0, d(2), 0, 0) })
        toque(card) { cliente = c.id; principal() }
        return card
    }
    private fun telaCliente(c: Fb.Cliente, g: Fb.Anuncios) {
        conteudo.addView(pequeno("‹  Voltar", SOFT) { cliente = null; principal() }, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = d(12) })
        conteudo.addView(txt(c.nome.ifBlank { "Cliente sem nome" }, 22f, INK, true).apply { setPadding(d(4), 0, 0, d(8)) })
        val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = redondo(CARD, 14); setPadding(d(16), d(6), d(16), d(6)) }
        info.addView(infoLinha("Código", c.codigo, ACC))
        info.addView(infoLinha("Última vez", vistoCliente(c), if (c.online) VERDE else INK))
        info.addView(infoLinha("Aparelho", c.aparelho.ifBlank { "—" }))
        info.addView(infoLinha("TVs ligadas", c.tvs.toString()))
        info.addView(infoLinha("SoundMusic", if (c.versao.isBlank()) "—" else "v${c.versao}"))
        if (c.criado > 0) info.addView(infoLinha("Cliente desde", Fb.data(c.criado)))
        conteudo.addView(info, lp(-1, -2, 10))
        conteudo.addView(pequeno(if (c.nome.isBlank()) "✎  Dar um nome" else "✎  Mudar o nome") { pedeNomeCliente(c) }, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = d(14) })
        if (c.antigo) conteudo.addView(txt("Esse cliente precisa atualizar o SoundMusic pra tudo que você escolher aqui valer na TV dele.", 13f, AMARELO)
            .apply { setPadding(d(4), 0, d(4), d(12)) }, lp(-1, -2))
        conteudo.addView(titulo("TELA CHEIA"))
        paragrafo("Na troca de música, por uns 8 segundos. Os ligados revezam.")
        geraisNoCliente(c, g, false)
        listaAnuncios(c, g, false, "+ Pôr um só dele na tela cheia")
        conteudo.addView(titulo("CANTO DO VÍDEO"))
        paragrafo("Pequeno, em cima, à esquerda: 20 segundos a cada 2 minutos de vídeo." +
            if (g.divididos(true).isEmpty() && c.anuncios.cantos.isEmpty()) " Sem nenhum aqui, o canto usa os da tela cheia." else "")
        geraisNoCliente(c, g, true)
        listaAnuncios(c, g, true, "+ Pôr um só dele no canto")
        conteudo.addView(pequeno("Tirar da lista", ERRO) {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Tirar ${c.nome.ifBlank { c.codigo }} da lista?")
                .setMessage("Apaga o nome e os anúncios que são só dele. Se ele ainda usa o SoundMusic, volta a aparecer sem nome e continua com os gerais.")
                .setPositiveButton("Tirar") { _, _ -> cliente = null; mudaAnuncio { Fb.tiraCliente(c, g) } }.setNegativeButton("Cancelar", null).show()
        }, LinearLayout.LayoutParams(-2, -2))
    }
    private fun pedeNomeCliente(c: Fb.Cliente) {
        val et = campo("Ex.: Bar do João", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS, c.nome)
        val box = FrameLayout(this).apply { setPadding(d(20), d(8), d(20), 0); addView(et) }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Nome do cliente ${c.codigo}").setView(box)
            .setPositiveButton("Salvar") { _, _ -> val n = et.text.toString().trim().take(60); mudaAnuncio { Fb.nomeiaCliente(c, n) } }
            .setNegativeButton("Cancelar", null).show()
    }
    private fun semBeatPlay() = aviso("O SoundMusic não respondeu. Tenta de novo.")

    private val PEDE_IMAGEM = 7
    private fun notas() = getSharedPreferences("sb_anuncios", MODE_PRIVATE)
    private fun escolheImagens(alvo: String?, canto: Boolean) {
        // guarda pra quem é: o Android pode fechar o painel enquanto a galeria está aberta
        notas().edit().putString("alvo", alvo ?: "todos").putBoolean("canto", canto).commit()
        try {
            startActivityForResult(Intent.createChooser(Intent(Intent.ACTION_GET_CONTENT).setType("image/*")
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), "Escolha as imagens"), PEDE_IMAGEM)
        } catch (_: Exception) { aviso("Nenhuma galeria encontrada") }
    }
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(pedido: Int, resultado: Int, dados: Intent?) {
        super.onActivityResult(pedido, resultado, dados)
        if (pedido == 91) { recebeBanner(resultado, dados); return }
        if (pedido != PEDE_IMAGEM || resultado != RESULT_OK || dados == null || !Fb.logado) return
        val guardado = notas().getString("alvo", null) ?: return
        val alvo = if (guardado == "todos") null else guardado
        val canto = notas().getBoolean("canto", false)
        val varias = dados.clipData
        val todas = if (varias != null) (0 until varias.itemCount).mapNotNull { varias.getItemAt(it).uri } else listOfNotNull(dados.data)
        val ge = gerais
        val tem = if (ge == null) 0 else if (alvo == null) ge.divididos(canto).size else clientes.firstOrNull { it.id == alvo }?.proprios(canto, ge)?.size ?: 0
        val cabem = (MAX_ANUNCIOS - tem).coerceAtLeast(0)
        if (todas.size > cabem) aviso("Cabem no máximo $MAX_ANUNCIOS anúncios")
        if (alvo != null) { aba = Aba.CLIENTES; subClientes = 1 } else aba = Aba.TV; detalhe = null; cliente = alvo
        trabalha({
            var erro: String? = null
            for (u in todas.take(cabem)) {   // uma por vez: cada envio fica pequeno
                val b = preparaImagem(u)
                if (b == null) { erro = "Não consegui abrir uma das imagens"; continue }
                val e = Fb.poeAnuncios(alvo, listOf(b), canto); if (e != null) { erro = e; break }
            }
            erro
        }) { erro -> aviso(erro ?: if (alvo == null) "Pronto! Vai passar em todos os clientes" else "Pronto! Vai passar só nesse cliente"); principal(); carregaAnuncios() }
    }

    /** deixa a foto em pé e no tamanho da TV (até 1920), em JPEG de até 700 KB (o banco aceita no máximo 1 MB) */
    private fun preparaImagem(u: android.net.Uri): ByteArray? = try {
        val b: android.graphics.Bitmap? = if (Build.VERSION.SDK_INT >= 28) {
            android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(contentResolver, u)) { dec, info, _ ->
                dec.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                val k = 1920f / maxOf(info.size.width, info.size.height)
                if (k < 1f) dec.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
            }
        } else {
            val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(u)?.use { android.graphics.BitmapFactory.decodeStream(it, null, o) }
            var s = 1; while (maxOf(o.outWidth, o.outHeight) / s > 2560) s *= 2
            contentResolver.openInputStream(u)?.use { android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = s }) }
        }
        if (b == null) null else {
            var q = 90; var r: ByteArray
            do { r = java.io.ByteArrayOutputStream().also { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, q, it) }.toByteArray(); q -= 10 } while (r.size > 700_000 && q >= 30)
            if (r.size > 900_000) null else r
        }
    } catch (_: Throwable) { null }

    // ================================================================ resumo
    private fun abaResumo(partes: Set<String>) {
        val todas = contas ?: return
        val hoje = Fb.inicioDoDia()
        val novasHoje = todas.count { it.criadaEm >= hoje }
        val novas7 = todas.count { it.criadaEm >= hoje - 6 * 86_400_000L }
        val online = todas.count { Fb.online(it) }
        val ativas = todas.count { Fb.atividade(it) == Fb.Atividade.ATIVA }
        val usaramHoje = todas.count { it.visto >= hoje }
        val total = todas.sumOf { it.minutosUso }

        fun grade(itens: List<Triple<String, String, Int>>) {
            itens.chunked(2).forEach { par ->
                val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                par.forEachIndexed { i, (v, nome, cor) ->
                    r.addView(LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL; background = redondo(CARD, 14); setPadding(d(14), d(12), d(14), d(12))
                        addView(txt(v, 22f, cor, true)); addView(txt(nome, 12f, SOFT))
                    }, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i == 1) leftMargin = d(8) })
                }
                if (par.size == 1) r.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { leftMargin = d(8) })
                conteudo.addView(r, lp(-1, -2, 8))
            }
        }
        if ("numeros" in partes) grade(listOf(
            Triple(todas.size.toString(), "contas no total", INK),
            Triple(online.toString(), "online agora", VERDE),
            Triple(usaramHoje.toString(), "usaram hoje", ACC),
            Triple(ativas.toString(), "ativas (7 dias)", ACC),
            Triple(novasHoje.toString(), "contas novas hoje", AMARELO),
            Triple(novas7.toString(), "novas nos últimos 7 dias", AMARELO),
            Triple(Fb.tempo(total), "tempo de uso de todos", INK),
            Triple(Fb.tempo(if (todas.isEmpty()) 0 else total / todas.size), "média por pessoa", INK),
        ))

        fun lista(tit: String, itens: List<Fb.Conta>, texto: (Fb.Conta) -> String) {
            conteudo.addView(titulo(tit))
            if (itens.isEmpty()) { conteudo.addView(txt("Ninguém ainda.", 13f, SOFT).apply { setPadding(d(4), 0, 0, d(6)) }); return }
            val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = redondo(CARD, 14); setPadding(d(16), d(6), d(16), d(6)) }
            itens.forEachIndexed { i, c ->
                val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, d(9), 0, d(9)) }
                r.addView(txt("${i + 1}", 14f, ACC, true), LinearLayout.LayoutParams(d(24), -2))
                r.addView(txt(c.email.ifBlank { c.uid }, 14f, INK, true).apply { isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f))
                r.addView(txt(texto(c), 12f, SOFT))
                toque(r) { aba = Aba.CLIENTES; subClientes = 0; detalhe = c.uid; principal() }
                card.addView(r)
            }
            conteudo.addView(card, lp(-1, -2, 4))
        }
        if ("listas" in partes) {
        lista("QUEM MAIS USA", todas.filter { it.minutosUso > 0 }.sortedByDescending { it.minutosUso }.take(5)) { Fb.tempo(it.minutosUso) }
        lista("CONTAS NOVAS", todas.sortedByDescending { it.criadaEm }.take(5)) { if (it.criadaEm > 0) Fb.data(it.criadaEm) else "" }
        lista("ONLINE AGORA", todas.filter { Fb.online(it) }.take(10)) { it.aparelho }
        }
        if ("versoes" in partes) {

        // versões do app em uso
        conteudo.addView(titulo("VERSÕES DO APP EM USO"))
        val versoes = todas.filter { it.versao.isNotBlank() }.groupingBy { it.versao }.eachCount().entries.sortedByDescending { it.value }
        conteudo.addView(txt(if (versoes.isEmpty()) "Ainda sem dados." else versoes.joinToString("   ") { "v${it.key}: ${it.value}" }, 13f, INK).apply {
            background = redondo(CARD, 14); setPadding(d(16), d(12), d(16), d(12))
        }, lp(-1, -2, 4))
        }

        // (as chaves de karaokê e modo bar agora ficam grandes: chavesRecursos)
        if ("config" in partes) {
        conteudo.addView(titulo("CONFIGURAÇÕES DO SOUNDMUSIC"))
        val cfg = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = redondo(CARD, 14); setPadding(d(16), d(12), d(12), d(12)) }
        cfg.addView(txt("Desligado, o recurso fica cinza no SoundMusic de todo mundo e ninguém usa. Muda em até 1 minuto.", 12f, SOFT).apply { maxLines = 3 })
        val cfgLinhas = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        cfgLinhas.addView(txt("Carregando…", 13f, SOFT).apply { setPadding(0, d(10), 0, d(4)) })
        cfg.addView(cfgLinhas)
        conteudo.addView(cfg, lp(-1, -2, 4))
        thread {
            val r = try { Fb.recursos() } catch (_: Throwable) { null }
            ui.post { try {
                cfgLinhas.removeAllViews()
                if (r == null) { cfgLinhas.addView(txt("Não deu pra ler agora. Confere a internet.", 13f, SOFT).apply { setPadding(0, d(10), 0, d(4)) }); return@post }
                fun linha(nome: String, sub: String, campo: String, on: Boolean) {
                    cfgLinhas.addView(LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, d(12), 0, d(4))
                        val t = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
                        t.addView(txt(nome, 14f, INK, true)); t.addView(txt(sub, 12f, SOFT))
                        addView(t, LinearLayout.LayoutParams(0, -2, 1f))
                        addView(pilula(if (on) "Ligado" else "Desligado", on) {
                            trabalha({ Fb.mudaRecurso(campo, !on) }) { e -> if (e != null) aviso(e) else { aviso(if (on) "$nome desligado pra todos" else "$nome ligado pra todos"); principal() } }
                        })
                    })
                }
                linha("🎤 Karaokê na TV", "Letra grande na TV, na aba SoundMusic TV", "karaoke", r.first)
                linha("🍻 Modo bar", "Clientes pedem música pelo QR da TV", "modoBar", r.second)
            } catch (_: Exception) {} }
        }
        }

        // versão mínima: quem estiver numa versão mais velha tem que atualizar
        if ("minima" in partes) {
        conteudo.addView(titulo("VERSÃO MÍNIMA DO SOUNDMUSIC"))
        val vm = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = redondo(CARD, 14); setPadding(d(16), d(12), d(16), d(12)) }
        vm.addView(txt("Quem estiver numa versão mais velha vê \"Aplicativo desatualizado\" e precisa atualizar pra usar.", 12f, SOFT).apply { maxLines = 3 })
        val vmTxt = txt("Carregando…", 14f, INK, true).apply { setPadding(0, d(10), 0, d(4)); maxLines = 4 }
        val vmSub = txt("", 12f, SOFT).apply { maxLines = 4 }
        vm.addView(vmTxt); vm.addView(vmSub)
        val vmBts = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, d(10), 0, 0) }
        vm.addView(vmBts)
        conteudo.addView(vm, lp(-1, -2, 4))
        thread {
            val (min, ultima) = try { Fb.versaoMinima() to Fb.ultimaVersaoPublicada() } catch (_: Throwable) { null to 0 }
            ui.post { try {
                if (min == null) { vmTxt.text = "Não deu pra ler agora."; vmSub.text = "Confere a internet e se as regras novas (bloco config) foram coladas no Firebase."; return@post }
                vmTxt.text = if (min <= 0) "Sem versão mínima: qualquer versão funciona" else "Versão mínima: 1.$min"
                val velhas = todas.filter { it.versao.isNotBlank() && Fb.numeroVersao(it.versao) in 1 until min }.size
                vmSub.text = (if (ultima > 0) "Mais nova publicada: 1.$ultima" else "") +
                    (if (min > 0) "\n$velhas ${if (velhas == 1) "pessoa está" else "pessoas estão"} numa versão mais velha (vão ter que atualizar)" else "")
                if (ultima > 0 && ultima != min) vmBts.addView(pilula("Exigir a 1.$ultima", true) { confirmaVersao(ultima) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = d(8) })
                vmBts.addView(pilula("Outro número", false) { pedeVersao(min) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = d(8) })
                if (min > 0) vmBts.addView(pilula("Desligar", false) { confirmaVersao(0) }, LinearLayout.LayoutParams(0, -2, 1f))
            } catch (_: Exception) {} }
        }

        }
        // mensagem para todo mundo que usa o SoundBeat
        if ("mensagem" in partes) {
        conteudo.addView(titulo("MENSAGEM PARA TODOS"))
        val msg = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = redondo(CARD, 14); setPadding(d(16), d(12), d(16), d(12)) }
        val atual = txt("Carregando…", 13f, SOFT)
        msg.addView(txt("Aparece uma vez no SoundMusic de cada pessoa (ex.: versão nova, manutenção).", 12f, SOFT))
        msg.addView(atual.apply { setPadding(0, d(10), 0, d(10)) })
        val bts = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        bts.addView(pilula("Escrever mensagem", true) { escreveAviso() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = d(8) })
        val apaga = pilula("Apagar", false) {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Apagar a mensagem?")
                .setMessage("Quem ainda não viu não vai ver mais.")
                .setPositiveButton("Apagar") { _, _ -> trabalha({ Fb.mandaAviso("") }) { e -> if (e != null) aviso(e) else { aviso("Mensagem apagada"); principal() } } }
                .setNegativeButton("Cancelar", null).show()
        }
        bts.addView(apaga, LinearLayout.LayoutParams(0, -2, 1f))
        msg.addView(bts)
        conteudo.addView(msg, lp(-1, -2, 4))
        thread {
            val a = try { Fb.aviso() } catch (_: Throwable) { null }
            ui.post {
                if (a == null) { atual.text = "Nenhuma mensagem no ar agora."; apaga.visibility = View.GONE }
                else { atual.text = "No ar desde ${Fb.dataHora(a.second)}:\n“${a.first}”"; atual.setTextColor(INK); atual.maxLines = 8 }
            }
        }

        }
        // aviso de conta nova
        if ("avisos" in partes) {
        conteudo.addView(titulo("SÓ PARA VOCÊ"))
        val ligado = Aviso.ligado(this)
        conteudo.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = redondo(CARD, 14); setPadding(d(16), d(12), d(12), d(12))
            val t = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            t.addView(txt("Avisar quando alguém criar conta", 14f, INK, true))
            t.addView(txt("Notificação no celular (confere a cada 15 minutos)", 12f, SOFT))
            addView(t, LinearLayout.LayoutParams(0, -2, 1f))
            addView(pilula(if (ligado) "Ligado" else "Desligado", ligado) { Aviso.muda(this@MainActivity, !ligado); principal() })
        }, lp(-1, -2, 4))
        }
    }

    // ================================================================ painel novo: Início, SoundMusic, TV, Todos, Clientes

    /** onde a mudança vale: no celular, na TV, nos dois ou só aqui no painel */
    private enum class Onde(val texto: String, val cor: String, val fundo: String) {
        CEL("NO CELULAR", "#7DD3FC", "#0F2A4A"), TV("NA TV", "#FCD34D", "#3A2C08"),
        TODOS("CELULAR + TV", "#86EFAC", "#0E2E1C"), PAINEL("SÓ NO PAINEL", "#D4D4CF", "#2A2A2A")
    }
    private fun selo(o: Onde) = txt(o.texto, 10.5f, Color.parseColor(o.cor), true).apply {
        letterSpacing = 0.08f; background = redondo(Color.parseColor(o.fundo), 99); setPadding(d(9), d(4), d(9), d(4))
    }
    private fun embrulha(v: View) = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; addView(v) }

    /** cabeçalho grande de cada aba, em azul degradê, com o ícone e onde a mudança vale */
    private fun heroi(nome: String, sub: String, icone: Int, onde: Onde?) {
        val h = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(d(18), d(20), d(18), d(20))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#0B1A4A"), Color.parseColor("#1440A8"), Color.parseColor("#1D4ED8"))).apply { cornerRadius = d(22).toFloat() }
        }
        val l = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        l.addView(FrameLayout(this).apply {
            background = redondo(Color.argb(36, 255, 255, 255), 16)
            addView(ImageView(this@MainActivity).apply { setImageResource(icone); setColorFilter(Color.WHITE) }, FrameLayout.LayoutParams(d(28), d(28), Gravity.CENTER))
        }, LinearLayout.LayoutParams(d(52), d(52)).apply { rightMargin = d(14) })
        l.addView(txt(nome.uppercase(), 28f, Color.WHITE, true), LinearLayout.LayoutParams(0, -2, 1f))
        h.addView(l)
        h.addView(txt(sub, 14f, Color.parseColor("#DCE8FF")).apply { setPadding(0, d(12), 0, 0) })
        if (onde != null) h.addView(embrulha(selo(onde)), lp(-2, -2).apply { topMargin = d(12) })
        conteudo.addView(h, lp(-1, -2, 6))
    }
    /** título de seção com o selo de onde vale do lado */
    private fun tituloOnde(s: String, onde: Onde?) {
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, d(8), 0, 0) }
        r.addView(titulo(s), LinearLayout.LayoutParams(0, -2, 1f))
        if (onde != null) r.addView(selo(onde))
        conteudo.addView(r)
    }

    /** chaves grandes de karaokê e modo bar: ligam ou desligam pra todo mundo */
    private fun chavesRecursos(quais: List<String>) {
        val caixa = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        caixa.addView(txt("Carregando…", 13f, SOFT).apply { setPadding(d(4), d(10), 0, d(10)) })
        conteudo.addView(caixa, lp(-1, -2, 4))
        thread {
            val r = try { Fb.recursos() } catch (_: Throwable) { null }
            ui.post { try {
                caixa.removeAllViews()
                if (r == null) { caixa.addView(txt("Não deu pra ler agora. Confere a internet.", 13f, SOFT).apply { setPadding(d(4), d(10), 0, d(10)) }); return@post }
                for (q in quais) {
                    val v = if (q == "karaoke") chaveGrande("Karaokê na TV", R.drawable.ic_mic, "karaoke", r.first,
                            "No SoundMusic: o karaokê fica liberado. Desligado, fica cinza e ninguém usa.", "Na TV: letra grande na tela, na aba SoundMusic TV.")
                        else chaveGrande("Modo bar", R.drawable.ic_copo, "modoBar", r.second,
                            "No SoundMusic: aparece nas Configurações pra ligar.", "Na TV: mostra o QR pros clientes do bar pedirem música.")
                    caixa.addView(v, lp(-1, -2, 10))
                }
            } catch (_: Exception) {} }
        }
    }
    private fun chaveGrande(nome: String, icone: Int, campo: String, ligado: Boolean, noCel: String, naTv: String): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(d(16), d(16), d(16), d(16))
            background = redondo(CARD, 20, 2, if (ligado) ACC else Color.parseColor("#26324D"))
        }
        val l1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        l1.addView(FrameLayout(this).apply {
            background = redondo(Color.parseColor("#172554"), 14)
            addView(ImageView(this@MainActivity).apply { setImageResource(icone); setColorFilter(AZUL) }, FrameLayout.LayoutParams(d(26), d(26), Gravity.CENTER))
        }, LinearLayout.LayoutParams(d(48), d(48)).apply { rightMargin = d(12) })
        val t = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        t.addView(txt(nome.uppercase(), 18f, INK, true))
        t.addView(txt("Toque pra ligar ou desligar", 12.5f, SOFT))
        l1.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
        // o interruptor
        val sw = FrameLayout(this).apply { background = if (ligado) degrade() else redondo(Color.parseColor("#2A2A2A"), 99, 1, Color.parseColor("#26324D")) }
        sw.addView(View(this).apply { background = redondo(if (ligado) Color.WHITE else SOFT, 99) },
            FrameLayout.LayoutParams(d(28), d(28), (if (ligado) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL).apply { leftMargin = d(4); rightMargin = d(4) })
        l1.addView(sw, LinearLayout.LayoutParams(d(64), d(36)))
        card.addView(l1)
        card.addView(embrulha(txt(if (ligado) "●  LIGADO PARA TODOS" else "●  DESLIGADO PARA TODOS", 12f, if (ligado) VERDE else ERRO, true).apply {
            letterSpacing = 0.08f; background = redondo(Color.parseColor(if (ligado) "#0E2E1C" else "#3B1220"), 99); setPadding(d(12), d(6), d(12), d(6))
        }), lp(-2, -2).apply { topMargin = d(12) })
        fun efeito(ic: Int, cor: Int, s: String) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(0, d(8), 0, 0)
            addView(ImageView(this@MainActivity).apply { setImageResource(ic); setColorFilter(cor) }, LinearLayout.LayoutParams(d(18), d(18)).apply { rightMargin = d(8); topMargin = d(1) })
            addView(txt(s, 13f, SOFT), LinearLayout.LayoutParams(0, -2, 1f))
        }
        card.addView(efeito(R.drawable.nav_cel, AZUL, noCel))
        card.addView(efeito(R.drawable.nav_tv, AMARELO, naTv))
        card.addView(txt("Muda no app de todo mundo em até 1 minuto.", 12f, SOFT).apply { setPadding(0, d(10), 0, 0) })
        toque(card) {
            trabalha({ Fb.mudaRecurso(campo, !ligado) }) { e -> if (e != null) aviso(e) else { aviso(if (ligado) "$nome desligado pra todos" else "$nome ligado pra todos"); principal() } }
        }
        return card
    }

    /** um cartão do mapa do Início: leva pra aba */
    private fun cartaoMapa(nome: String, sub: String, icone: Int, onde: Onde, vai: Aba): View {
        val c = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(d(14), d(14), d(14), d(14)); background = redondo(CARD, 16, 1, Color.parseColor("#26324D")) }
        c.addView(FrameLayout(this).apply {
            background = degrade(14)
            addView(ImageView(this@MainActivity).apply { setImageResource(icone); setColorFilter(Color.WHITE) }, FrameLayout.LayoutParams(d(24), d(24), Gravity.CENTER))
        }, LinearLayout.LayoutParams(d(46), d(46)).apply { rightMargin = d(12) })
        val t = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        t.addView(txt(nome.uppercase(), 16f, INK, true))
        t.addView(txt(sub, 12.5f, SOFT).apply { setPadding(0, d(3), 0, d(6)) })
        t.addView(embrulha(selo(onde)))
        c.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(txt("›", 24f, ACC, true).apply { setPadding(d(8), 0, 0, 0) })
        toque(c) { aba = vai; detalhe = null; cliente = null; busca = ""; subClientes = 0; principal() }
        return c
    }

    private fun abaInicio() {
        heroi("Início", "As chaves rápidas, o mapa do painel e o resumo de quem usa.", R.drawable.nav_resumo, null)
        tituloOnde("CONTROLE RÁPIDO", Onde.TODOS)
        chavesRecursos(listOf("karaoke", "modoBar"))
        tituloOnde("MAPA DO PAINEL", null)
        conteudo.addView(cartaoMapa("SoundMusic", "Mensagem para todos, versão mínima e recados", R.drawable.nav_cel, Onde.CEL, Aba.SOUNDMUSIC), lp(-1, -2, 8))
        conteudo.addView(cartaoMapa("SoundMusic TV", "Karaokê, estilo da festa, anúncios e QR Code", R.drawable.nav_tv, Onde.TV, Aba.TV), lp(-1, -2, 8))
        conteudo.addView(cartaoMapa("Todos os apps", "Modo bar, nível Premium e desativar conta", R.drawable.nav_todos, Onde.TODOS, Aba.TODOS), lp(-1, -2, 8))
        conteudo.addView(cartaoMapa("Clientes", "Pessoas com conta e bares com TV", R.drawable.nav_contas, Onde.PAINEL, Aba.CLIENTES), lp(-1, -2, 8))
        tituloOnde("RESUMO", Onde.PAINEL)
        abaResumo(setOf("numeros", "listas", "versoes", "avisos"))
    }

    private fun abaSoundMusic() {
        heroi("SoundMusic", "Tudo aqui muda só no app de música do celular. A TV não muda.", R.drawable.nav_cel, Onde.CEL)
        abaResumo(setOf("mensagem", "minima"))
        abaRecados()
    }

    private fun abaTv() {
        heroi("SoundMusic TV", "Tudo aqui muda o que aparece na tela da TV. Chega à TV pelo SoundMusic de quem está transmitindo.", R.drawable.nav_tv, Onde.TV)
        tituloOnde("KARAOKÊ NA TV", Onde.TV)
        chavesRecursos(listOf("karaoke"))
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        conteudo.addView(box, lp(-1, -2, 6))
        festaBox = box
        mostraFesta()
        abaAnuncios()
    }

    private fun abaTodos() {
        heroi("Todos os apps", "Aqui fica o que muda no celular e na TV ao mesmo tempo.", R.drawable.nav_todos, Onde.TODOS)
        tituloOnde("MODO BAR", Onde.TODOS)
        chavesRecursos(listOf("modoBar"))
        tituloOnde("NÍVEL PREMIUM", Onde.TODOS)
        val tab = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = redondo(CARD, 16); setPadding(d(14), d(8), d(14), d(12)) }
        fun linhaTab(a: String, b: String, c: String, corA: Int, corC: Int, cab: Boolean = false) {
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, d(9), 0, d(9)) }
            val tam = if (cab) 11f else 13f
            r.addView(txt(a, tam, corA, true), LinearLayout.LayoutParams(0, -2, 1.1f))
            r.addView(txt(b, tam, if (cab) SOFT else INK, cab), LinearLayout.LayoutParams(0, -2, 1.3f))
            r.addView(txt(c, tam, corC, true), LinearLayout.LayoutParams(0, -2, 0.6f))
            if (!cab) tab.addView(View(this).apply { setBackgroundColor(Color.parseColor("#232B3D")) }, LinearLayout.LayoutParams(-1, 1))
            tab.addView(r)
        }
        linhaTab("NÍVEL", "NO CELULAR", "NA TV", SOFT, SOFT, true)
        linhaTab("PRATA", "Acesso normal", "Não", Color.parseColor("#C9CDD3"), SOFT)
        linhaTab("OURO", "Tudo", "Não", Color.parseColor("#E9BC55"), SOFT)
        linhaTab("DIAMANTE", "Tudo", "Sim", AZUL, VERDE)
        linhaTab("DEV", "Tudo + novidades em teste", "Sim", Color.parseColor("#4ADE80"), VERDE)
        linhaTab("SEM PREMIUM", "Sem selo, pula só 5 músicas", "Não", SOFT, SOFT)
        tab.addView(txt("O selo escrito PREMIUM muda de cor com o nível. O nível e o prazo você muda na página de cada pessoa, em Clientes.", 12.5f, SOFT).apply { setPadding(0, d(8), 0, 0) })
        conteudo.addView(tab, lp(-1, -2, 4))
        tituloOnde("DESATIVAR UMA CONTA", Onde.TODOS)
        val dz = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = redondo(CARD, 16); setPadding(d(14), d(6), d(14), d(12)) }
        fun efeito(ic: Int, cor: Int, s: String) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(0, d(8), 0, 0)
            addView(ImageView(this@MainActivity).apply { setImageResource(ic); setColorFilter(cor) }, LinearLayout.LayoutParams(d(20), d(20)).apply { rightMargin = d(10) })
            addView(txt(s, 13f, INK), LinearLayout.LayoutParams(0, -2, 1f))
        }
        dz.addView(efeito(R.drawable.nav_cel, AZUL, "A pessoa sai do SoundMusic em até 15 minutos, com internet."))
        dz.addView(efeito(R.drawable.nav_tv, AMARELO, "Sem o SoundMusic, ela não manda mais música pra TV."))
        dz.addView(embrulha(pequeno("Abrir Clientes  ›") { aba = Aba.CLIENTES; subClientes = 0; detalhe = null; principal() }), lp(-2, -2).apply { topMargin = d(12) })
        conteudo.addView(dz, lp(-1, -2, 4))
    }

    /** topo da aba Clientes: cabeçalho e a escolha entre pessoas e bares */
    private fun abaClientesTopo() {
        heroi("Clientes", "Quem usa os seus apps, em duas listas. Toque em alguém pra abrir a página dele.", R.drawable.nav_contas, null)
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, d(8), 0, d(6)) }
        val np = contas?.size; val nb = if (gerais != null) clientes.size else null
        r.addView(pilula("Pessoas" + (np?.let { " ($it)" } ?: ""), subClientes == 0) { subClientes = 0; cliente = null; busca = ""; principal() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = d(8) })
        r.addView(pilula("Bares com TV" + (nb?.let { " ($it)" } ?: ""), subClientes == 1) { subClientes = 1; cliente = null; busca = ""; principal() }, LinearLayout.LayoutParams(0, -2, 1f))
        conteudo.addView(r, lp(-1, -2, 8))
        if (subClientes == 0) tituloOnde("PESSOAS COM CONTA NO SOUNDMUSIC", null)
    }

    private fun confirmaVersao(n: Int) {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (n <= 0) "Desligar a versão mínima?" else "Exigir a versão 1.$n?")
            .setMessage(if (n <= 0) "Qualquer versão do SoundMusic volta a funcionar." else "Quem tiver uma versão mais velha que a 1.$n vai ver \"Aplicativo desatualizado\" e vai precisar atualizar. Pode levar até 15 minutos pra aparecer.")
            .setPositiveButton(if (n <= 0) "Desligar" else "Exigir") { _, _ ->
                trabalha({ Fb.mudaVersaoMinima(n) }) { e -> if (e != null) aviso(e) else { aviso("Pronto"); principal() } }
            }.setNegativeButton("Cancelar", null).show()
    }

    private fun pedeVersao(atual: Int) {
        val et = campo("Ex.: 68 (ou 1.68)", InputType.TYPE_CLASS_TEXT, if (atual > 0) "1.$atual" else "")
        val box = FrameLayout(this).apply { setPadding(d(20), d(8), d(20), 0); addView(et) }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Versão mínima").setView(box)
            .setPositiveButton("Continuar") { _, _ ->
                val n = Fb.numeroVersao(et.text.toString())
                if (n <= 0 && et.text.isNotBlank()) aviso("Número inválido") else confirmaVersao(n)
            }.setNegativeButton("Cancelar", null).show()
    }

    private fun escreveAviso() {
        val et = campo("Ex.: Saiu versão nova! Atualize em SoundMusic › Atualização", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE, "")
        et.isSingleLine = false; et.minLines = 3; et.maxLines = 6
        val box = FrameLayout(this).apply { setPadding(d(20), d(8), d(20), 0); addView(et) }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Mensagem para todos")
            .setMessage("Vai aparecer uma vez no SoundMusic de cada pessoa.").setView(box)
            .setPositiveButton("Mandar") { _, _ ->
                val t = et.text.toString().trim().take(400)
                if (t.isEmpty()) { aviso("Escreve a mensagem"); return@setPositiveButton }
                trabalha({ Fb.mandaAviso(t) }) { e -> if (e != null) aviso(e) else { aviso("Mensagem enviada"); principal() } }
            }.setNegativeButton("Cancelar", null).show()
    }

    private fun opcoesConta(c: Fb.Conta) {
        val acoes = mutableListOf<Pair<String, () -> Unit>>()
        val base = if (c.vence > 0 && !Fb.vencida(c)) "a partir de ${Fb.data(c.vence)}" else "a partir de hoje"
        acoes += "✏  Premium por quantos dias? (você digita)" to { digitaDias(c) }
        for ((dias, nome) in PRAZOS) acoes += "Mais $nome de Premium ($base)" to { confirmaRenovar(c, dias) }
        if (c.vence > 0 || c.normal) acoes += "⭐  Deixar Premium (vitalício)" to { confirmaRenovar(c, 0) }
        acoes += "💎  Mudar nível (Prata, Ouro, Diamante ou Dev)" to { escolhePlano(c) }
        if (!c.normal) acoes += "✖  Tirar o Premium" to { confirmaTirar(c) }
        run {
            acoes += "✨  Adicionar banner à biblioteca dela" to { escolheBannerPraDar(c) }
            acoes += "🗑  Tirar banner da biblioteca dela" to { escolheBannerPraTirar(c) }
        }
        acoes += (if (c.ativa) "Desativar a conta" else "Reativar a conta") to {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(if (c.ativa) "Desativar ${c.email}?" else "Reativar ${c.email}?")
                .setMessage(if (c.ativa) "A pessoa sai do SoundMusic em até 15 minutos (com internet)." else "A pessoa volta a usar o SoundMusic.")
                .setPositiveButton(if (c.ativa) "Desativar" else "Reativar") { _, _ ->
                    trabalha({ Fb.ativar(c, !c.ativa) }) { erro -> if (erro != null) aviso(erro) else { aviso("Pronto"); contas = null; carrega() } }
                }.setNegativeButton("Cancelar", null).show()
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(c.email)
            .setItems(acoes.map { it.first }.toTypedArray()) { _, i -> acoes[i].second() }.show()
    }

    private var contaBanner: Fb.Conta? = null
    private fun recebeBanner(res: Int, data: Intent?) {
        val c = contaBanner ?: return; val uri = data?.data
        if (res != RESULT_OK || uri == null) return
        trabalha({
            try { Fb.salvaBanner(c, contentResolver.openInputStream(uri)!!.use { it.readBytes() }) } catch (_: Exception) { "Não consegui abrir esse vídeo" }
        }) { e -> aviso(e ?: "Banner colocado no perfil de ${c.email} 🎬"); if (detalhe == c.uid) principal() }
    }

    /** Premium (tudo menos a TV) ou Premium Pro (tudo + SoundMusic TV). O prazo (dias ou vitalício) é à parte */
    private fun escolhePlano(c: Fb.Conta) {
        val ops = arrayOf("🥈  Prata — selo prata, acesso normal", "⭐  Ouro — selo dourado, tudo menos o SoundMusic TV", "💎  Diamante — selo de diamante, tudo + SoundMusic TV",
            "👨‍💻  Dev — selo verde, tudo do Diamante + Festa de Luzes")
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Plano de ${c.email}")
            .setItems(ops) { _, i ->
                val plano = arrayOf("prata", "premium", "pro", "dev")[i]
                trabalha({ Fb.mudaPlano(c, plano) }) { e ->
                    if (e != null) aviso(e) else {
                        aviso("Agora é Premium " + arrayOf("Prata", "Ouro", "Diamante", "Dev")[i])
                        if (plano == "dev") aviso("O SoundMusic dessa pessoa precisa estar atualizado")
                        if (c.normal) aviso("Lembre de dar o prazo ou deixar vitalício, senão continua no plano normal")
                        contas = null; carrega()
                    }
                }
            }.show()
    }

    /** o dono digita quantos dias de Premium a pessoa vai ter, contando de hoje */
    private fun digitaDias(c: Fb.Conta) {
        val et = campo("Ex.: 15", InputType.TYPE_CLASS_NUMBER, "")
        val box = FrameLayout(this).apply { setPadding(d(20), d(8), d(20), 0); addView(et) }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Quantos dias de Premium?")
            .setMessage("Conta a partir de hoje. Quando acabar, ${c.email} volta pro plano normal (continua ouvindo, sem as funções do Premium).")
            .setView(box)
            .setPositiveButton("Continuar") { _, _ ->
                val n = et.text.toString().trim().toLongOrNull()
                if (n == null || n <= 0 || n > 3650) aviso("Digite um número de dias (1 a 3650)") else confirmaRenovar(c, n, deHoje = true)
            }.setNegativeButton("Cancelar", null).show()
    }

    private fun confirmaTirar(c: Fb.Conta) {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Tirar o Premium?")
            .setMessage("${c.email} continua usando o SoundMusic no plano normal: sem TV, curtidas, playlists, vídeo, compartilhar e retrospectiva.")
            .setPositiveButton("Tirar") { _, _ ->
                trabalha({ Fb.tiraPremium(c) }) { erro -> if (erro != null) aviso(erro) else { aviso("Premium tirado"); contas = null; carrega() } }
            }.setNegativeButton("Cancelar", null).show()
    }

    private fun confirmaRenovar(c: Fb.Conta, dias: Long, deHoje: Boolean = false) {
        val msg = if (dias <= 0) "${c.email} vai ter o Premium para sempre."
        else {
            val base = if (deHoje) Fb.agora() else maxOf(Fb.agora(), c.vence)
            "${c.email} vai ter o Premium até ${Fb.data(base + dias * 86_400_000L)}. Depois volta pro plano normal."
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(if (dias <= 0) "Deixar Premium vitalício?" else "Premium por $dias dias?").setMessage(msg)
            .setPositiveButton("Confirmar") { _, _ ->
                trabalha({ Fb.renovar(c, dias, deHoje) }) { erro -> if (erro != null) aviso(erro) else { aviso("Pronto"); contas = null; carrega() } }
            }.setNegativeButton("Cancelar", null).show()
    }
}
