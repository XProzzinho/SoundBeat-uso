package com.geanalves.soundbeatchaves

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger

/**
 * Fala com o BeatPlay que está neste mesmo celular (RemoteService, a mesma porta que o SoundBeat usa)
 * pra ver e trocar o estilo da festa na TV. O BeatPlay só atende apps com a mesma assinatura.
 */
class BeatPlay(private val ctx: Context, private val mudou: () -> Unit) {
    enum class Situacao { LIGANDO, PRONTO, SEM_APP, ANTIGO }
    class Estilo(val chave: String, val nome: String, val descricao: String)

    var situacao = Situacao.LIGANDO; private set
    var estilos: List<Estilo> = emptyList(); private set
    var atual = ""; private set

    private val ui = Handler(Looper.getMainLooper())
    private var porta: Messenger? = null
    private var ligado = false
    // BeatPlay de antes desta função não responde a pergunta
    private val semResposta = Runnable { if (situacao == Situacao.LIGANDO) { situacao = Situacao.ANTIGO; mudou() } }

    private val ouvido = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(m: Message) {
            if (m.what != ESTILOS || !ligado) return
            val b = m.data ?: return
            val chaves = b.getStringArrayList("chaves") ?: return
            val nomes = b.getStringArrayList("nomes") ?: return
            val descricoes = b.getStringArrayList("descricoes") ?: arrayListOf()
            ui.removeCallbacks(semResposta)
            estilos = chaves.mapIndexed { i, c -> Estilo(c, nomes.getOrNull(i) ?: c, descricoes.getOrNull(i).orEmpty()) }
            atual = b.getString("estilo").orEmpty()
            situacao = Situacao.PRONTO
            mudou()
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
    }
}
