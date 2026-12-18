package app.truckie

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MAX_CSV_BYTES = 1_000_000

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    // Once location is allowed, auto-complete (if turned on) can start watching.
    private val askPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        ArrivalService.startIfWanted(this)
        TripLogService.resumeIfOn(this)
    }

    // v0.9.0: say several stops in one go. The phone's own voice typing (Google's on most phones)
    // does the listening, so Truckie needs no microphone permission and no API key.
    // v0.10.0: hands-free. After each answer the mic opens again by itself, until the driver says
    // "done" / "stop" or closes the mic (back, or tap outside it).
    private var voicePickups = false
    private val voice = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val heard = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (r.resultCode == RESULT_OK && !heard.isNullOrBlank()) {
            if (vm.voiceHeard(heard, voicePickups)) popUp(voicePickups)
        } else {
            vm.voiceFinished()
        }
    }

    // v0.12.0: listen in-app so a pause doesn't end the session (see VoiceListener). The old
    // pop-up stays as the fallback when the microphone isn't allowed or there's no speech service.
    private val inApp by lazy {
        VoiceListener(
            this,
            onHeard = { vm.voiceHeard(it, voicePickups) },
            onPartial = vm::voicePartial,
            onEnded = { why -> vm.voiceListening(false); vm.voiceFinished(); why?.let(vm::voiceUnavailable) },
        )
    }
    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        when {
            ok -> startInApp(auto = autoMic)
            autoMic -> Unit // the driver said no to the mic: don't throw a pop-up at them on Start/Continue
            else -> popUp(voicePickups)
        }
    }
    /** 1.17: this mic was opened by Start/Continue, not by a tap on 🎤. */
    private var autoMic = false

    // --- 1.15b: CSV of the to-do stops ---

    /** Writes the to-do stops to a CSV and opens Android's share sheet (Sheets, Drive, Gmail…). */
    private fun shareCsv() {
        val csv = vm.exportCsv() ?: return vm.csvFailed("No stops to do, so nothing to share.")
        val dir = File(cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // only ever keep the latest
        val file = File(dir, "truckie-run-" + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date()) + ".csv")
        file.writeText(csv)
        val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/csv")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "Truckie run: ${file.nameWithoutExtension.removePrefix("truckie-run-")}")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(Intent.createChooser(send, "Share to-do stops (CSV)"))
        } catch (_: ActivityNotFoundException) {
            vm.csvFailed("No app on this phone can take a CSV file.")
        }
    }

    private val pickCsv = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::readCsv) }

    private fun openCsvPicker() {
        // Some file managers label CSVs as Excel or plain binary, so those are allowed too.
        pickCsv.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream"))
    }

    private fun readCsv(uri: Uri) {
        val text = runCatching {
            contentResolver.openInputStream(uri)?.use { input ->
                // Read in chunks (readNBytes needs Android 13); a run is a few KB, so 1 MB is plenty.
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    require(out.size() <= MAX_CSV_BYTES) { "too big" }
                }
                out.toString(Charsets.UTF_8.name())
            }
        }.getOrNull()
        if (text == null) vm.csvFailed("Couldn't read that file. Is it a CSV?") else vm.csvOpened(text)
    }

    /** A CSV opened with Truckie from another app ("Open with", or shared to it). */
    private fun handleIncoming(intent: Intent?) {
        intent ?: return
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> sharedStream(intent)
            else -> null
        }
        when {
            uri != null -> readCsv(uri)
            intent.action == Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let(vm::csvOpened)
            else -> return
        }
        // Handled: don't import it again when the screen rotates.
        setIntent(Intent(this, MainActivity::class.java))
    }

    @Suppress("DEPRECATION")
    private fun sharedStream(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncoming(intent)
    }

    private fun listen(pickups: Boolean) {
        voicePickups = pickups
        autoMic = false
        when {
            vm.state.value.voiceCheckList || !VoiceListener.available(this) -> popUp(pickups)
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> startInApp()
            else -> askMic.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startInApp(auto: Boolean = false) {
        if (inApp.isRunning) return
        vm.voiceListening(true)
        if (auto) inApp.start(VoiceListener.AUTO_IDLE_LIMIT_MS, quiet = true) else inApp.start()
    }

    /**
     * 1.17: Start/Continue on the shift pop-up opens the mic straight away, so stops can be said
     * without a tap. It closes quietly after 20 s of nothing. Only the in-app mic: with the
     * check list turned on, or no speech service, the driver taps 🎤 as before.
     */
    private fun autoListen() {
        if (vm.state.value.voiceCheckList || !VoiceListener.available(this) || inApp.isRunning) return
        voicePickups = false
        autoMic = true
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startInApp(auto = true)
        else askMic.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun stopListening() = inApp.stop()

    private fun popUp(pickups: Boolean) {
        voicePickups = pickups
        val prompt = if (vm.state.value.voiceCheckList) "Say your stops, with \"next\" between them"
            else "Say a stop (or a few, with \"next\"). Say \"done\" or \"stop\" to finish"
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
            // Room to breathe between addresses (some phones ignore these).
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, VoiceListener.SILENCE_MS)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, VoiceListener.SILENCE_MS)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        try {
            voice.launch(intent)
        } catch (_: ActivityNotFoundException) {
            vm.voiceFinished()
            vm.voiceUnavailable("No voice typing on this phone. Install or turn on the Google app, then tap 🎤 again.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Location lets Optimize start from where you are, and auto-complete see you arrive.
        // Notifications show auto-complete's Undo button. Truckie still works without either.
        val wanted = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        askPermissions.launch(wanted.toTypedArray())
        if (savedInstanceState == null) handleIncoming(intent)
        // 1.16: opening Truckie always starts on Start/Continue / End shift, so the shift gets logged.
        if (savedInstanceState == null) vm.showShiftPrompt()
        setContent {
            val state by vm.state.collectAsState()
            TruckieTheme {
                TruckieScreen(
                    state = state,
                    vm = vm,
                    navigate = { stop ->
                        // Start watching before Maps takes over the screen (Android won't allow it after).
                        ArrivalService.startIfWanted(this@MainActivity)
                        Navigator.navigate(this@MainActivity, state.navApp, stop)
                    },
                    allowOpenMaps = {
                        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                    },
                    listen = ::listen,
                    startContinue = { vm.startContinue(); autoListen() },
                    stopListening = ::stopListening,
                    shareCsv = ::shareCsv,
                    importCsv = ::openCsvPicker,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.tickClock() // 1.20.1: finish time counts from the real time the moment Truckie is back
        Arrivals.phoneVisible = true
        Arrivals.inMultiWindow = isInMultiWindowMode
        vm.refreshArrivalSettings()
        ArrivalService.startIfWanted(this)
        // 1.18: opening Truckie mid-shift always gets the log going again (after an update, restart or crash).
        TripLogService.resumeIfOn(this)
    }

    override fun onStop() {
        // Android cuts the mic off in the background anyway; end the session cleanly.
        if (inApp.isRunning) inApp.stop()
        Arrivals.inMultiWindow = isInMultiWindowMode
        Arrivals.phoneVisible = false
        super.onStop()
    }
}
