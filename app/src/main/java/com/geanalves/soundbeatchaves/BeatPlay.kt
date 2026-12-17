package com.geanalves.soundbeatchaves

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import java.io.File
import java.util.concurrent.Executors

/**
 * Fala com o BeatPlay que está neste mesmo celular (RemoteService, a mesma porta que o SoundBeat usa)
 * pra ver e trocar o estilo da festa e os anúncios que passam na TV entre as músicas. O BeatPlay só atende apps com a mesma assinatura.
 */
class BeatPlay(private val ctx: Context, private val mudou: () -> Unit) {
    enum class Situacao { LIGANDO, PRONTO, SEM_APP, ANTIGO }
    class Estilo(val chave: String, val nome: String, val descricao: String)
    class Anuncio(val id: String, val ativo: Boolean, val foto: Bitmap?)

    var situacao = Situacao.LIGANDO; private set
    var estilos: List<Estilo> = emptyList(); private set
    var atual = ""; private set
    var anuncios: List<Anuncio> = emptyList(); private set
    /** imagens escolhidas na galeria, esperando o BeatPlay receber */
    private val esperando = ArrayDeque<File>()
    /** a última imagem não entrou (a tela avisa e apaga) */
    var naoEntrou = false
    private val fotos = HashMap<String, Bitmap>()
    private val fundo = Executors.newSingleThreadExecutor()

    private val ui = Handler(Looper.getMainLooper())
    private var porta: Messenger? = null
    private var ligado = false
    // BeatPlay de antes desta função não responde a pergunta
    private val semResposta = Runnable { if (situacao == Situacao.LIGANDO) { situacao = Situacao.ANTIGO; mudou() } }

    private val ouvido = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(m: Message) {
            if (!ligado) return
            val b = m.data ?: return
            if (m.what == ANUNCIOS) { recebeAnuncios(b); return }
            if (m.what != ESTILOS) return
            val chaves = b.getStringArrayList("chaves") ?: return
            val nomes = b.getStringArrayList("nomes") ?: return
            val descricoes = b.getStringArrayList("descricoes") ?: arrayListOf()
            ui.removeCallbacks(semResposta)
            estilos = chaves.mapIndexed { i, c -> Estilo(c, nomes.getOrNull(i) ?: c, descricoes.getOrNull(i).orEmpty()) }
            atual = b.getString("estilo").orEmpty()
            val primeira = situacao != Situacao.PRONTO
            situacao = Situacao.PRONTO
            mudou()
            if (primeira) { mandaAnuncio(Bundle()); mandaEsperando() }
        }
    })

    private val conexao = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName?, b: IBinder?) {
            porta = Messenger(b ?: return)
            if (!manda(null)) return
            ui.removeCallbacks(semResposta); ui.postDelayed(semResposta, 5000)
        }
        // o BeatPlay fechou (ou atualizou): o Android liga de novo sozinho quando ele voltar
        override fun onServiceDisconnected(n: ComponentName?) { porta = null; situacao = Situacao.LIGANDO; mudou() }
    }

    fun liga() {
        if (ligado) return
        situacao = Situacao.LIGANDO
        ligado = true
        val achou = try {
            ctx.bindService(Intent().setComponent(ComponentName(PACOTE, "$PACOTE.RemoteService")), conexao, Context.BIND_AUTO_CREATE)
        } catch (_: Exception) { false }
        if (!achou) { desliga(); situacao = Situacao.SEM_APP }
    }

    fun desliga() {
        ui.removeCallbacks(semResposta)
        if (ligado) try { ctx.unbindService(conexao) } catch (_: Exception) {}
        ligado = false; porta = null
    }

    private fun recebeAnuncios(b: Bundle) {
        val ids = b.getStringArrayList("ids") ?: return
        val ativos = b.getBooleanArray("ativos") ?: BooleanArray(ids.size) { true }
        @Suppress("DEPRECATION") val imgs = b.getParcelableArrayList<ParcelFileDescriptor>("imgs") ?: arrayListOf()
        val ok = b.getBoolean("ok", true)
        fundo.execute {
            ids.forEachIndexed { i, id ->
                val pfd = imgs.getOrNull(i) ?: return@forEachIndexed
                try {
                    if (id !in fotos) BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor, null,
                        BitmapFactory.Options().apply { inSampleSize = 4 })?.let { fotos[id] = it }
                } catch (_: Throwable) {} finally { try { pfd.close() } catch (_: Exception) {} }
            }
            fotos.keys.retainAll(ids.toSet())
            val l = ids.mapIndexed { i, id -> Anuncio(id, ativos.getOrElse(i) { true }, fotos[id]) }
            ui.post { anuncios = l; if (!ok) naoEntrou = true; mudou(); poeProntos() }
        }
    }

    /** os dois "Anuncie aqui" que já vêm no painel: entram sozinhos uma vez só (se apagar, não voltam) */
    private fun poeProntos() {
        val p = ctx.getSharedPreferences("sb_anuncios", Context.MODE_PRIVATE)
        if (p.getBoolean("prontos", false) || porta == null || anuncios.size + 2 > MAX_ANUNCIOS) return
        p.edit().putBoolean("prontos", true).apply()
        try {
            for (n in listOf("anuncio1.jpg", "anuncio2.jpg")) {
                val f = File.createTempFile("pronto", ".jpg", ctx.cacheDir)
                ctx.assets.open("anuncios/$n").use { i -> f.outputStream().use { i.copyTo(it) } }
                poeAnuncio(f)
            }
        } catch (_: Exception) {}
    }

    /** imagem da galeria, já no tamanho da TV; vai assim que o BeatPlay estiver ligado */
    fun poeAnuncio(f: File) { esperando.addLast(f); if (situacao == Situacao.PRONTO && porta != null) mandaEsperando() }
    private fun mandaEsperando() {
        while (esperando.isNotEmpty()) {
            val f = esperando.first()
            val foi = try {
                ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    mandaAnuncio(Bundle().apply { putString("acao", "poe"); putParcelable("img", pfd) })
                }
            } catch (_: Exception) { false }
            if (!foi) return   // fica na espera pra quando ligar de novo
            esperando.removeFirst(); f.delete()   // o BeatPlay já está com o arquivo aberto
        }
    }
    fun ligaAnuncio(id: String, ativo: Boolean): Boolean = mandaAnuncio(Bundle().apply { putString("acao", "liga"); putString("id", id); putBoolean("ativo", ativo) })
    fun tiraAnuncio(id: String): Boolean = mandaAnuncio(Bundle().apply { putString("acao", "tira"); putString("id", id) })
    private fun mandaAnuncio(b: Bundle): Boolean = try {
        val p = porta
        p?.send(Message.obtain(null, ANUNCIO).apply { replyTo = ouvido; data = b })
        p != null
    } catch (_: Exception) { false }

    /** troca o estilo; a tela muda quando o BeatPlay confirmar. Falso = não deu pra mandar */
    fun escolhe(chave: String): Boolean = manda(chave)

    private fun manda(estilo: String?): Boolean = try {
        val p = porta
        p?.send(Message.obtain(null, ESTILO).apply {
            replyTo = ouvido
            data = Bundle().apply { if (estilo != null) putString("estilo", estilo) }
        })
        p != null
    } catch (_: Exception) { false }

    companion object {
        const val PACOTE = "com.geanalves.transmiplay"
        private const val ESTILO = 4
        private const val ESTILOS = 11
        private const val ANUNCIO = 5
        private const val ANUNCIOS = 12
        const val MAX_ANUNCIOS = 20
    }
}
