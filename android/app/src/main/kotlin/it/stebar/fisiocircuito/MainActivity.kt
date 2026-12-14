package it.stebar.fisiocircuito

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

class MainActivity : Activity() {

    private val giallo = Color.parseColor("#FFD600")
    private val verde = Color.parseColor("#00E676")
    private val rosso = Color.parseColor("#FF1744")
    private val blu = Color.parseColor("#2979FF")
    private val grigio = Color.parseColor("#9E9E9E")

    private lateinit var tvSetup: TextView
    private lateinit var tvStato: TextView
    private lateinit var tvEsercizio: TextView
    private lateinit var tvTimer: TextView
    private lateinit var tvDettaglio: TextView
    private lateinit var tvProssimo: TextView
    private lateinit var tvPausa: TextView
    private lateinit var btnInizia: Button
    private lateinit var rigaComandi: LinearLayout
    private lateinit var btnPausa: Button
    private lateinit var tvVoce: TextView

    private lateinit var voce: Voce
    private lateinit var ascolto: Ascolto
    private var statoVoce: String? = "Preparo i comandi vocali…"
    private var dialogStop: AlertDialog? = null
    private val principale = Handler(Looper.getMainLooper())
    private val riattivaAscolto = Runnable { ascolto.sospendi(false) }
    private var circuito: Circuito? = null
    private var motore: Motore? = null
    private var avvisoVoce: String? = null
    private var ultimoEsito: EsitoCaricamento? = null

    private var versioneRimandata = 0
    private var aggiornamentoInAttesa: NuovaVersione? = null
    private var controlloInCorso = false

    private val indietro = OnBackInvokedCallback { chiediStop() }
    private var indietroAttivo = false

    // ---------------------------------------------------------------- ciclo di vita

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(costruisciSchermata())
        window.insetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        voce = Voce(this) { problema ->
            runOnUiThread {
                avvisoVoce = problema
                ultimoEsito?.let(::mostraPronto)
            }
        }
        ascolto = Ascolto(this)
        voce.parlando = { parla ->
            principale.post {
                principale.removeCallbacks(riattivaAscolto)
                if (parla) ascolto.sospendi(true) else principale.postDelayed(riattivaAscolto, 500)
            }
        }
        if (!microfonoConsentito()) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        Thread {
            ascolto.prepara { msg ->
                runOnUiThread {
                    statoVoce = msg
                    if (motore?.attivo != true) ultimoEsito?.let(::mostraPronto)
                }
            }
        }.start()
        mostraAttesa()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (motore?.attivo != true) ultimoEsito?.let(::mostraPronto)
    }

    private fun microfonoConsentito() =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    override fun onStart() {
        super.onStart()
        if (motore?.attivo == true) avviaAscolto()
    }

    override fun onResume() {
        super.onResume()
        if (motore?.attivo != true) {
            caricaCircuito()
            aggiornamentoInAttesa?.let { n ->
                if (Aggiornamento.permessoConcesso(this)) {
                    aggiornamentoInAttesa = null
                    scaricaEInstalla(n)
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Se il telefono si blocca o si esce dall'app, l'allenamento si ferma in pausa.
        val m = motore
        if (m != null && m.attivo && !m.inPausa) cambiaPausa()
        ascolto.ferma()
    }

    override fun onDestroy() {
        motore?.ferma()
        ascolto.ferma()
        voce.chiudi()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- tasto volume giù

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && motore?.attivo == true) {
            if (event.repeatCount == 0) cambiaPausa()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && motore?.attivo == true) return true
        return super.onKeyUp(keyCode, event)
    }

    // ---------------------------------------------------------------- circuito

    private fun caricaCircuito() {
        Thread {
            val esito = Configurazione.carica(this)
            runOnUiThread {
                if (motore?.attivo != true) {
                    mostraPronto(esito)
                    controllaAggiornamento()
                }
            }
        }.start()
    }

    private fun mostraAttesa() {
        tvSetup.text = "Carico il circuito…"
        tvSetup.setTextColor(verde)
        btnInizia.visibility = View.GONE
        rigaComandi.visibility = View.GONE
    }

    private fun mostraPronto(esito: EsitoCaricamento) {
        ultimoEsito = esito
        val c = esito.circuito
        circuito = c
        val righe = mutableListOf("v${BuildConfig.VERSION_NAME} · ${esito.messaggio}")
        avvisoVoce?.let { righe += it }
        val problemaComandi = when {
            !microfonoConsentito() -> "Microfono non consentito: comandi vocali spenti"
            else -> statoVoce
        }
        righe += problemaComandi ?: "Comandi vocali pronti"
        tvSetup.text = righe.joinToString("\n")
        tvSetup.setTextColor(if (esito.avviso || avvisoVoce != null || (problemaComandi != null && statoVoce?.startsWith("Scarico") != true && statoVoce?.startsWith("Preparo") != true)) giallo else verde)
        tvSetup.visibility = View.VISIBLE

        tvStato.text = Piano.statoGiri(c.giri).uppercase()
        tvStato.setTextColor(blu)
        tvEsercizio.text = "Pronto"
        tvTimer.text = "00"
        tvTimer.setTextColor(Color.WHITE)
        val minuti = (c.durataTotale() + 30) / 60
        tvDettaglio.text = "${c.esercizi.size} esercizi · circa $minuti minuti"
        tvProssimo.text = "Primo: ${c.esercizi[0].nome}"
        tvPausa.visibility = View.GONE
        btnInizia.visibility = View.VISIBLE
        rigaComandi.visibility = View.GONE
    }

    // ---------------------------------------------------------------- allenamento

    private val uscita = object : Motore.Uscita {
        override fun mostra(passo: Passo, secondi: Int) {
            tvStato.text = passo.stato.uppercase()
            tvEsercizio.text = passo.titolo
            tvTimer.text = if (passo.fase == Fase.FINE) "00" else secondi.toString()
            tvTimer.setTextColor(
                when (passo.fase) {
                    Fase.PREPARAZIONE -> giallo
                    Fase.ESECUZIONE -> verde
                    Fase.PAUSA -> rosso
                    Fase.FINE -> Color.WHITE
                }
            )
            tvDettaglio.text = passo.dettaglio
            tvProssimo.text = passo.prossimo
        }

        override fun parla(testo: String) = voce.parla(testo)

        override fun finito() {
            rigaComandi.visibility = View.GONE
            tvPausa.visibility = View.GONE
            btnInizia.text = "RICOMINCIA"
            btnInizia.visibility = View.VISIBLE
            tvSetup.visibility = View.VISIBLE
            disattivaIndietro()
            fermaAscolto()
            caricaCircuitoSilenzioso()
        }
    }

    /** Dopo la fine ricarica il circuito senza cancellare la schermata "FINE". */
    private fun caricaCircuitoSilenzioso() {
        Thread {
            val esito = Configurazione.carica(this)
            runOnUiThread {
                if (motore?.attivo != true) {
                    ultimoEsito = esito
                    circuito = esito.circuito
                }
            }
        }.start()
    }

    private fun inizia() {
        val c = circuito ?: return
        voce.zitta()
        val m = Motore(Piano.costruisci(c), uscita)
        motore = m
        btnInizia.visibility = View.GONE
        tvSetup.visibility = View.GONE
        tvPausa.visibility = View.GONE
        btnPausa.text = "PAUSA"
        rigaComandi.visibility = View.VISIBLE
        attivaIndietro()
        m.avvia()
        avviaAscolto()
    }

    private fun cambiaPausa() {
        val m = motore ?: return
        if (!m.attivo) return
        if (m.inPausa) {
            m.riprendi()
            voce.parlaSubito("Riprendo")
            tvPausa.visibility = View.GONE
            btnPausa.text = "PAUSA"
        } else {
            m.pausa()
            voce.parlaSubito("Pausa")
            tvPausa.visibility = View.VISIBLE
            btnPausa.text = "RIPRESA"
        }
    }

    private fun salta() {
        val m = motore ?: return
        voce.zitta()
        tvPausa.visibility = View.GONE
        btnPausa.text = "PAUSA"
        m.salta()
    }

    private fun chiediStop() {
        val m = motore ?: return
        if (!m.attivo || dialogStop != null) return
        val eraInPausa = m.inPausa
        if (!eraInPausa) cambiaPausa()
        voce.parla("Vuoi interrompere l'allenamento? Rispondi sì oppure no.")
        dialogStop = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Interrompere l'allenamento?")
            .setMessage("Puoi rispondere anche a voce: sì oppure no.")
            .setPositiveButton("Interrompi") { _, _ -> interrompi() }
            .setNegativeButton("Continua") { _, _ -> if (!eraInPausa) cambiaPausa() }
            .setOnCancelListener { if (!eraInPausa) cambiaPausa() }
            .setOnDismissListener { dialogStop = null }
            .show()
    }

    private fun interrompi() {
        val m = motore ?: return
        m.ferma()
        voce.zitta()
        fermaAscolto()
        disattivaIndietro()
        btnInizia.text = "INIZIA"
        mostraAttesa()
        caricaCircuito()
    }

    private fun tornaIndietro() {
        val m = motore ?: return
        voce.zitta()
        tvPausa.visibility = View.GONE
        btnPausa.text = "PAUSA"
        m.indietro()
    }

    // ---------------------------------------------------------------- comandi a voce

    private fun avviaAscolto() {
        if (!microfonoConsentito() || !ascolto.pronto) return
        if (ascolto.avvia(::suComando)) tvVoce.visibility = View.VISIBLE
    }

    private fun fermaAscolto() {
        ascolto.ferma()
        tvVoce.visibility = View.GONE
    }

    private fun suComando(c: Comando) {
        val m = motore ?: return
        if (!m.attivo) return
        dialogStop?.let { d ->
            when (c) {
                Comando.SI, Comando.STOP -> d.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
                Comando.NO, Comando.RIPRENDI -> d.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
                else -> {}
            }
            return
        }
        when (c) {
            Comando.PAUSA -> if (!m.inPausa) cambiaPausa()
            Comando.RIPRENDI -> if (m.inPausa) cambiaPausa()
            Comando.AVANTI -> salta()
            Comando.INDIETRO -> tornaIndietro()
            Comando.RIPETI -> voce.parlaSubito(descrizione(m))
            Comando.QUANTO_MANCA -> voce.parlaSubito(quantoManca(m))
            Comando.STOP -> chiediStop()
            Comando.SI, Comando.NO -> {}
        }
    }

    private fun situazione(p: Passo, t: Int) =
        if (p.fase == Fase.ESECUZIONE && p.dettaglio.isNotEmpty()) "${p.dettaglio}."
        else "Mancano $t secondi."

    private fun descrizione(m: Motore): String {
        val p = m.passoCorrente() ?: return ""
        return listOf("${p.stato}.", "${p.titolo.replace("\n", " ")}.", situazione(p, m.secondiCorrenti()), "${p.prossimo}.")
            .joinToString(" ")
    }

    private fun quantoManca(m: Motore): String {
        val p = m.passoCorrente() ?: return ""
        val s = m.secondiRimanenti()
        val fine = when {
            s < 60 -> "$s secondi"
            (s + 30) / 60 == 1 -> "un minuto"
            else -> "${(s + 30) / 60} minuti"
        }
        return "${situazione(p, m.secondiCorrenti())} Alla fine dell'allenamento: $fine."
    }

    private fun attivaIndietro() {
        if (indietroAttivo) return
        onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, indietro)
        indietroAttivo = true
    }

    private fun disattivaIndietro() {
        if (!indietroAttivo) return
        onBackInvokedDispatcher.unregisterOnBackInvokedCallback(indietro)
        indietroAttivo = false
    }

    // ---------------------------------------------------------------- aggiornamenti

    private fun controllaAggiornamento() {
        if (controlloInCorso) return
        controlloInCorso = true
        Thread {
            val nuova = Aggiornamento.controlla()
            runOnUiThread {
                controlloInCorso = false
                if (nuova != null && nuova.codice != versioneRimandata && motore?.attivo != true && !isFinishing) {
                    offriAggiornamento(nuova)
                }
            }
        }.start()
    }

    private fun offriAggiornamento(n: NuovaVersione) {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Nuova versione disponibile")
            .setMessage("È pronta la versione ${n.versione} (questa è la ${BuildConfig.VERSION_NAME}).\nInstallarla adesso?")
            .setPositiveButton("Installa") { _, _ ->
                if (Aggiornamento.permessoConcesso(this)) {
                    scaricaEInstalla(n)
                } else {
                    aggiornamentoInAttesa = n
                    AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Serve un permesso, una volta sola")
                        .setMessage(
                            "Si apre una schermata di Android: attiva l'interruttore " +
                                "\"Consenti da questa fonte\", poi premi la freccia indietro."
                        )
                        .setPositiveButton("Apri") { _, _ -> Aggiornamento.apriPermesso(this) }
                        .setNegativeButton("Annulla") { _, _ -> aggiornamentoInAttesa = null }
                        .show()
                }
            }
            .setNegativeButton("Più tardi") { _, _ -> versioneRimandata = n.codice }
            .show()
    }

    private fun scaricaEInstalla(n: NuovaVersione) {
        tvSetup.text = "Scarico la versione ${n.versione}…"
        tvSetup.setTextColor(giallo)
        Thread {
            Aggiornamento.installa(this, n) { msg ->
                runOnUiThread {
                    tvSetup.text = msg
                    tvSetup.setTextColor(rosso)
                }
            }
        }.start()
    }

    // ---------------------------------------------------------------- schermata

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun testo(sp: Float, colore: Int, grassetto: Boolean = false) = TextView(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(colore)
        gravity = Gravity.CENTER
        if (grassetto) typeface = Typeface.DEFAULT_BOLD
    }

    private fun pulsante(scritta: String, sfondo: Int, colore: Int, sp: Float) = Button(this).apply {
        text = scritta
        isAllCaps = false
        maxLines = 1
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        // Se la scritta non entra, rimpicciolisce invece di andare a capo.
        setAutoSizeTextTypeUniformWithConfiguration(12, sp.toInt(), 1, TypedValue.COMPLEX_UNIT_SP)
        setTextColor(colore)
        typeface = Typeface.DEFAULT_BOLD
        stateListAnimator = null
        background = GradientDrawable().apply {
            setColor(sfondo)
            cornerRadius = dp(20).toFloat()
        }
    }

    private fun costruisciSchermata(): View {
        val radice = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val margine = dp(20)
        radice.setOnApplyWindowInsetsListener { v, insets ->
            val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            v.setPadding(margine + b.left, margine + b.top, margine + b.right, margine + b.bottom)
            insets
        }

        tvSetup = testo(15f, verde).apply { setOnClickListener { if (motore?.attivo != true) caricaCircuito() } }
        tvStato = testo(28f, blu, grassetto = true)
        tvEsercizio = testo(40f, Color.WHITE, grassetto = true).apply {
            setAutoSizeTextTypeUniformWithConfiguration(20, 44, 1, TypedValue.COMPLEX_UNIT_SP)
        }
        tvTimer = testo(160f, Color.WHITE, grassetto = true).apply {
            fontFeatureSettings = "tnum"
            maxLines = 1
            setAutoSizeTextTypeUniformWithConfiguration(60, 180, 2, TypedValue.COMPLEX_UNIT_SP)
        }
        tvDettaglio = testo(24f, Color.parseColor("#DDDDDD"))
        tvProssimo = testo(22f, grigio)
        tvPausa = testo(26f, giallo, grassetto = true).apply {
            text = "IN PAUSA\nvolume giù per riprendere"
            visibility = View.GONE
        }

        tvVoce = testo(14f, grigio).apply {
            text = "Comandi a voce: pausa · riprendi · avanti · indietro · ripeti · quanto manca · stop"
            visibility = View.GONE
        }

        btnInizia = pulsante("INIZIA", verde, Color.BLACK, 34f).apply { setOnClickListener { inizia() } }
        btnPausa = pulsante("PAUSA", giallo, Color.BLACK, 22f).apply { setOnClickListener { cambiaPausa() } }
        val btnSalta = pulsante("SALTA", Color.parseColor("#424242"), Color.WHITE, 22f).apply { setOnClickListener { salta() } }
        val btnStop = pulsante("STOP", rosso, Color.WHITE, 22f).apply { setOnClickListener { chiediStop() } }

        rigaComandi = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            for ((i, b) in listOf(btnPausa, btnSalta, btnStop).withIndex()) {
                addView(b, LinearLayout.LayoutParams(0, dp(80), 1f).apply { if (i > 0) marginStart = dp(12) })
            }
        }

        val largo = LinearLayout.LayoutParams.MATCH_PARENT
        val contenuto = LinearLayout.LayoutParams.WRAP_CONTENT
        fun riempi() = LinearLayout.LayoutParams(largo, 0, 1f)

        radice.addView(tvSetup, LinearLayout.LayoutParams(largo, contenuto))
        radice.addView(View(this), riempi())
        radice.addView(tvStato, LinearLayout.LayoutParams(largo, contenuto))
        radice.addView(tvEsercizio, LinearLayout.LayoutParams(largo, dp(150)).apply { topMargin = dp(8) })
        radice.addView(tvTimer, LinearLayout.LayoutParams(largo, dp(200)))
        radice.addView(tvDettaglio, LinearLayout.LayoutParams(largo, contenuto))
        radice.addView(tvProssimo, LinearLayout.LayoutParams(largo, contenuto).apply { topMargin = dp(8) })
        radice.addView(tvPausa, LinearLayout.LayoutParams(largo, contenuto).apply { topMargin = dp(12) })
        radice.addView(View(this), riempi())
        radice.addView(btnInizia, LinearLayout.LayoutParams(largo, dp(110)))
        radice.addView(rigaComandi, LinearLayout.LayoutParams(largo, contenuto))
        radice.addView(tvVoce, LinearLayout.LayoutParams(largo, contenuto).apply { topMargin = dp(8) })
        return radice
    }
}
