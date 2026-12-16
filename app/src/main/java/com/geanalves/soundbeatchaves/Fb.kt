package com.geanalves.soundbeatchaves

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Fala com o mesmo Firebase do SoundBeat (Authentication + Firestore), direto pelas APIs, sem biblioteca.
 * Só entra quem tem o documento admins/{uid} no banco. As regras do banco é que garantem isso.
 *
 * chaves/{CHAVE}: usada, dias (0 = vitalícia), nota, criadaEm, e quando usada: uid, email, usadaEm.
 * contas/{uid}:   email, chave, ativa, dias, inicio, criadaEm, venceEm (opcional, troca o vencimento).
 */
object Fb {
    private val API_KEY = BuildConfig.FIREBASE_API_KEY
    private val PROJETO = BuildConfig.FIREBASE_PROJECT_ID
    private val DOCS get() = "projects/$PROJETO/databases/(default)/documents"
    private val BASE get() = "https://firestore.googleapis.com/v1/$DOCS"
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
                "SoundBeat e toque em Publicar. Seu UID: $uid"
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
    class Chave(val id: String, val usada: Boolean, val dias: Long, val nota: String, val criadaEm: Long,
                val email: String, val usadaEm: Long, val defeito: String? /* chave feita à mão com campo errado */)

    /** "sb-ab12 cd34" -> "SB-AB12CD34", do mesmo jeito que o SoundBeat lê o que a pessoa digita */
    fun normaliza(chave: String) = chave.trim().uppercase().replace(Regex("\\s+"), "")

    class Conta(val uid: String, val email: String, val chave: String, val ativa: Boolean, val dias: Long,
                val vence: Long /* 0 = vitalício */, val criadaEm: Long)

    /** hora certa (a do servidor, se já veio alguma resposta) */
    fun agora(): Long = System.currentTimeMillis() + diferenca

    fun vencida(c: Conta) = c.vence > 0 && agora() >= c.vence

    fun prazo(dias: Long) = when {
        dias <= 0 -> "Vitalício"
        dias == 365L -> "1 ano"
        dias % 365 == 0L -> "${dias / 365} anos"
        else -> "$dias dias"
    }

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

    fun chaves(): Pair<List<Chave>?, String?> {
        val (docs, erro) = lista("chaves")
        if (docs == null) return null to erro
        return docs.map {
            val usada = bool(it, "usada")
            val livre = str(it, "uid").isBlank()
            val defeito = when {
                id(it) != normaliza(id(it)) -> "o nome da chave tem letra minúscula ou espaço"
                usada == null && livre -> "o campo usada não está como verdadeiro/falso (boolean)"
                campo(it, "dias") != null && num(it, "dias") == null -> "o campo dias não está como número"
                else -> null
            }
            Chave(id(it), usada == true, num(it, "dias") ?: str(it, "dias").trim().toLongOrNull() ?: 0, str(it, "nota"),
                data(it, "criadaEm") ?: 0, str(it, "email"), data(it, "usadaEm") ?: 0, if (livre) defeito else null)
        }.sortedByDescending { it.criadaEm } to null
    }

    fun contas(): Pair<List<Conta>?, String?> {
        val (docs, erro) = lista("contas")
        if (docs == null) return null to erro
        return docs.map {
            val dias = num(it, "dias") ?: 0
            val vence = data(it, "venceEm")
                ?: if (dias > 0) ((data(it, "inicio") ?: data(it, "criadaEm"))?.let { ini -> ini + dias * DIA } ?: 0) else 0
            Conta(id(it), str(it, "email"), str(it, "chave"), bool(it, "ativa") != false, dias, vence, data(it, "criadaEm") ?: 0)
        }.sortedByDescending { it.criadaEm } to null
    }

    // ================================================================ mudar
    private val LETRAS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"   // sem I, O, 0 e 1
    private val rnd = SecureRandom()
    private fun bloco() = (1..4).map { LETRAS[rnd.nextInt(LETRAS.length)] }.joinToString("")
    fun novaChave() = "SB-${bloco()}-${bloco()}-${bloco()}"

    /** cria qtd chaves com o prazo dado (0 = vitalícia). Devolve as chaves criadas ou a mensagem de erro */
    fun gerar(dias: Long, qtd: Int, nota: String): Pair<List<String>?, String?> {
        repeat(3) {   // se uma chave sorteada já existir (quase impossível), sorteia de novo
            val novas = (1..qtd).map { novaChave() }.distinct()
            val escritas = JSONArray()
            for (c in novas) {
                val campos = JSONObject().put("usada", b(false)).put("dias", n(dias))
                if (nota.isNotBlank()) campos.put("nota", s(nota.trim()))
                escritas.put(JSONObject()
                    .put("update", JSONObject().put("name", "$DOCS/chaves/$c").put("fields", campos))
                    .put("updateTransforms", JSONArray().put(hora("criadaEm")))
                    .put("currentDocument", JSONObject().put("exists", false)))
            }
            val (cod, erro) = commit(escritas)
            if (cod == 200) return novas to null
            if (cod != 409 && cod != 400) return null to erro
        }
        return null to "Não deu para criar as chaves agora. Tenta de novo."
    }

    /** conserta chaves feitas à mão: usada = false (boolean), dias como número e o nome em maiúsculas sem espaço */
    fun consertar(lista: List<Chave>): String? {
        val escritas = JSONArray()
        for (k in lista) {
            val certo = normaliza(k.id)
            val campos = JSONObject().put("usada", b(false)).put("dias", n(k.dias))
            if (k.nota.isNotBlank()) campos.put("nota", s(k.nota))
            if (certo != k.id) {
                // cria com o nome certo e apaga a errada (o ID do documento não muda)
                escritas.put(JSONObject()
                    .put("update", JSONObject().put("name", "$DOCS/chaves/$certo").put("fields", campos))
                    .put("updateTransforms", JSONArray().put(hora("criadaEm")))
                    .put("currentDocument", JSONObject().put("exists", false)))
                escritas.put(JSONObject().put("delete", "$DOCS/chaves/${k.id}"))
            } else {
                escritas.put(JSONObject()
                    .put("update", JSONObject().put("name", "$DOCS/chaves/$certo").put("fields", campos))
                    .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("usada").put("dias")))
                    .put("currentDocument", JSONObject().put("exists", true)))
            }
        }
        return commit(escritas).second
    }

    fun apagarChave(id: String): String? =
        commit(JSONArray().put(JSONObject().put("delete", "$DOCS/chaves/$id"))).second

    fun ativar(c: Conta, ativa: Boolean): String? = commit(JSONArray().put(JSONObject()
        .put("update", JSONObject().put("name", "$DOCS/contas/${c.uid}").put("fields", JSONObject().put("ativa", b(ativa))))
        .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("ativa")))
        .put("currentDocument", JSONObject().put("exists", true)))).second

    /** soma o prazo ao acesso (a partir de hoje se já venceu). dias = 0 deixa vitalício */
    fun renovar(c: Conta, dias: Long): String? {
        val escrita = if (dias <= 0) JSONObject()
            // dias = 0 e sem venceEm (fica fora dos campos, então é apagado) = vitalício
            .put("update", JSONObject().put("name", "$DOCS/contas/${c.uid}").put("fields", JSONObject().put("dias", n(0))))
            .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("dias").put("venceEm")))
        else {
            val base = maxOf(agora(), c.vence)
            JSONObject()
                .put("update", JSONObject().put("name", "$DOCS/contas/${c.uid}")
                    .put("fields", JSONObject().put("venceEm", JSONObject().put("timestampValue", iso(base + dias * DIA)))))
                .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("venceEm")))
        }
        escrita.put("currentDocument", JSONObject().put("exists", true))
        return commit(JSONArray().put(escrita)).second
    }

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
