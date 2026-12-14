package it.stebar.fisiocircuito

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class EsitoCaricamento(
    val circuito: Circuito,
    /** Cosa mostrare in alto. */
    val messaggio: String,
    /** true se c'è qualcosa che Stefano deve sistemare. */
    val avviso: Boolean,
)

/**
 * Prende circuito.json dal link Dropbox; tiene una copia dell'ultima versione buona
 * e, se manca tutto, usa il circuito incluso nell'app.
 */
object Configurazione {

    /** Link di condivisione Dropbox di Sviluppo/Workouts/circuito.json (vuoto = non ancora impostato). */
    const val LINK_DROPBOX =
        "https://www.dropbox.com/scl/fi/8l4jgl1dkk1p6yzwdvhgq/circuito.json?rlkey=o60wrbhj8bq647ph027hxccda&st=f14hvm0e&dl=0"

    private const val COPIA = "circuito_buono.json"

    fun carica(context: Context): EsitoCaricamento {
        val copia = File(context.filesDir, COPIA)

        if (LINK_DROPBOX.isBlank()) {
            return ripiego(context, copia, "Link Dropbox non ancora impostato")
        }

        val testo = try {
            scarica(linkDiretto(LINK_DROPBOX))
        } catch (e: Exception) {
            return ripiego(context, copia, "Dropbox non raggiungibile")
        }

        if (testo.trimStart().startsWith("<")) {
            return ripiego(context, copia, "Il link Dropbox non dà il file (controlla che sia condiviso con chiunque abbia il link)", avviso = true)
        }

        return try {
            val c = LettoreCircuito.leggi(testo)
            copia.writeText(testo)
            EsitoCaricamento(c, "Circuito aggiornato da Dropbox", avviso = false)
        } catch (e: ErroreCircuito) {
            ripiego(context, copia, "Errore in circuito.json: ${e.message}", avviso = true)
        }
    }

    private fun ripiego(context: Context, copia: File, motivo: String, avviso: Boolean = false): EsitoCaricamento {
        if (copia.exists()) {
            try {
                val c = LettoreCircuito.leggi(copia.readText())
                val data = SimpleDateFormat("d/M/yyyy HH:mm", Locale.ITALY).format(Date(copia.lastModified()))
                return EsitoCaricamento(c, "$motivo.\nUso l'ultima versione buona ($data).", avviso)
            } catch (_: Exception) {
                // copia rovinata: si passa al circuito incluso nell'app
            }
        }
        val testo = context.assets.open("circuito.json").bufferedReader().use { it.readText() }
        return EsitoCaricamento(LettoreCircuito.leggi(testo), "$motivo.\nUso il circuito incluso nell'app.", avviso)
    }

    /** I link Dropbox finiscono con dl=0 (pagina web): dl=1 dà il file vero e proprio. */
    private fun linkDiretto(link: String): String = when {
        link.contains("dl=0") -> link.replace("dl=0", "dl=1")
        link.contains("dl=1") -> link
        link.contains("?") -> "$link&dl=1"
        else -> "$link?dl=1"
    }

    private fun scarica(indirizzo: String): String {
        val conn = URL(indirizzo).openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("Cache-Control", "no-cache")
        try {
            if (conn.responseCode != 200) throw Exception("HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
