package it.stebar.fisiocircuito

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.Settings
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class NuovaVersione(val versione: String, val codice: Int, val indirizzoApk: String)

/**
 * Aggiornamento a un tocco: controlla l'ultima versione pubblicata su GitHub,
 * la scarica e chiede ad Android di installarla.
 */
object Aggiornamento {

    private const val ULTIMA =
        "https://api.github.com/repos/Stebar3000/Workouts/releases/latest"
    private const val AZIONE = "it.stebar.fisiocircuito.ESITO_INSTALLAZIONE"

    /** Da chiamare fuori dal thread principale. Restituisce null se non c'è niente di nuovo. */
    fun controlla(): NuovaVersione? = try {
        val conn = URL(ULTIMA).openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        val testo = try {
            if (conn.responseCode != 200) null
            else conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
        testo?.let { interpreta(it) }?.takeIf { it.codice > BuildConfig.VERSION_CODE }
    } catch (_: Exception) {
        null
    }

    private fun interpreta(testo: String): NuovaVersione? {
        val j = JSONObject(testo)
        val tag = j.optString("tag_name")               // es. v2.0.7
        val codice = tag.substringAfterLast('.').toIntOrNull() ?: return null
        val assets = j.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.optString("name").endsWith(".apk")) {
                return NuovaVersione(tag.removePrefix("v"), codice, a.optString("browser_download_url"))
            }
        }
        return null
    }

    /** Android chiede una volta sola il permesso di installare app da FisioCircuito. */
    fun permessoConcesso(context: Context) = context.packageManager.canRequestPackageInstalls()

    fun apriPermesso(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
        )
    }

    /**
     * Scarica e installa. Da chiamare fuori dal thread principale.
     * [problema] riceve un messaggio se qualcosa va storto.
     */
    fun installa(context: Context, nuova: NuovaVersione, problema: (String) -> Unit) {
        val app = context.applicationContext
        try {
            val installer = app.packageManager.packageInstaller
            val parametri = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            val id = installer.createSession(parametri)
            installer.openSession(id).use { sessione ->
                val conn = URL(nuova.indirizzoApk).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                conn.instanceFollowRedirects = true
                try {
                    if (conn.responseCode != 200) throw Exception("download non riuscito (HTTP ${conn.responseCode})")
                    conn.inputStream.use { input ->
                        sessione.openWrite("app.apk", 0, -1).use { out ->
                            input.copyTo(out)
                            sessione.fsync(out)
                        }
                    }
                } finally {
                    conn.disconnect()
                }

                app.registerReceiver(object : BroadcastReceiver() {
                    override fun onReceive(c: Context, intent: Intent) {
                        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                                val conferma = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                                conferma?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                conferma?.let(c::startActivity)
                            }
                            PackageInstaller.STATUS_SUCCESS -> c.unregisterReceiver(this)
                            else -> {
                                c.unregisterReceiver(this)
                                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "errore sconosciuto"
                                problema("Installazione non riuscita: $msg")
                            }
                        }
                    }
                }, IntentFilter(AZIONE), Context.RECEIVER_NOT_EXPORTED)

                val pi = PendingIntent.getBroadcast(
                    app, id, Intent(AZIONE).setPackage(app.packageName),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                sessione.commit(pi.intentSender)
            }
        } catch (e: Exception) {
            problema("Aggiornamento non riuscito: ${e.message}")
        }
    }
}
