package it.stebar.fisiocircuito

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * Esegue il piano secondo per secondo. Il tempo è agganciato all'orologio del telefono,
 * quindi non accumula ritardi. Tutto avviene sul thread principale.
 */
class Motore(private val passi: List<Passo>, private val uscita: Uscita) {

    interface Uscita {
        fun mostra(passo: Passo, secondi: Int)
        fun parla(testo: String)
        fun finito()
    }

    private val handler = Handler(Looper.getMainLooper())
    private val tick = Runnable { avanza() }
    private var indice = 0
    private var t = 0
    private var prossimoTick = 0L
    private var residuoMs = 1000L

    var attivo = false
        private set
    var inPausa = false
        private set

    fun avvia() {
        attivo = true
        inPausa = false
        entra(0)
    }

    private fun entra(i: Int) {
        handler.removeCallbacks(tick)
        indice = i
        val p = passi[i]
        t = p.secondi
        uscita.mostra(p, t)
        p.annunci[t]?.let(uscita::parla)
        if (p.fase == Fase.FINE || t <= 0) {
            attivo = false
            uscita.finito()
            return
        }
        prossimoTick = SystemClock.uptimeMillis() + 1000
        handler.postAtTime(tick, prossimoTick)
    }

    private fun avanza() {
        t--
        if (t <= 0) {
            if (indice + 1 < passi.size) entra(indice + 1) else ferma()
            return
        }
        val p = passi[indice]
        uscita.mostra(p, t)
        p.annunci[t]?.let(uscita::parla)
        prossimoTick += 1000
        // Se il telefono è rimasto indietro (raro), non recupera di colpo: riparte da adesso.
        val ora = SystemClock.uptimeMillis()
        if (prossimoTick < ora) prossimoTick = ora
        handler.postAtTime(tick, prossimoTick)
    }

    fun pausa() {
        if (!attivo || inPausa) return
        inPausa = true
        residuoMs = (prossimoTick - SystemClock.uptimeMillis()).coerceIn(0, 1000)
        handler.removeCallbacks(tick)
    }

    fun riprendi() {
        if (!attivo || !inPausa) return
        inPausa = false
        prossimoTick = SystemClock.uptimeMillis() + residuoMs
        handler.postAtTime(tick, prossimoTick)
    }

    /** Passa all'inizio del blocco successivo (prossimo esercizio, pausa o fine). */
    fun salta() {
        if (!attivo) return
        inPausa = false
        val j = (indice + 1 until passi.size).firstOrNull { passi[it].inizioBlocco } ?: (passi.size - 1)
        entra(j)
    }

    /**
     * Torna all'inizio del blocco in corso; se il blocco è appena cominciato
     * (meno di 3 secondi), torna all'inizio di quello prima.
     */
    fun indietro() {
        if (!attivo) return
        inPausa = false
        val inizio = (indice downTo 0).first { passi[it].inizioBlocco }
        val appenaIniziato = indice == inizio && passi[indice].secondi - t < 3
        val j = if (appenaIniziato && inizio > 0) (inizio - 1 downTo 0).first { passi[it].inizioBlocco } else inizio
        entra(j)
    }

    /** Secondi che mancano alla fine dell'allenamento. */
    fun secondiRimanenti(): Int = t + passi.drop(indice + 1).sumOf { it.secondi }

    fun ferma() {
        handler.removeCallbacks(tick)
        attivo = false
        inPausa = false
    }

    fun passoCorrente(): Passo? = passi.getOrNull(indice)
    fun secondiCorrenti() = t
}
