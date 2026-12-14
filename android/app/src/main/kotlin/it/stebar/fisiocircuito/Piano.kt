package it.stebar.fisiocircuito

enum class Fase { PREPARAZIONE, ESECUZIONE, PAUSA, FINE }

/**
 * Un tratto dell'allenamento con il suo conto alla rovescia.
 * Il timer mostra secondi, secondi-1, ... 1; [annunci] dice cosa pronunciare
 * quando il timer mostra un certo numero (la chiave secondi = inizio del tratto).
 */
data class Passo(
    val fase: Fase,
    val secondi: Int,
    val stato: String,
    val titolo: String,
    val dettaglio: String,
    val prossimo: String,
    val annunci: Map<Int, String>,
    /** true se da qui comincia un blocco: il tasto "Salta" porta al prossimo blocco. */
    val inizioBlocco: Boolean,
)

object Piano {

    private const val PREPARAZIONE_INIZIALE = 10

    fun costruisci(c: Circuito): List<Passo> {
        val passi = mutableListOf<Passo>()
        // Testo da dire all'inizio del prossimo passo (serve se un tratto dura 0 secondi).
        var inSospeso = ""

        fun aggiungi(p: Passo) {
            if (p.secondi <= 0) {
                inSospeso = unisci(inSospeso, p.annunci[p.secondi] ?: p.annunci.values.firstOrNull() ?: "")
                return
            }
            val annunci = p.annunci.toMutableMap()
            if (inSospeso.isNotEmpty()) {
                annunci[p.secondi] = unisci(inSospeso, annunci[p.secondi] ?: "")
                inSospeso = ""
            }
            passi += p.copy(annunci = annunci)
        }

        val n = c.esercizi.size

        aggiungi(
            Passo(
                Fase.PREPARAZIONE, PREPARAZIONE_INIZIALE,
                stato = statoGiri(c.giri),
                titolo = "Prepararsi…",
                dettaglio = "",
                prossimo = "Primo: ${c.esercizi[0].nome}",
                annunci = conto(PREPARAZIONE_INIZIALE, "Allenamento in partenza."),
                inizioBlocco = true,
            )
        )

        for (rimasti in c.giri downTo 1) {
            val stato = statoGiri(rimasti)
            for (i in 0 until n) {
                val es = c.esercizi[i]
                val prox = if (i + 1 < n) "Prossimo: ${c.esercizi[i + 1].nome}"
                else if (rimasti > 1) "Poi: pausa tra i giri" else "Poi: fine allenamento"

                val misura = if (es.tipo == Tipo.A_TEMPO) "${es.durata} secondi"
                else "${es.ripetizioni} ripetizioni"
                val introGiro = if (i == 0) (if (rimasti == 1) "Ultimo giro. " else "Giri da fare: $rimasti. ") else ""

                // Fase 1: posizionamento
                aggiungi(
                    Passo(
                        Fase.PREPARAZIONE, es.posizionamento,
                        stato = stato,
                        titolo = "Preparati:\n${es.nome}",
                        dettaglio = misura,
                        prossimo = prox,
                        annunci = conto(es.posizionamento, "${introGiro}Prossimo esercizio: ${es.nome}. $misura. Prepararsi."),
                        inizioBlocco = true,
                    )
                )

                // Fase 2: esecuzione
                if (es.tipo == Tipo.A_TEMPO) {
                    val d = es.durata
                    val annunci = mutableMapOf<Int, String>()
                    for (t in d - 1 downTo 11) if (t % 10 == 0) annunci[t] = "$t"
                    if (d > 10) annunci[10] = "Dieci secondi"
                    for (t in 3 downTo 1) if (t < d) annunci[t] = "$t"
                    annunci[d] = "Via."
                    aggiungi(
                        Passo(
                            Fase.ESECUZIONE, d, stato, es.nome, "", prox, annunci,
                            inizioBlocco = es.posizionamento <= 0,
                        )
                    )
                } else {
                    for (r in es.ripetizioni downTo 1) {
                        val inizio = if (r == es.ripetizioni) "Via! $r" else "$r"
                        aggiungi(
                            Passo(
                                Fase.ESECUZIONE, es.tempoRipetizione, stato, es.nome,
                                dettaglio = if (r == 1) "Ultima ripetizione" else "Ripetizioni da fare: $r",
                                prossimo = prox,
                                annunci = mapOf(es.tempoRipetizione to inizio),
                                inizioBlocco = r == es.ripetizioni && es.posizionamento <= 0,
                            )
                        )
                    }
                }
            }

            // Fase 3: pausa tra i giri, oppure fine
            if (rimasti > 1) {
                val p = c.pausaTraGiri
                val annunci = conto(p, "Giro completato. Pausa di $p secondi.").toMutableMap()
                if (p > 10) annunci[10] = "Dieci secondi all'inizio del prossimo giro"
                aggiungi(
                    Passo(
                        Fase.PAUSA, p,
                        stato = "Giri da fare: ${rimasti - 1}",
                        titolo = "Pausa tra i giri",
                        dettaglio = "",
                        prossimo = "Prossimo: ${c.esercizi[0].nome}",
                        annunci = annunci,
                        inizioBlocco = true,
                    )
                )
            }
        }

        // La fine non ha conto alla rovescia: secondi = 0, ma va tenuta sempre.
        val testoFine = unisci(inSospeso, "Ultimo giro completato. Allenamento completato. Ottimo lavoro.")
        passi += Passo(
            Fase.FINE, 0,
            stato = "Allenamento completato",
            titolo = "FINE",
            dettaglio = "",
            prossimo = "Ottimo lavoro!",
            annunci = mapOf(0 to testoFine),
            inizioBlocco = true,
        )
        return passi
    }

    fun statoGiri(rimasti: Int) = if (rimasti == 1) "Ultimo giro" else "Giri da fare: $rimasti"

    /** Annuncio iniziale + 3, 2, 1 finali (solo i numeri che stanno nel tratto). */
    private fun conto(secondi: Int, inizio: String): Map<Int, String> {
        val m = mutableMapOf<Int, String>()
        for (t in 3 downTo 1) if (t < secondi) m[t] = "$t"
        m[secondi] = if (secondi in 1..3) unisci(inizio, "$secondi") else inizio
        return m
    }

    private fun unisci(a: String, b: String) = listOf(a, b).filter { it.isNotBlank() }.joinToString(" ")
}
