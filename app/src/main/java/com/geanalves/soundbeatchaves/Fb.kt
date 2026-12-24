package com.geanalves.soundbeatchaves

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Fala com o mesmo Firebase do SoundBeat (Authentication + Firestore), direto pelas APIs, sem biblioteca.
 * Só entra quem tem o documento admins/{uid} no banco. As regras do banco é que garantem isso.
 *
 * contas/{uid}: email, ativa, dias, inicio, criadaEm, venceEm (opcional, prazo),
 *               vistoEm (última vez online), minutosUso (tempo total de uso), versao, aparelho.
 */
object Fb {
    private val API_KEY = BuildConfig.FIREBASE_API_KEY
    @Volatile private var PROJETO = BuildConfig.FIREBASE_PROJECT_ID
    private val DOCS get() = "projects/$PROJETO/databases/(default)/documents"
    /** nos testes aponta pro banco de mentira */
    @Volatile var servidor = "https://firestore.googleapis.com"
    private val BASE get() = "$servidor/v1/$DOCS"
    private const val DIA = 86_400_000L

    /** o app foi gerado com as configurações do Firebase? */
    val configurado: Boolean get() = API_KEY.startsWith("AIza") && PROJETO.isNotBlank()
    val problemaConfig: String get() = when {
        API_KEY.isBlank() || PROJETO.isBlank() ->
            "Este app foi gerado sem as configurações do Firebase. No GitHub (repositório SoundBeat-uso), cadastre os Secrets FIREBASE_API_KEY e FIREBASE_PROJECT_ID e gere o app de novo."
        else -> "O Secret FIREBASE_API_KEY precisa ser a Chave de API da Web do Firebase (começa com AIza). Corrija no GitHub e gere o app de novo."
    }

    private lateinit var ctx: Context
    fun init(c: Context) { ctx = c.applicationContext }
    private fun p() = ctx.getSharedPreferences("sb_chaves", Context.MODE_PRIVATE)

    val email: String get() = p().getString("email", "") ?: ""
    val uid: String get() = p().getString("uid", "") ?: ""
    val logado: Boolean get() = !p().getString("refresh", "").isNullOrBlank()
    fun sair() = p().edit().clear().apply()

    // ================================================================ entrar
    /** entra e confere se é administrador. Devolve null se deu certo, ou a mensagem de erro */
    fun entrar(email: String, senha: String): String? {
        if (!configurado) return problemaConfig
        val (cod, j) = req("POST", "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=$API_KEY",
            JSONObject().put("email", email.trim()).put("password", senha).put("returnSecureToken", true).toString())
        if (cod != 200) return erroAuth(j)
        p().edit().clear()
            .putString("email", j.optString("email", email.trim()))
            .putString("uid", j.optString("localId"))
            .putString("token", j.optString("idToken"))
            .putString("refresh", j.optString("refreshToken"))
            .putLong("expira", System.currentTimeMillis() + (j.optString("expiresIn", "3600").toLongOrNull() ?: 3600) * 1000 - 60_000)
            .apply()
        val erro = confereAdmin()
        if (erro != null) sair()
        return erro
    }

    /** null = é administrador */
    fun confereAdmin(): String? {
        val t = token() ?: return "Sua sessão acabou. Entre de novo."
        val (cod, _) = req("GET", "$BASE/admins/$uid", null, t)
        return when (cod) {
            200 -> null
            404 -> "Essa conta ainda não é administradora. No Firestore, na coleção admins, o ID do documento tem que ser " +
                "exatamente este UID: $uid"
            403 -> "O banco não deixou conferir a conta. No Firebase, em Firestore Database > Regras, cole as regras do " +
                "SoundMusic e toque em Publicar. Seu UID: $uid"
            -1 -> "Sem internet. Confere a conexão e tenta de novo."
            else -> "Não deu para conferir a conta agora ($cod). Tenta de novo."
        }
    }

    private fun erroAuth(j: JSONObject): String {
        val m = j.optJSONObject("error")?.optString("message").orEmpty()
        return when {
            m == "SEM_INTERNET" -> "Sem internet. Confere a conexão e tenta de novo."
            m.contains("API key not valid", true) || m.contains("API_KEY_INVALID") -> problemaConfig
            m.startsWith("INVALID_LOGIN_CREDENTIALS") || m.startsWith("INVALID_PASSWORD") || m.startsWith("EMAIL_NOT_FOUND") ->
                "E-mail ou senha errados."
            m.startsWith("INVALID_EMAIL") -> "Esse e-mail não parece certo."
            m.startsWith("USER_DISABLED") -> "Essa conta foi desativada no Firebase."
            m.startsWith("TOO_MANY_ATTEMPTS") -> "Muitas tentativas. Espera um pouco e tenta de novo."
            m.startsWith("CONFIGURATION_NOT_FOUND") || m.startsWith("OPERATION_NOT_ALLOWED") ->
                "O login por e-mail ainda não foi ligado no Firebase (Authentication)."
            else -> "Não deu certo agora ($m). Tenta de novo."
        }
    }

    private fun token(): String? {
        val t = p().getString("token", "") ?: ""
        if (t.isNotBlank() && System.currentTimeMillis() < p().getLong("expira", 0)) return t
        val r = p().getString("refresh", "") ?: ""
        if (r.isBlank()) return null
        val (cod, j) = req("POST", "https://securetoken.googleapis.com/v1/token?key=$API_KEY",
            "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(r, "UTF-8"), tipo = "application/x-www-form-urlencoded")
        if (cod != 200) return null
        p().edit()
            .putString("token", j.optString("id_token"))
            .putString("refresh", j.optString("refresh_token", r))
            .putLong("expira", System.currentTimeMillis() + (j.optString("expires_in", "3600").toLongOrNull() ?: 3600) * 1000 - 60_000)
            .apply()
        return j.optString("id_token")
    }

    // ================================================================ dados
    /** contas criadas a partir de 22/12/2026 ganham 7 dias de teste no SoundMusic */
    const val CORTE_TESTE = 1797908400000L
    const val DIAS_TESTE = 7L
    class Conta(val uid: String, val email: String, val ativa: Boolean, val dias: Long,
                val vence: Long /* 0 = vitalício */, val criadaEm: Long,
                val visto: Long /* 0 = nunca */, val minutosUso: Long, val versao: String, val aparelho: String,
                val nota: String /* anotação do dono */, val normal: Boolean = false /* plano normal (sem Premium) */,
                val plano: String = "pro" /* "prata", "premium" (ouro) ou "pro" (diamante) ou "dev" (desenvolvedor) */) {
        val pro: Boolean get() = plano == "pro" || plano == "dev"
        val nivel: String get() = when (plano) { "prata" -> "Prata"; "premium" -> "Ouro"; "dev" -> "Dev"; else -> "Diamante" }
    }

    enum class Atividade { ATIVA, POUCO, PARADA }

    /** o app manda sinal a cada 1 minuto; sem sinal há mais de 3 minutos = offline */
    fun online(c: Conta) = c.visto > 0 && agora() - c.visto < 3 * 60_000L

    /** ativa = usou nos últimos 7 dias; pouco ativa = nos últimos 30 dias; parada = mais que isso ou nunca */
    fun atividade(c: Conta): Atividade {
        val ultimo = if (c.visto > 0) c.visto else 0
        val dias = (agora() - ultimo) / DIA
        return when { ultimo == 0L -> Atividade.PARADA; dias < 7 -> Atividade.ATIVA; dias < 30 -> Atividade.POUCO; else -> Atividade.PARADA }
    }

    /** "Visto há 5 min", "Visto há 3 h", "Visto ontem", "Visto em 02/12/2026" */
    fun vistoTexto(c: Conta): String {
        if (c.visto <= 0) return "Ainda não abriu o app novo"
        val min = (agora() - c.visto) / 60_000
        return when {
            min < 60 -> "Visto há $min min"
            min < 24 * 60 -> "Visto há ${min / 60} h"
            min < 48 * 60 -> "Visto ontem"
            min < 7 * 24 * 60 -> "Visto há ${min / (24 * 60)} dias"
            else -> "Visto em ${data(c.visto)}"
        }
    }

    /** 0 -> "menos de 1 min", 75 -> "1 h 15 min", 3000 -> "2 dias 2 h" */
    fun tempo(min: Long): String = when {
        min <= 0 -> "menos de 1 min"
        min < 60 -> "$min min"
        min < 24 * 60 -> if (min % 60 == 0L) "${min / 60} h" else "${min / 60} h ${min % 60} min"
        else -> { val d = min / (24 * 60); val h = (min % (24 * 60)) / 60; val nd = if (d == 1L) "1 dia" else "$d dias"; if (h == 0L) nd else "$nd $h h" }
    }

    /** hora certa (a do servidor, se já veio alguma resposta) */
    fun agora(): Long = System.currentTimeMillis() + diferenca

    /** quantos dias de uso ainda faltam (o mesmo número do contador no SoundBeat) */
    fun diasQueFaltam(c: Conta): Long = ((c.vence - agora() + DIA - 1) / DIA).coerceAtLeast(0)

    fun vencida(c: Conta) = c.vence > 0 && agora() >= c.vence

    fun prazo(dias: Long) = when {
        dias <= 0 -> "Vitalício"
        dias == 365L -> "1 ano"
        dias % 365 == 0L -> "${dias / 365} anos"
        else -> "$dias dias"
    }

    fun dataHora(ms: Long): String = if (ms <= 0) "" else SimpleDateFormat("dd/MM/yyyy 'às' HH:mm", Locale("pt", "BR")).format(Date(ms))

    /** meia-noite de hoje (hora do celular) em ms */
    fun inicioDoDia(): Long = java.util.Calendar.getInstance().apply {
        timeInMillis = agora(); set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun data(ms: Long): String = if (ms <= 0) "" else SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")).format(Date(ms))

    /** lê uma coleção inteira (página por página). Devolve os documentos ou a mensagem de erro */
    private fun lista(colecao: String): Pair<List<JSONObject>?, String?> {
        val t = token() ?: return null to "Sua sessão acabou. Entre de novo."
        val docs = ArrayList<JSONObject>()
        var pagina = ""
        do {
            val url = "$BASE/$colecao?pageSize=300" + if (pagina.isNotEmpty()) "&pageToken=" + URLEncoder.encode(pagina, "UTF-8") else ""
            val (cod, j) = req("GET", url, null, t)
            when (cod) {
                200 -> {}
                -1 -> return null to "Sem internet. Confere a conexão e tenta de novo."
                403 -> return null to "O banco não deixou ler ($colecao). Confere se as regras novas foram publicadas e se sua conta está em admins."
                else -> return null to "Não deu para ler $colecao agora ($cod)."
            }
            val arr = j.optJSONArray("documents") ?: JSONArray()
            for (i in 0 until arr.length()) docs += arr.getJSONObject(i)
            pagina = j.optString("nextPageToken", "")
        } while (pagina.isNotEmpty())
        return docs to null
    }

    private fun id(doc: JSONObject) = doc.optString("name").substringAfterLast('/')

    /** todas as contas, as online primeiro, depois quem foi visto por último */
    fun contas(): Pair<List<Conta>?, String?> {
        val (docs, erro) = lista("contas")
        if (docs == null) return null to erro
        return docs.map {
            val dias = num(it, "dias") ?: 0
            // o mesmo cálculo do SoundMusic: conta criada a partir de 22/12/2026 sem prazo = 7 dias de teste
            val criada = data(it, "criadaEm") ?: 0
            val vence = data(it, "venceEm")
                ?: if (dias > 0) ((data(it, "inicio") ?: data(it, "criadaEm"))?.let { ini -> ini + dias * DIA } ?: 0)
                else 0
            // plano normal: conta nova, sem vitalício e sem prazo (usa sem tempo, mas sem as funções do Premium)
            // Premium: vitalício ou com prazo ainda valendo. Tirado pelo dono (semPremium) ou prazo vencido = plano normal
            val normal = when {
                bool(it, "semPremium") == true -> true
                bool(it, "vitalicio") == true -> false
                vence > 0 -> agora() >= vence
                else -> criada >= CORTE_TESTE
            }
            Conta(id(it), str(it, "email"), bool(it, "ativa") != false, dias, vence, data(it, "criadaEm") ?: 0,
                data(it, "vistoEm") ?: 0, num(it, "minutosUso") ?: 0, str(it, "versao"), str(it, "aparelho"), str(it, "nota"), normal, str(it, "plano").ifBlank { "pro" })
        }.sortedWith(compareByDescending<Conta> { online(it) }.thenByDescending { it.visto }.thenByDescending { it.criadaEm }) to null
    }

    // ================================================================ mudar
    /** anotação que só o dono vê (ex.: "meu primo") */
    fun anotar(c: Conta, nota: String): String? = commit(JSONArray().put(JSONObject()
        .put("update", JSONObject().put("name", "$DOCS/contas/${c.uid}").put("fields", JSONObject().put("nota", s(nota))))
        .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("nota")))
        .put("currentDocument", JSONObject().put("exists", true)))).second

    // ================================================================ versão mínima do SoundBeat
    /** número da versão mínima no banco (config/app). 0 = sem bloqueio; null = não deu para ler */
    fun versaoMinima(): Int? {
        val t = token() ?: return null
        val (cod, j) = req("GET", "$BASE/config/app", null, t)
        return when (cod) { 200 -> (num(j, "versaoMinima") ?: 0L).toInt(); 404 -> 0; else -> null }
    }
    /** muda a versão mínima (0 desliga) */
    fun mudaVersaoMinima(n: Int): String? = commit(JSONArray().put(JSONObject()
        .put("update", JSONObject().put("name", "$DOCS/config/app").put("fields", JSONObject().put("versaoMinima", n(n.toLong())).put("por", s(email))))
        .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("versaoMinima").put("por")))
        .put("updateTransforms", JSONArray().put(hora("mudouEm"))))).second
    // ================================================================ configurações do SoundMusic (liga e desliga recursos pra todo mundo)
    /** karaokê e modo bar ligados pra todos? (config/recursos; sem o documento = os dois desligados). null = não deu para ler */
    fun recursos(): Pair<Boolean, Boolean>? {
        val t = token() ?: return null
        val (cod, j) = req("GET", "$BASE/config/recursos", null, t)
        return when (cod) { 200 -> (bool(j, "karaoke") ?: false) to (bool(j, "modoBar") ?: false); 404 -> false to false; else -> null }
    }
    /** liga ou desliga um recurso do SoundMusic pra todos ("karaoke" ou "modoBar") */
    fun mudaRecurso(campo: String, ligado: Boolean): String? = commit(JSONArray().put(JSONObject()
        .put("update", JSONObject().put("name", "$DOCS/config/recursos").put("fields", JSONObject().put(campo, b(ligado)).put("por", s(email))))
        .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put(campo).put("por")))
        .put("updateTransforms", JSONArray().put(hora("mudouEm"))))).second
    /** a versão mais nova do SoundBeat publicada no GitHub (ex.: 68), ou 0 */
    fun ultimaVersaoPublicada(): Int = try {
        val c = URL("https://api.github.com/repos/XProzzinho/SoundBeat/releases/latest").openConnection() as HttpURLConnection
        c.connectTimeout = 10000; c.readTimeout = 15000; c.setRequestProperty("Accept", "application/vnd.github+json"); c.setRequestProperty("User-Agent", "SBPainel")
        val r = if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() } else ""
        c.disconnect()
        JSONObject(r.ifBlank { "{}" }).optString("tag_name").substringAfterLast('.').filter { it.isDigit() }.toIntOrNull() ?: 0
    } catch (_: Exception) { 0 }
    /** "1.68" -> 68 */
    fun numeroVersao(v: String): Int = v.substringAfterLast('.').filter { it.isDigit() }.toIntOrNull() ?: 0

    // ================================================================ anúncios da TV (pela internet, em todos os BeatPlay)
    /**
     * um lugar que tem anúncios: os gerais (todos os aparelhos, e os novos) ou um cliente.
     * alguns/algunsCantos (só no geral): os que passam só nos clientes marcados; o id fica também na lista de cada um deles.
     * fora (só no cliente): os gerais que o dono desmarcou pra ele.
     */
    class Anuncios(val ids: List<String>, val cantos: List<String>, val parados: Set<String>, val prontos: Boolean,
                   val alguns: List<String> = emptyList(), val algunsCantos: List<String> = emptyList(), val fora: Set<String> = emptySet()) {
        fun lista(canto: Boolean) = if (canto) cantos else ids
        /** (no geral) tudo que o dono distribui: pra todos e pra alguns */
        fun divididos(canto: Boolean) = (lista(canto) + if (canto) algunsCantos else alguns).distinct()
    }
    /** um BeatPlay instalado */
    class Cliente(val id: String, val nome: String, val aparelho: String, val versao: String, val tvs: Long,
                  val criado: Long, val visto: Long, val anuncios: Anuncios) {
        /** o mesmo código que aparece no BeatPlay dele, em Configurações */
        val codigo get() = id.take(6).uppercase().let { it.take(3) + "-" + it.drop(3) }
        /** o app dá sinal a cada 10 minutos enquanto está ligado */
        val online get() = visto > 0 && agora() - visto < 16 * 60_000L
        /** esse anúncio está marcado pra ele? */
        fun recebe(a: String, canto: Boolean, g: Anuncios) = if (a in g.lista(canto)) a !in anuncios.fora else a in anuncios.lista(canto)
        /** os que são só dele (fora da lista geral) */
        fun proprios(canto: Boolean, g: Anuncios) = anuncios.lista(canto).filter { it !in g.divididos(canto) }
        /** BeatPlay de antes da v88 não entende os desmarcados */
        val antigo get() = numeroVersao(versao).let { it in 1..87 }
    }
    private fun textos(doc: JSONObject, nome: String): List<String> {
        val a = campo(doc, nome)?.optJSONObject("arrayValue")?.optJSONArray("values") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it).optString("stringValue") }.filter { it.isNotEmpty() }
    }
    private fun nomeAlvo(cliente: String?) = if (cliente == null) "$DOCS/config/anuncios" else "$DOCS/clientes/$cliente"
    /** tela cheia (na troca de música) ou canto (pequeno, durante o vídeo) */
    private fun campoAlvo(cliente: String?, canto: Boolean) = if (canto) "cantos" else if (cliente == null) "gerais" else "anuncios"

    /** gerais + clientes, ou a mensagem de erro */
    fun anunciosEClientes(): Triple<Anuncios?, List<Cliente>, String?> {
        val t = token() ?: return Triple(null, emptyList(), "Sua sessão acabou. Entre de novo.")
        val (cod, g) = req("GET", "$BASE/config/anuncios", null, t)
        if (cod != 200 && cod != 404) return Triple(null, emptyList(), if (cod == -1) "Sem internet. Confere a conexão e tenta de novo." else "Não deu para ler os anúncios agora ($cod).")
        val (docs, erro) = lista("clientes")
        if (docs == null) return Triple(null, emptyList(), if (erro != null && erro.startsWith("O banco")) "Falta colar as regras novas no Firebase (Firestore Database > Regras > Publicar)." else erro)
        val cl = docs.map { Cliente(id(it), str(it, "nome"), str(it, "aparelho"), str(it, "versao"), num(it, "tvs") ?: 0, data(it, "criadoEm") ?: 0, data(it, "vistoEm") ?: 0,
            Anuncios(textos(it, "anuncios"), textos(it, "cantos"), textos(it, "parados").toSet(), true, fora = textos(it, "fora").toSet())) }
            .sortedWith(compareByDescending<Cliente> { it.online }.thenByDescending { it.visto })
        return Triple(Anuncios(textos(g, "gerais"), textos(g, "cantos"), textos(g, "parados").toSet(), bool(g, "prontos") == true,
            textos(g, "alguns"), textos(g, "algunsCantos")), cl, null)
    }

    private fun pastaFotos() = java.io.File(ctx.filesDir, "anuncios").apply { mkdirs() }
    /** a imagem do anúncio (baixa uma vez e guarda) */
    fun fotoAnuncio(a: String): java.io.File? {
        if (a.isEmpty() || !a.all { it.isLetterOrDigit() }) return null
        val f = java.io.File(pastaFotos(), "$a.jpg"); if (f.isFile) return f
        val (cod, doc) = req("GET", "$BASE/anuncios/$a", null, token() ?: return null)
        if (cod != 200) return null
        return try {
            val tmp = java.io.File(pastaFotos(), "$a.tmp")
            tmp.writeBytes(android.util.Base64.decode(campo(doc, "img")!!.getString("bytesValue"), android.util.Base64.DEFAULT))
            if (tmp.renameTo(f)) f else null
        } catch (_: Exception) { null }
    }

    private fun muda(nome: String, vararg t: JSONObject) = JSONObject().put("transform", JSONObject().put("document", nome).put("fieldTransforms", JSONArray(t.toList())))
    private fun array(campo: String, op: String, ids: List<String>) = JSONObject().put("fieldPath", campo)
        .put(op, JSONObject().put("values", JSONArray(ids.map { s(it) })))

    /** põe imagens (JPEG) nos gerais (cliente = null) ou num cliente só */
    fun poeAnuncios(cliente: String?, imagens: List<ByteArray>, canto: Boolean = false, prontos: Boolean = false): String? {
        val w = JSONArray(); val ids = ArrayList<String>()
        for (b in imagens) {
            val a = java.util.UUID.randomUUID().toString().replace("-", ""); ids += a
            w.put(JSONObject().put("update", JSONObject().put("name", "$DOCS/anuncios/$a").put("fields", JSONObject()
                .put("img", JSONObject().put("bytesValue", android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP)))))
                .put("updateTransforms", JSONArray().put(hora("criadoEm"))))
        }
        if (prontos) w.put(JSONObject().put("update", JSONObject().put("name", nomeAlvo(null)).put("fields", JSONObject().put("prontos", b(true))))
            .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("prontos"))))
        w.put(muda(nomeAlvo(cliente), array(campoAlvo(cliente, canto), "appendMissingElements", ids)))
        return commit(w).second
    }
    fun paraAnuncio(cliente: String?, a: String, parado: Boolean): String? =
        commit(JSONArray().put(muda(nomeAlvo(cliente), array("parados", if (parado) "appendMissingElements" else "removeAllFromArray", listOf(a))))).second
    /**
     * onde o anúncio passa: nos clientes [marcados] e, se [novos], também em quem instalar depois.
     * Um que é só de um cliente e continua num cliente só não entra na lista geral.
     */
    fun escolheOnde(a: String, canto: Boolean, novos: Boolean, marcados: Set<String>, g: Anuncios, clientes: List<Cliente>): String? {
        val proprio = a !in g.divididos(canto)
        val geral = !proprio || novos || marcados.size != 1
        val parado = if (proprio) clientes.any { a in it.anuncios.parados } else a in g.parados
        fun poe(campo: String, sim: Boolean) = array(campo, if (sim) "appendMissingElements" else "removeAllFromArray", listOf(a))
        val w = JSONArray()
        if (geral) w.put(muda(nomeAlvo(null), poe(campoAlvo(null, canto), novos), poe(if (canto) "algunsCantos" else "alguns", !novos), poe("parados", parado)))
        for (c in clientes) {
            val sim = c.id in marcados; val m = ArrayList<JSONObject>(); val an = c.anuncios
            fun acerta(campo: String, tem: Boolean, quer: Boolean) { if (tem != quer) m += poe(campo, quer) }
            acerta(campoAlvo(c.id, canto), a in an.lista(canto), !novos && sim)
            acerta("fora", a in an.fora, novos && !sim)
            acerta("parados", a in an.parados, !geral && sim && parado)
            if (m.isNotEmpty()) w.put(muda(nomeAlvo(c.id), *m.toTypedArray()))
        }
        return if (w.length() == 0) null else commit(w).second
    }
    /** apaga a imagem e tira ela de todo lugar */
    fun apagaAnuncio(a: String, canto: Boolean, g: Anuncios, clientes: List<Cliente>): String? {
        fun tira(campo: String) = array(campo, "removeAllFromArray", listOf(a))
        val w = JSONArray()
        if (a in g.divididos(canto)) w.put(muda(nomeAlvo(null), tira(campoAlvo(null, canto)), tira(if (canto) "algunsCantos" else "alguns"), tira("parados")))
        for (c in clientes) if (c.anuncios.let { a in it.lista(canto) || a in it.fora || a in it.parados })
            w.put(muda(nomeAlvo(c.id), tira(campoAlvo(c.id, canto)), tira("fora"), tira("parados")))
        w.put(JSONObject().put("delete", "$DOCS/anuncios/$a"))
        return commit(w).second.also { if (it == null) java.io.File(pastaFotos(), "$a.jpg").delete() }
    }
    // ---------------------------------------------------------------- anúncio com o link do app (QR Code)
    /** o link que o QR Code abre, o texto e qual anúncio do canto é o dele (config/divulga) */
    class Divulga(val link: String, val texto: String, val anuncio: String, val icone: String = "", val video: Boolean = false)
    fun divulga(): Divulga? {
        val (cod, doc) = req("GET", "$BASE/config/divulga", null, token() ?: return null)
        if (cod != 200) return null
        return Divulga(str(doc, "link"), str(doc, "texto"), str(doc, "anuncio"), str(doc, "icone"), bool(doc, "video") == true)
    }
    /** publica (ou troca) o anúncio do canto com o QR Code do link: o antigo sai de todo lugar */
    fun salvaDivulga(link: String, texto: String, jpeg: ByteArray, velho: String?, icone: String = ""): String? {
        val novo = "qr" + java.util.UUID.randomUUID().toString().replace("-", "")
        val w = JSONArray()
        w.put(JSONObject().put("update", JSONObject().put("name", "$DOCS/anuncios/$novo").put("fields", JSONObject()
            .put("img", JSONObject().put("bytesValue", android.util.Base64.encodeToString(jpeg, android.util.Base64.NO_WRAP)))))
            .put("updateTransforms", JSONArray().put(hora("criadoEm"))))
        w.put(muda(nomeAlvo(null), array("cantos", "appendMissingElements", listOf(novo))))
        if (!velho.isNullOrBlank()) {
            w.put(muda(nomeAlvo(null), array("cantos", "removeAllFromArray", listOf(velho)), array("algunsCantos", "removeAllFromArray", listOf(velho)), array("parados", "removeAllFromArray", listOf(velho))))
            w.put(JSONObject().put("delete", "$DOCS/anuncios/$velho"))
        }
        w.put(JSONObject().put("update", JSONObject().put("name", "$DOCS/config/divulga").put("fields", JSONObject()
            .put("link", s(link)).put("texto", s(texto)).put("anuncio", s(novo)).put("icone", s(icone))))
            .put("updateMask", JSONObject().put("fieldPaths", JSONArray(listOf("link", "texto", "anuncio", "icone")))))
        return commit(w).second
    }
    /** liga ou desliga o vídeo do SoundMusic no fim das músicas (usa o mesmo link do QR) */
    fun ligaVideo(on: Boolean): String? = commit(JSONArray().put(JSONObject()
        .put("update", JSONObject().put("name", "$DOCS/config/divulga").put("fields", JSONObject().put("video", b(on))))
        .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("video"))))).second
    /** tira o anúncio do link de todas as TVs */
    fun tiraDivulga(velho: String): String? {
        val w = JSONArray()
        w.put(muda(nomeAlvo(null), array("cantos", "removeAllFromArray", listOf(velho)), array("algunsCantos", "removeAllFromArray", listOf(velho)), array("parados", "removeAllFromArray", listOf(velho))))
        w.put(JSONObject().put("delete", "$DOCS/anuncios/$velho"))
        w.put(JSONObject().put("delete", "$DOCS/config/divulga"))
        return commit(w).second
    }

    fun nomeiaCliente(c: Cliente, nome: String): String? = commit(JSONArray().put(JSONObject()
        .put("update", JSONObject().put("name", "$DOCS/clientes/${c.id}").put("fields", JSONObject().put("nome", s(nome))))
        .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("nome")))
        .put("currentDocument", JSONObject().put("exists", true)))).second
    /** tira da lista e apaga os anúncios que são só dele (se o app ainda estiver em uso, ele volta como novo) */
    fun tiraCliente(c: Cliente, g: Anuncios): String? = commit(JSONArray().put(JSONObject().put("delete", "$DOCS/clientes/${c.id}"))
        .apply { (c.proprios(false, g) + c.proprios(true, g)).forEach { put(JSONObject().put("delete", "$DOCS/anuncios/$it")) } }).second

    // ================================================================ aviso para todos (aparece no SoundBeat)
    /** o aviso que está valendo agora: (texto, quando foi escrito) ou null */
    fun aviso(): Pair<String, Long>? {
        val t = token() ?: return null
        val (cod, j) = req("GET", "$BASE/avisos/geral", null, t)
        if (cod != 200) return null
        val texto = str(j, "texto"); if (texto.isBlank()) return null
        return texto to (num(j, "versao") ?: 0L)
    }
    /** escreve o aviso (texto vazio = apaga). Cada aviso novo aparece uma vez para cada pessoa */
    fun mandaAviso(texto: String): String? = commit(JSONArray().put(JSONObject()
        .put("update", JSONObject().put("name", "$DOCS/avisos/geral")
            .put("fields", JSONObject().put("texto", s(texto)).put("versao", n(System.currentTimeMillis())).put("de", s(email))))
        .put("updateTransforms", JSONArray().put(hora("em"))))).second

    fun ativar(c: Conta, ativa: Boolean): String? = commit(JSONArray().put(JSONObject()
        .put("update", JSONObject().put("name", "$DOCS/contas/${c.uid}").put("fields", JSONObject().put("ativa", b(ativa))))
        .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("ativa")))
        .put("currentDocument", JSONObject().put("exists", true)))).second

    /** lê um documento qualquer: (código, documento) */
    fun leDoc(caminho: String): Pair<Int, JSONObject> { val t = token() ?: return 0 to JSONObject(); return req("GET", "$BASE/$caminho", null, t) }
    private fun campoTxt(d: JSONObject, k: String) = d.optJSONObject("fields")?.optJSONObject(k)?.optString("stringValue").orEmpty()
    private fun campoNum(d: JSONObject, k: String) = d.optJSONObject("fields")?.optJSONObject(k)?.optString("integerValue")?.toLongOrNull() ?: 0L
    private fun campoBytes(d: JSONObject, k: String) = d.optJSONObject("fields")?.optJSONObject(k)?.optString("bytesValue").orEmpty()

    /** o que a pessoa colocou no SoundMusic: nome, foto (avatar do app ou foto dela) e o banner que está valendo */
    class Visual(val nome: String, val avatar: String, val foto: ByteArray?, val banner: ByteArray?, val bannerNome: String, val bannerDoDono: Boolean, val semPermissao: Boolean, val liberados: List<String> = emptyList())
    /** banners prontos liberados pra pessoa */
    fun liberados(c: Conta): List<String> {
        val (_, d) = leDoc("config/banner_${c.uid}")
        val a = d.optJSONObject("fields")?.optJSONObject("liberados")?.optJSONObject("arrayValue")?.optJSONArray("values") ?: return emptyList()
        return List(a.length()) { a.getJSONObject(it).optString("stringValue") }.filter { it.isNotBlank() }
    }
    fun visual(c: Conta): Visual {
        val (cp, p) = leDoc("contas/${c.uid}/dados/perfil")
        val (cb, b) = leDoc("contas/${c.uid}/dados/banner")
        val (_, bd) = leDoc("config/banner_${c.uid}")
        val foto = campoTxt(p, "foto").takeIf { it.isNotBlank() }?.let { try { android.util.Base64.decode(it, android.util.Base64.DEFAULT) } catch (_: Exception) { null } }
        val meu = if (cb == 200) campoNum(b, "versao") else -1L
        val dono = campoNum(bd, "versao")
        val doDono = dono > meu
        val v = if (doDono) campoBytes(bd, "video") else campoBytes(b, "video")
        val banner = v.takeIf { it.isNotBlank() }?.let { try { android.util.Base64.decode(it, android.util.Base64.DEFAULT) } catch (_: Exception) { null } }
        val nomeB = if (doDono) campoTxt(bd, "nome") else campoTxt(b, "nome")
        val la = bd.optJSONObject("fields")?.optJSONObject("liberados")?.optJSONObject("arrayValue")?.optJSONArray("values")
        val lib = if (la == null) emptyList() else List(la.length()) { la.getJSONObject(it).optString("stringValue") }
        return Visual(campoTxt(p, "nome"), campoTxt(p, "avatar"), foto, banner, nomeB, doDono, cp == 403 || cb == 403, lib)
    }

    /** banner em vídeo do perfil da pessoa (só Premium vitalício). bytes = null tira o banner */
    fun salvaBanner(c: Conta, bytes: ByteArray?, nome: String = ""): String? {
        if (bytes != null && bytes.size > 900_000) return "Vídeo muito grande (máximo 900 KB, uns 3 a 5 segundos)"
        val b64 = if (bytes == null) "" else android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
        // grava o vídeo valendo agora; um banner pronto (com nome) também entra na lista de banners da pessoa
        val w = JSONObject().put("update", JSONObject().put("name", "$DOCS/config/banner_${c.uid}")
            .put("fields", JSONObject().put("video", JSONObject().put("bytesValue", b64)).put("nome", s(nome)).put("versao", n(System.currentTimeMillis()))))
            .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("video").put("nome").put("versao")))
        if (nome.isNotBlank()) w.put("updateTransforms", JSONArray().put(JSONObject().put("fieldPath", "liberados")
            .put("appendMissingElements", JSONObject().put("values", JSONArray().put(s(nome))))))
        return commit(JSONArray().put(w)).second
    }

    /** põe um banner pronto na biblioteca da pessoa (não muda o banner que ela está usando) */
    fun daBanner(c: Conta, nome: String): String? = commit(JSONArray().put(JSONObject()
        .put("update", JSONObject().put("name", "$DOCS/config/banner_${c.uid}").put("fields", JSONObject()))
        .put("updateMask", JSONObject().put("fieldPaths", JSONArray()))
        .put("updateTransforms", JSONArray().put(JSONObject().put("fieldPath", "liberados")
            .put("appendMissingElements", JSONObject().put("values", JSONArray().put(s(nome)))))))).second

    /** tira um banner pronto da lista da pessoa (se estiver valendo, sai do perfil dela) */
    fun tiraDaLista(c: Conta, nome: String): String? {
        val w = JSONObject().put("update", JSONObject().put("name", "$DOCS/config/banner_${c.uid}").put("fields", JSONObject()))
            .put("updateMask", JSONObject().put("fieldPaths", JSONArray()))
            .put("updateTransforms", JSONArray().put(JSONObject().put("fieldPath", "liberados")
                .put("removeAllFromArray", JSONObject().put("values", JSONArray().put(s(nome))))))
        return commit(JSONArray().put(w)).second
    }

    /** plano da pessoa: "premium" (tudo menos a TV) ou "pro" (tudo + SoundMusic TV) */
    fun mudaPlano(c: Conta, plano: String): String? = commit(JSONArray().put(JSONObject()
        .put("update", JSONObject().put("name", "$DOCS/contas/${c.uid}").put("fields", JSONObject().put("plano", s(plano))))
        .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("plano")))
        .put("currentDocument", JSONObject().put("exists", true)))).second

    /** tira o Premium: a pessoa continua usando no plano normal (sem prazo) */
    fun tiraPremium(c: Conta): String? = commit(JSONArray().put(JSONObject()
        .put("update", JSONObject().put("name", "$DOCS/contas/${c.uid}").put("fields", JSONObject().put("dias", n(0)).put("semPremium", b(true))))
        .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("dias").put("venceEm").put("vitalicio").put("semPremium")))
        .put("currentDocument", JSONObject().put("exists", true)))).second

    /** Premium por [dias] (somando ao que falta, ou contando de hoje com deHoje). dias = 0 deixa vitalício */
    fun renovar(c: Conta, dias: Long, deHoje: Boolean = false): String? {
        val escrita = if (dias <= 0) JSONObject()
            // dias = 0, sem venceEm (fica fora dos campos, então é apagado) e marcada vitalícia (senão conta nova cai no teste de 7 dias)
            .put("update", JSONObject().put("name", "$DOCS/contas/${c.uid}").put("fields", JSONObject().put("dias", n(0)).put("vitalicio", JSONObject().put("booleanValue", true)).put("semPremium", b(false))))
            .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("dias").put("venceEm").put("vitalicio").put("semPremium")))
        else {
            val base = if (deHoje) agora() else maxOf(agora(), c.vence)
            JSONObject()
                .put("update", JSONObject().put("name", "$DOCS/contas/${c.uid}")
                    .put("fields", JSONObject().put("venceEm", JSONObject().put("timestampValue", iso(base + dias * DIA))).put("semPremium", b(false))))
                .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("venceEm").put("vitalicio").put("semPremium")))
        }
        escrita.put("currentDocument", JSONObject().put("exists", true))
        return commit(JSONArray().put(escrita)).second
    }

    // ---------------------------------------------------------------- recados das pessoas
    data class Recado(val id: String, val uid: String, val email: String, val nome: String, val tipo: String, val texto: String, val versao: String, val nivel: String, val quando: Long)
    fun recados(): Pair<List<Recado>?, String?> {
        val (docs, erro) = lista("recados")
        if (docs == null) return null to erro
        return docs.map { d -> Recado(d.optString("name").substringAfterLast("/"), str(d, "uid"), str(d, "email"), str(d, "nome"), str(d, "tipo"),
            str(d, "texto"), str(d, "versao"), str(d, "nivel"), data(d, "criadoEm") ?: 0) }.sortedByDescending { it.quando } to null
    }
    fun apagaRecado(id: String): String? = commit(JSONArray().put(JSONObject().put("delete", "$DOCS/recados/$id"))).second

    private fun commit(escritas: JSONArray): Pair<Int, String?> {
        val t = token() ?: return 0 to "Sua sessão acabou. Entre de novo."
        val (cod, j) = req("POST", "$BASE:commit", JSONObject().put("writes", escritas).toString(), t)
        val msg = j.optJSONObject("error")?.optString("message").orEmpty()
        return cod to when (cod) {
            200 -> null
            -1 -> "Sem internet. Confere a conexão e tenta de novo."
            403 -> "O banco não deixou gravar. Confere se as regras novas foram publicadas e se sua conta está em admins."
            else -> "Não deu certo agora ($cod $msg)."
        }
    }

    // ================================================================ campos
    private fun s(v: String) = JSONObject().put("stringValue", v)
    private fun b(v: Boolean) = JSONObject().put("booleanValue", v)
    private fun n(v: Long) = JSONObject().put("integerValue", v.toString())
    private fun hora(campo: String) = JSONObject().put("fieldPath", campo).put("setToServerValue", "REQUEST_TIME")

    private fun campo(doc: JSONObject, nome: String) = doc.optJSONObject("fields")?.optJSONObject(nome)
    private fun str(doc: JSONObject, nome: String) = campo(doc, nome)?.optString("stringValue").orEmpty()
    private fun bool(doc: JSONObject, nome: String) = campo(doc, nome)?.let { if (it.has("booleanValue")) it.optBoolean("booleanValue") else null }
    private fun num(doc: JSONObject, nome: String) = campo(doc, nome)?.let {
        when {
            it.has("integerValue") -> it.optString("integerValue").toLongOrNull()
            it.has("doubleValue") -> it.optDouble("doubleValue").toLong()
            else -> null
        }
    }
    private fun utc(fmt: String) = SimpleDateFormat(fmt, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    private fun data(doc: JSONObject, nome: String): Long? {
        val v = campo(doc, nome)?.optString("timestampValue").orEmpty()
        if (v.length < 19) return null
        return try { utc("yyyy-MM-dd'T'HH:mm:ss").parse(v.substring(0, 19))?.time } catch (_: Exception) { null }
    }
    private fun iso(ms: Long) = utc("yyyy-MM-dd'T'HH:mm:ss'Z'").format(Date(ms))

    // ================================================================ internet
    @Volatile private var diferenca = 0L

    /** devolve (código HTTP, resposta). Código -1 = sem internet */
    private fun req(metodo: String, url: String, body: String?, token: String? = null,
                    tipo: String = "application/json"): Pair<Int, JSONObject> = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = metodo; c.connectTimeout = 12000; c.readTimeout = 20000
        c.setRequestProperty("Content-Type", tipo)
        if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
        val cod = c.responseCode
        if (c.date > 0) diferenca = c.date - System.currentTimeMillis()
        val txt = (if (cod in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        c.disconnect()
        cod to (try { JSONObject(txt.ifBlank { "{}" }) } catch (_: Exception) { JSONObject() })
    } catch (_: Exception) {
        -1 to JSONObject().put("error", JSONObject().put("message", "SEM_INTERNET"))
    }
}
