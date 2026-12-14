package it.stebar.fisiocircuito

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

/**
 * Voce italiana di Android. Le frasi si mettono in fila (non si tagliano a vicenda);
 * mentre parla, l'eventuale musica di altre app si abbassa.
 */
class Voce(context: Context, private val esito: (String?) -> Unit) : TextToSpeech.OnInitListener {

    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributi = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributi)
        .build()
    /** Frasi in attesa o in corso: si tiene l'elenco, così una frase interrotta non confonde il conto. */
    private val inCoda = Collections.synchronizedSet(mutableSetOf<String>())
    private val contatore = AtomicInteger(0)

    /** Avvisato (su un thread qualsiasi) quando l'app comincia o smette di parlare. */
    @Volatile var parlando: ((Boolean) -> Unit)? = null
    private var pronta = false
    private val tts = TextToSpeech(context.applicationContext, this)

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            esito("Sintesi vocale non disponibile sul telefono")
            return
        }
        tts.setAudioAttributes(attributi)
        val r = tts.setLanguage(Locale.ITALY)
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            esito("Voce italiana non installata: Impostazioni > Sistema > Lingue > Sintesi vocale")
            return
        }
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) = fineFrase(utteranceId)
            @Deprecated("Richiesto dalla classe base")
            override fun onError(utteranceId: String?) = fineFrase(utteranceId)
            override fun onStop(utteranceId: String?, interrupted: Boolean) = fineFrase(utteranceId)
        })
        pronta = true
        esito(null)
    }

    fun parla(testo: String) {
        if (!pronta || testo.isBlank()) return
        val id = "f" + contatore.incrementAndGet()
        val primo = synchronized(inCoda) { inCoda.isEmpty().also { inCoda.add(id) } }
        if (primo) {
            audio.requestAudioFocus(focus)
            parlando?.invoke(true)
        }
        tts.speak(testo, TextToSpeech.QUEUE_ADD, null, id)
    }

    /** Svuota la coda e parla subito (per "pausa" e "riprendo"). */
    fun parlaSubito(testo: String) {
        if (!pronta) return
        svuota()
        parla(testo)
    }

    fun zitta() {
        if (!pronta) return
        svuota()
    }

    private fun svuota() {
        tts.stop()
        val cerano = synchronized(inCoda) { inCoda.isNotEmpty().also { inCoda.clear() } }
        if (cerano) {
            audio.abandonAudioFocusRequest(focus)
            parlando?.invoke(false)
        }
    }

    private fun fineFrase(id: String?) {
        val finito = synchronized(inCoda) { inCoda.remove(id) && inCoda.isEmpty() }
        if (finito) {
            audio.abandonAudioFocusRequest(focus)
            parlando?.invoke(false)
        }
    }

    fun chiudi() {
        tts.stop()
        tts.shutdown()
        audio.abandonAudioFocusRequest(focus)
    }
}
