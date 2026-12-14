package it.stebar.fisiocircuito

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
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
    private val inCoda = AtomicInteger(0)
    private val contatore = AtomicInteger(0)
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
            override fun onDone(utteranceId: String?) = fineFrase()
            @Deprecated("Richiesto dalla classe base")
            override fun onError(utteranceId: String?) = fineFrase()
            override fun onStop(utteranceId: String?, interrupted: Boolean) = fineFrase()
        })
        pronta = true
        esito(null)
    }

    fun parla(testo: String) {
        if (!pronta || testo.isBlank()) return
        if (inCoda.getAndIncrement() == 0) audio.requestAudioFocus(focus)
        tts.speak(testo, TextToSpeech.QUEUE_ADD, null, "f" + contatore.incrementAndGet())
    }

    /** Svuota la coda e parla subito (per "pausa" e "riprendo"). */
    fun parlaSubito(testo: String) {
        if (!pronta) return
        tts.stop()
        inCoda.set(0)
        parla(testo)
    }

    fun zitta() {
        if (!pronta) return
        tts.stop()
        inCoda.set(0)
        audio.abandonAudioFocusRequest(focus)
    }

    private fun fineFrase() {
        if (inCoda.decrementAndGet() <= 0) {
            inCoda.set(0)
            audio.abandonAudioFocusRequest(focus)
        }
    }

    fun chiudi() {
        tts.stop()
        tts.shutdown()
        audio.abandonAudioFocusRequest(focus)
    }
}
