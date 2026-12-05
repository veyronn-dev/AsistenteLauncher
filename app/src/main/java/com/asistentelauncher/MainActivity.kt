package com.asistentelauncher

import android.Manifest
import android.app.AlertDialog
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.session.MediaController
import android.os.*
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors
import kotlin.math.max

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {
    private lateinit var timeText: TextView; private lateinit var dateText: TextView
    private lateinit var weatherText: TextView; private lateinit var batteryText: TextView
    private lateinit var titleText: TextView; private lateinit var artistText: TextView; private lateinit var artwork: ImageView
    private lateinit var permissionButton: Button; private lateinit var playButton: Button; private lateinit var volumeSeek: SeekBar
    private lateinit var shortcuts: LinearLayout
    private lateinit var audio: AudioManager; private lateinit var tts: TextToSpeech
    private var recognizer: SpeechRecognizer? = null
    private val ui = Handler(Looper.getMainLooper()); private val worker = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("launcher", MODE_PRIVATE) }
    private val lat get() = prefs.getString("latitude", "36.7642")!!
    private val lon get() = prefs.getString("longitude", "-2.6148")!!

    private val mediaReceiver = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) = updateMedia() }
    private val batteryReceiver = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) {
        val level = i?.getIntExtra("level", 0) ?: 0; val scale = i?.getIntExtra("scale", 100) ?: 100
        val charging = (i?.getIntExtra("status", 0) ?: 0) == android.os.BatteryManager.BATTERY_STATUS_CHARGING
        batteryText.text = "Batería ${level * 100 / max(1, scale)}%${if (charging) " · Cargando" else ""}"
    }}
    private val clockTick = object : Runnable { override fun run() { updateClock(); ui.postDelayed(this, 1_000) } }
    private val weatherTick = object : Runnable { override fun run() { loadWeather(); ui.postDelayed(this, 30 * 60 * 1000L) } }

    override fun onCreate(state: Bundle?) { super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main); hideSystemBars()
        audio = getSystemService(AUDIO_SERVICE) as AudioManager; tts = TextToSpeech(this, this)
        bindViews(); setupVolume(); setupActions(); refreshShortcuts()
        androidx.core.content.ContextCompat.registerReceiver(this, mediaReceiver, IntentFilter(MediaNotificationService.ACTION_MEDIA_CHANGED), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        androidx.core.content.ContextCompat.registerReceiver(this, batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        ui.post(clockTick); ui.post(weatherTick); updateMedia()
    }
    private fun hideSystemBars() { window.insetsController?.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars()); window.insetsController?.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE }
    private fun bindViews() { timeText=findViewById(R.id.timeText); dateText=findViewById(R.id.dateText); weatherText=findViewById(R.id.weatherText); batteryText=findViewById(R.id.batteryText); titleText=findViewById(R.id.titleText); artistText=findViewById(R.id.artistText); artwork=findViewById(R.id.artwork); permissionButton=findViewById(R.id.permissionButton); playButton=findViewById(R.id.playButton); volumeSeek=findViewById(R.id.volumeSeek); shortcuts=findViewById(R.id.shortcutsContainer) }
    private fun setupActions() {
        findViewById<Button>(R.id.previousButton).setOnClickListener { controller()?.transportControls?.skipToPrevious() }
        playButton.setOnClickListener { c -> controller()?.let { if (it.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING) it.transportControls.pause() else it.transportControls.play() } }
        findViewById<Button>(R.id.nextButton).setOnClickListener { controller()?.transportControls?.skipToNext() }
        permissionButton.setOnClickListener { startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")) }
        findViewById<Button>(R.id.settingsButton).setOnClickListener { chooseShortcuts() }
        findViewById<Button>(R.id.micButton).setOnClickListener { startListening() }
    }
    private fun setupVolume() { volumeSeek.max=audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC); volumeSeek.progress=audio.getStreamVolume(AudioManager.STREAM_MUSIC); volumeSeek.setOnSeekBarChangeListener(object: SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(s:SeekBar?, p:Int, user:Boolean) { if(user) audio.setStreamVolume(AudioManager.STREAM_MUSIC,p,0) }; override fun onStartTrackingTouch(s:SeekBar?){}; override fun onStopTrackingTouch(s:SeekBar?){} }) }
    private fun updateClock() { val now=Date(); timeText.text=SimpleDateFormat("HH:mm", Locale("es","ES")).format(now); dateText.text=SimpleDateFormat("EEEE, d 'de' MMMM", Locale("es","ES")).format(now).replaceFirstChar { it.titlecase(Locale("es","ES")) } }
    private fun loadWeather() { worker.execute { try { val url=URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code&timezone=auto"); val c=url.openConnection() as HttpURLConnection; c.connectTimeout=10000; val json=JSONObject(c.inputStream.bufferedReader().use { it.readText() }); val current=json.getJSONObject("current"); val temp=current.getDouble("temperature_2m"); val icon=weatherLabel(current.getInt("weather_code")); ui.post { weatherText.text="${temp.toInt()}°  $icon" } } catch (_: Exception) { ui.post { weatherText.text="Clima no disponible" } } } }
    private fun weatherLabel(code:Int)=when(code) { 0 -> "Despejado"; 1,2,3 -> "Nubes"; 45,48 -> "Niebla"; 51,53,55,61,63,65,80,81,82 -> "Lluvia"; 71,73,75,77,85,86 -> "Nieve"; else -> "Tormenta" }
    private fun controller(): MediaController? = MediaNotificationService.currentController
    private fun updateMedia() { val c=controller(); val md=c?.metadata; titleText.text=md?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE) ?: "No hay reproducción activa"; artistText.text=md?.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST) ?: ""; val bitmap:Bitmap?=md?.getBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md?.getBitmap(android.media.MediaMetadata.METADATA_KEY_ART); if(bitmap != null) artwork.setImageBitmap(bitmap) else artwork.setImageResource(R.drawable.ic_weather); val playing=c?.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING; playButton.text=if(playing) "Ⅱ" else "▶"; permissionButton.visibility=if(c==null) View.VISIBLE else View.GONE }
    private fun chooseShortcuts() { val apps=launchableApps(); val names=apps.map { it.first }.toTypedArray(); val selected=prefs.getStringSet("shortcuts", emptySet())!!.toMutableSet(); val checked=BooleanArray(apps.size){ selected.contains(apps[it].second) }; AlertDialog.Builder(this).setTitle(getString(R.string.choose_apps)+" (máx. 5)").setMultiChoiceItems(names,checked){ _,which,isChecked -> if(isChecked && checked.count { it } >= 5) Toast.makeText(this,"Máximo 5 accesos",Toast.LENGTH_SHORT).show() else checked[which]=isChecked }.setPositiveButton(R.string.save){_,_-> prefs.edit().putStringSet("shortcuts",apps.indices.filter{checked[it]}.map{apps[it].second}.toSet()).apply(); refreshShortcuts() }.setNegativeButton("Cancelar",null).show() }
    private fun launchableApps():List<Pair<String,String>> { val intent=Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER); return packageManager.queryIntentActivities(intent,0).filter { it.activityInfo.packageName != packageName }.sortedBy { it.loadLabel(packageManager).toString() }.map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName } }
    private fun refreshShortcuts() { shortcuts.removeAllViews(); val selected=prefs.getStringSet("shortcuts",emptySet()) ?: emptySet(); val all=launchableApps().filter { selected.contains(it.second) }; all.forEach { (name,pkg) -> Button(this).apply { text=name; textSize=13f; maxLines=2; setOnClickListener { packageManager.getLaunchIntentForPackage(pkg)?.let(::startActivity) }; shortcuts.addView(this,LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.MATCH_PARENT,1f).apply { setMargins(4,0,4,0) }) } }; if(all.isEmpty()) TextView(this).apply { text="Configura hasta 5 accesos"; setTextColor(ContextCompat.getColor(this@MainActivity,android.R.color.white)); gravity=android.view.Gravity.CENTER; shortcuts.addView(this,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT)) } }
    private fun startListening() { if(ContextCompat.checkSelfPermission(this,Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),40); return }; if(!SpeechRecognizer.isRecognitionAvailable(this)){ speak("El reconocimiento de voz no está disponible"); return }; recognizer?.destroy(); recognizer=SpeechRecognizer.createSpeechRecognizer(this).apply { setRecognitionListener(object: android.speech.RecognitionListener { override fun onResults(b:Bundle?) { b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(::handleCommand) }; override fun onReadyForSpeech(p:Bundle?){}; override fun onBeginningOfSpeech(){}; override fun onRmsChanged(v:Float){}; override fun onBufferReceived(b:ByteArray?){}; override fun onEndOfSpeech(){}; override fun onError(e:Int){ speak("No he podido escucharte") }; override fun onPartialResults(b:Bundle?){}; override fun onEvent(t:Int,p:Bundle?){} }); startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE,"es-ES").putExtra(RecognizerIntent.EXTRA_PROMPT,"Te escucho")) } }
    private fun handleCommand(raw:String) { val cmd=raw.lowercase(Locale("es","ES")); when { cmd.startsWith("abre ") -> { val q=cmd.removePrefix("abre ").trim(); val app=launchableApps().firstOrNull { it.first.lowercase(Locale("es","ES")).contains(q) }; if(app!=null) packageManager.getLaunchIntentForPackage(app.second)?.let(::startActivity) ?: speak("No puedo abrir ${app.first}") else speak("No encuentro $q") }; cmd.contains("sube el volumen") -> changeVolume(2); cmd.contains("baja el volumen") -> changeVolume(-2); Regex("temporizador(?: de)? (\\d+) minutos?").find(cmd) != null -> { val minutes=Regex("(\\d+)").find(cmd)!!.value.toLong(); startTimer(minutes); speak("Temporizador de $minutes minutos iniciado") }; else -> answerFutureAssistant(raw) } }
    private fun changeVolume(delta:Int) { audio.setStreamVolume(AudioManager.STREAM_MUSIC,(audio.getStreamVolume(AudioManager.STREAM_MUSIC)+delta).coerceIn(0,volumeSeek.max),0); volumeSeek.progress=audio.getStreamVolume(AudioManager.STREAM_MUSIC) }
    private fun startTimer(minutes:Long) { ui.postDelayed({ speak("El temporizador ha terminado") ; Toast.makeText(this,"Temporizador terminado",Toast.LENGTH_LONG).show() }, minutes*60_000L) }
    /** Punto de extensión para integrar un proveedor de IA en el futuro. */ private fun answerFutureAssistant(text:String) = speak("He entendido: $text")
    private fun speak(text:String) { tts.speak(text,TextToSpeech.QUEUE_FLUSH,null,"assistant") }
    override fun onInit(status:Int) { if(status==TextToSpeech.SUCCESS) tts.language=Locale("es","ES") }
    override fun onDestroy() { super.onDestroy(); unregisterReceiver(mediaReceiver); unregisterReceiver(batteryReceiver); ui.removeCallbacksAndMessages(null); recognizer?.destroy(); tts.shutdown(); worker.shutdown() }
}
