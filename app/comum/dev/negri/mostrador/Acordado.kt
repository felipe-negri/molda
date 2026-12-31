package dev.negri.mostrador

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context

private const val TAREFA = 26

/** Uma tarefa que não faz nada: enquanto ela dura, o Android considera que o app está trabalhando. */
class Acordado : JobService() {
    override fun onStartJob(dados: JobParameters): Boolean = synchronized(Acordado) {
        if (abertos > 0) rodando = this to dados
        abertos > 0
    }

    override fun onStopJob(dados: JobParameters): Boolean {
        synchronized(Acordado) { rodando = null }
        Registro.anotar("o sistema não deixou o app continuar trabalhando fora da tela (motivo ${dados.stopReason})")
        return false
    }

    companion object {
        private var abertos = 0
        private var rodando: Pair<Acordado, JobParameters>? = null

        fun segurar(contexto: Context): Unit = synchronized(this) {
            if (abertos++ > 0) return
            val tarefa = JobInfo.Builder(TAREFA, ComponentName(contexto, Acordado::class.java))
            val agenda = contexto.getSystemService(JobScheduler::class.java)
            // sem cota para uma tarefa urgente, a comum ainda ajuda se começar a tempo
            if (agenda.schedule(tarefa.setExpedited(true).build()) != JobScheduler.RESULT_SUCCESS) {
                Registro.anotar("sem cota para manter o app acordado")
                agenda.schedule(tarefa.setExpedited(false).setOverrideDeadline(0).build())
            }
        }

        fun soltar(contexto: Context): Unit = synchronized(this) {
            if (--abertos > 0) return
            rodando?.let { (servico, dados) -> servico.jobFinished(dados, false) }
                ?: contexto.getSystemService(JobScheduler::class.java).cancel(TAREFA)
            rodando = null
        }
    }
}

/** Fora da tela, o Android congela o app em uns 10 s, mesmo no meio de um envio. Durante [trabalho], não. */
inline fun <T> acordado(contexto: Context, trabalho: () -> T): T {
    Acordado.segurar(contexto)
    try {
        return trabalho()
    } finally {
        Acordado.soltar(contexto)
    }
}
