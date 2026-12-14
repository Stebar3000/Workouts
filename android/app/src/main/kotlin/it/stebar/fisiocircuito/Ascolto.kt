package it.stebar.fisiocircuito

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

enum class Comando { PAUSA, RIPRENDI, AVANTI, INDIETRO, RIPETI, QUANTO_MANCA, STOP, SI, NO }

/**
 * Comandi a voce senza internet (riconoscitore Vosk sul telefono).
 * Ascolta solo un elenco fisso di parole; tutto il resto viene ignorato.
 * Il modello italiano (circa 50 MB) si scarica una volta sola da GitHub.
 */
class Ascolto(private val context: Context) {

    companion object {
        private const val URL_MODELLO =
            "https://github.com/Stebar3000/Workouts/releases/download/modello-voce-it/vosk-model-small-it.zip"

        val FRASI = linkedMapOf(
            "pausa" to Comando.PAUSA, "aspetta" to Comando.PAUSA,
            "riprendi" to Comando.RIPRENDI, "continua" to Comando.RIPRENDI, "vai" to Comando.RIPRENDI,
            "avanti" to Comando.AVANTI, "salta" to Comando.AVANTI,
            "indietro" to Comando.INDIETRO,
            "ripeti" to Comando.RIPETI,
            "quanto manca" to Comando.QUANTO_MANCA,
            "stop" to Comando.STOP, "basta" to Comando.STOP,
            "sì" to Comando.SI, "si" to Comando.SI, "no" to Comando.NO,
        )
    }

    private val principale = Handler(Looper.getMainLooper())
    private val cartella = File(context.filesDir, "voce")
    private val segnoCompleto = File(cartella, "completo")
    private var modello: Model? = null
    private var servizio: SpeechService? = null
    private var riconoscitore: Recognizer? = null

    @Volatile var pronto = false
        private set

    /** Da chiamare fuori dal thread principale. [stato] riceve messaggi da mostrare (null = tutto a posto). */
    fun prepara(stato: (String?) -> Unit) {
        if (pronto) { stato(null); return }
        try {
            if (!segnoCompleto.exists()) {
                stato("Scarico i comandi vocali (circa 50 MB, una volta sola)…")
                scaricaModello { mb -> stato("Scarico i comandi vocali: $mb MB…") }
            }
            val dir = trovaModello() ?: throw Exception("modello vocale incompleto")
            modello = Model(dir.absolutePath)
            pronto = true
            stato(null)
        } catch (e: Throwable) {
            stato("Comandi vocali non disponibili: ${e.message}")
        }
    }

    private fun scaricaModello(avanzamento: (Int) -> Unit) {
        cartella.deleteRecursively()
        cartella.mkdirs()
        val conn = URL(URL_MODELLO).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 30000
        conn.instanceFollowRedirects = true
        try {
            if (conn.responseCode != 200) throw Exception("download non riuscito (HTTP ${conn.responseCode})")
            val base = cartella.canonicalPath + File.separator
            var letti = 0L
            var ultimoMb = -1
            val conta = object : java.io.FilterInputStream(conn.inputStream) {
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    val n = super.read(b, off, len)
                    if (n > 0) {
                        letti += n
                        val mb = (letti / 1_000_000).toInt()
                        if (mb >= ultimoMb + 5) { ultimoMb = mb; avanzamento(mb) }
                    }
                    return n
                }
            }
            ZipInputStream(conta.buffered()).use { zip ->
                while (true) {
                    val voce = zip.nextEntry ?: break
                    val dest = File(cartella, voce.name)
                    if (!dest.canonicalPath.startsWith(base)) throw Exception("archivio non valido")
                    if (voce.isDirectory) dest.mkdirs()
                    else {
                        dest.parentFile?.mkdirs()
                        dest.outputStream().use { zip.copyTo(it) }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        if (trovaModello() == null) throw Exception("modello vocale incompleto")
        segnoCompleto.writeText("ok")
    }

    /** La cartella del modello è quella che contiene "am" e "conf". */
    private fun trovaModello(): File? =
        cartella.walkTopDown().maxDepth(2)
            .firstOrNull { it.isDirectory && File(it, "am").isDirectory && File(it, "conf").isDirectory }

    /** Comincia ad ascoltare; i comandi arrivano sul thread principale. */
    fun avvia(suComando: (Comando) -> Unit): Boolean {
        val m = modello ?: return false
        if (servizio != null) return true
        return try {
            val grammatica = (FRASI.keys + "[unk]").joinToString(",", "[", "]") { "\"$it\"" }
            val r = Recognizer(m, 16000f, grammatica)
            val s = SpeechService(r, 16000f)
            s.startListening(object : RecognitionListener {
                override fun onPartialResult(hypothesis: String?) {}
                override fun onResult(hypothesis: String?) = interpreta(hypothesis, suComando)
                override fun onFinalResult(hypothesis: String?) = interpreta(hypothesis, suComando)
                override fun onError(exception: Exception?) {}
                override fun onTimeout() {}
            })
            riconoscitore = r
            servizio = s
            true
        } catch (e: Throwable) {
            false
        }
    }

    private fun interpreta(json: String?, suComando: (Comando) -> Unit) {
        val testo = try { JSONObject(json ?: return).optString("text").trim() } catch (_: Exception) { return }
        val comando = FRASI[testo] ?: return
        principale.post { suComando(comando) }
    }

    /** Mentre l'app parla il microfono non ascolta, per non sentire sé stessa. */
    fun sospendi(si: Boolean) {
        servizio?.setPause(si)
    }

    fun ferma() {
        servizio?.let {
            it.stop()
            it.shutdown()
        }
        servizio = null
        riconoscitore?.close()
        riconoscitore = null
    }
}
