package dev.negri.mostrador.celular

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** Artes que se revezam no relógio, na ordem; troca é "acordar" ou "minuto" (os nomes de wff.por_arte). */
data class Colecao(val id: String, val nome: String, val artes: List<String>, val troca: String) {
    fun json(): JSONObject = JSONObject().put("id", id).put("nome", nome).put("artes", JSONArray(artes)).put("troca", troca)

    companion object {
        fun ler(j: JSONObject): Colecao {
            val a = j.getJSONArray("artes")
            return Colecao(j.getString("id"), j.getString("nome"), (0 until a.length()).map(a::getString), j.getString("troca"))
        }
    }
}

/** Quantas artes cabem num mostrador; o mesmo MAXIMO de mostrador/app.py. */
const val MAXIMO = 12

fun quando(troca: String) = if (troca == "acordar") "ao acender a tela" else "a cada minuto"

private fun arquivo(contexto: Context) = File(contexto.filesDir, "colecoes.json")

/** As coleções que ainda têm pelo menos duas artes. */
fun colecoes(contexto: Context): List<Colecao> {
    val arq = arquivo(contexto).takeIf { it.exists() } ?: return emptyList()
    val existem = artes(contexto).map { it.pasta.name }.toSet()
    val lista = JSONArray(arq.readText())
    return (0 until lista.length()).map { Colecao.ler(lista.getJSONObject(it)) }
        .map { c -> c.copy(artes = c.artes.filter { it in existem }) }.filter { it.artes.size > 1 }
}

private fun gravar(contexto: Context, lista: List<Colecao>) =
    arquivo(contexto).gravar(JSONArray(lista.map { it.json() }).toString())

fun guardar(contexto: Context, colecao: Colecao) {
    val antes = colecoes(contexto)
    gravar(contexto, if (antes.any { it.id == colecao.id }) antes.map { if (it.id == colecao.id) colecao else it }
        else listOf(colecao) + antes)
}

fun apagar(contexto: Context, colecao: Colecao) = gravar(contexto, colecoes(contexto).filter { it.id != colecao.id })

private fun noRelogio(contexto: Context) = File(contexto.filesDir, "no_relogio.json")

/** O último envio que o relógio confirmou: uma coleção, ou uma arte só. */
fun ultimoEnvio(contexto: Context): Colecao? =
    noRelogio(contexto).takeIf { it.exists() }?.let { Colecao.ler(JSONObject(it.readText())) }

fun lembrarEnvio(contexto: Context, colecao: Colecao) = noRelogio(contexto).gravar(colecao.json().toString())
