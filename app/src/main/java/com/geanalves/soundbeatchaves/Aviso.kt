package com.geanalves.soundbeatchaves

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
import kotlin.concurrent.thread

/**
 * Aviso de conta nova: a cada 15 minutos (mesmo com o painel fechado) busca as contas
 * e manda uma notificação para cada conta que apareceu desde a última vez.
 * A primeira vez só guarda quem já existe, para não avisar de todo mundo de uma vez.
 */
class Aviso : JobService() {
    override fun onStartJob(p: JobParameters?): Boolean {
        thread {
            // roda com o painel fechado: nenhum erro aqui pode derrubar o app
            try { confere(applicationContext) } catch (_: Throwable) {}
            try { jobFinished(p, false) } catch (_: Throwable) {}
        }
        return true
    }
    override fun onStopJob(p: JobParameters?) = true

    companion object {
        private const val JOB = 77
        private const val CANAL = "contas_novas"
        private fun p(c: Context) = c.getSharedPreferences("sb_aviso", Context.MODE_PRIVATE)

        fun ligado(c: Context) = p(c).getBoolean("ligado", true)
        fun muda(c: Context, sim: Boolean) { p(c).edit().putBoolean("ligado", sim).apply(); if (sim) liga(c) else desliga(c) }

        fun liga(c: Context) {
            if (!ligado(c)) return
            val js = c.getSystemService(JobScheduler::class.java) ?: return
            if (js.getPendingJob(JOB) != null) return
            // nunca deixa o aviso derrubar o painel: se o Android recusar, só fica sem o aviso
            try {
                js.schedule(JobInfo.Builder(JOB, ComponentName(c, Aviso::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(15 * 60_000L)
                    .setPersisted(true)
                    .build())
            } catch (_: Exception) {}
        }
        private fun desliga(c: Context) { c.getSystemService(JobScheduler::class.java)?.cancel(JOB) }

        private fun conhecidas(c: Context): MutableSet<String>? {
            val s = p(c).getString("uids", null) ?: return null
            return try { val a = JSONArray(s); MutableList(a.length()) { a.getString(it) }.toMutableSet() } catch (_: Exception) { null }
        }
        private fun guarda(c: Context, uids: Set<String>) = p(c).edit().putString("uids", JSONArray(uids.toList()).toString()).apply()

        /** o painel carregou a lista: marca todas como vistas (o dono já está olhando) */
        fun conhece(c: Context, contas: List<Fb.Conta>) {
            val k = conhecidas(c) ?: mutableSetOf()
            k += contas.map { it.uid }; guarda(c, k)
        }

        private fun confere(c: Context) {
            if (!ligado(c)) return
            Fb.init(c)
            if (!Fb.logado) return
            val (lista, erro) = Fb.contas()
            if (erro != null || lista == null) return
            val k = conhecidas(c)
            if (k == null) { guarda(c, lista.map { it.uid }.toSet()); return }
            val novas = lista.filter { it.uid !in k }
            if (novas.isEmpty()) return
            avisa(c, novas)
            k += novas.map { it.uid }; guarda(c, k)
        }

        private fun avisa(c: Context, novas: List<Fb.Conta>) {
            val nm = c.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CANAL, "Contas novas", NotificationManager.IMPORTANCE_DEFAULT))
            val abre = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val titulo = if (novas.size == 1) "Conta nova no SoundMusic" else "${novas.size} contas novas no SoundMusic"
            val texto = novas.joinToString(", ") { it.email.ifBlank { "sem e-mail" } }
            @Suppress("DEPRECATION")
            val b = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(c, CANAL) else android.app.Notification.Builder(c)
            val n = b.setSmallIcon(android.R.drawable.stat_notify_more)
                .setContentTitle(titulo).setContentText(texto)
                .setStyle(android.app.Notification.BigTextStyle().bigText(texto))
                .setContentIntent(abre).setAutoCancel(true).build()
            try { nm.notify((System.currentTimeMillis() % 100000).toInt(), n) } catch (_: SecurityException) {}
        }
    }
}
