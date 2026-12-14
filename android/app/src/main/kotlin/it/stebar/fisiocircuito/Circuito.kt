package it.stebar.fisiocircuito

import org.json.JSONException
import org.json.JSONObject

enum class Tipo { A_TEMPO, A_RIPETIZIONE }

data class Esercizio(
    val nome: String,
    val tipo: Tipo,
    val posizionamento: Int,
    val durata: Int,
    val ripetizioni: Int,
    val tempoRipetizione: Int,
)

data class Circuito(
    val giri: Int,
    val pausaTraGiri: Int,
    val esercizi: List<Esercizio>,
) {
    /** Durata totale in secondi, preparazione iniziale compresa. */
    fun durataTotale(): Int = Piano.costruisci(this).sumOf { it.secondi }
}

/** Errore leggibile da Stefano: dice cosa non va e dove. */
class ErroreCircuito(messaggio: String) : Exception(messaggio)

object LettoreCircuito {

    /** Legge il testo di circuito.json; in caso di problemi lancia ErroreCircuito con un messaggio in italiano. */
    fun leggi(testoOriginale: String): Circuito {
        val testo = testoOriginale.removePrefix("\uFEFF")
        if (testo.isBlank()) throw ErroreCircuito("il file è vuoto")

        val radice = try {
            JSONObject(testo)
        } catch (e: JSONException) {
            throw ErroreCircuito("errore di scrittura " + posizione(e, testo))
        }

        val c = radice.optJSONObject("circuito")
            ?: throw ErroreCircuito("manca il blocco \"circuito\"")

        val giri = intero(c, "giri_totali", "circuito", minimo = 1)
        val pausa = intero(c, "pausa_tra_circuiti_secondi", "circuito", minimo = 0)
        val lista = c.optJSONArray("esercizi")
            ?: throw ErroreCircuito("manca l'elenco \"esercizi\"")
        if (lista.length() == 0) throw ErroreCircuito("l'elenco \"esercizi\" è vuoto")

        val esercizi = (0 until lista.length()).map { i ->
            val e = lista.optJSONObject(i)
                ?: throw ErroreCircuito("l'esercizio n. ${i + 1} non è scritto tra parentesi graffe")
            val nome = e.optString("nome", "").trim()
            val dove = if (nome.isEmpty()) "esercizio n. ${i + 1}" else "esercizio n. ${i + 1} ($nome)"
            if (nome.isEmpty()) throw ErroreCircuito("$dove: manca \"nome\"")
            val posizionamento = intero(e, "tempo_posizionamento_secondi", dove, minimo = 0)
            when (val tipo = e.optString("tipo", "")) {
                "a_tempo" -> Esercizio(
                    nome, Tipo.A_TEMPO, posizionamento,
                    durata = intero(e, "durata_complessiva_secondi", dove, minimo = 1),
                    ripetizioni = 0, tempoRipetizione = 0,
                )
                "a_ripetizione" -> Esercizio(
                    nome, Tipo.A_RIPETIZIONE, posizionamento,
                    durata = 0,
                    ripetizioni = intero(e, "numero_ripetizioni", dove, minimo = 1),
                    tempoRipetizione = intero(e, "tempo_singola_ripetizione_secondi", dove, minimo = 1),
                )
                else -> throw ErroreCircuito(
                    "$dove: \"tipo\" deve essere \"a_tempo\" o \"a_ripetizione\" (trovato \"$tipo\")"
                )
            }
        }
        return Circuito(giri, pausa, esercizi)
    }

    private fun intero(o: JSONObject, campo: String, dove: String, minimo: Int): Int {
        if (!o.has(campo)) throw ErroreCircuito("$dove: manca \"$campo\"")
        val valore = o.opt(campo)
        val n = when (valore) {
            is Int -> valore
            is Long -> valore.toInt()
            is Double -> if (valore % 1.0 == 0.0) valore.toInt() else null
            is String -> valore.trim().toIntOrNull()
            else -> null
        } ?: throw ErroreCircuito("$dove: \"$campo\" deve essere un numero intero (trovato $valore)")
        if (n < minimo) throw ErroreCircuito("$dove: \"$campo\" deve essere almeno $minimo (trovato $n)")
        return n
    }

    /** Trasforma "at character 345" del parser in "alla riga X". */
    private fun posizione(e: JSONException, testo: String): String {
        val msg = e.message ?: ""
        val riga = Regex("line (\\d+)").find(msg)?.groupValues?.get(1)?.toInt()
            ?: Regex("character (\\d+)").find(msg)?.groupValues?.get(1)?.toInt()?.let { car ->
                testo.substring(0, car.coerceIn(0, testo.length)).count { it == '\n' } + 1
            }
            ?: return "(controlla virgole, virgolette e parentesi graffe o quadre)"
        return "vicino alla riga $riga (controlla virgole, virgolette e parentesi graffe o quadre)"
    }
}
