package com.bharath.goldai

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.util.Base64
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.*
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private val userEmail = "bb6074726@gmail.com"
    private lateinit var tts: TextToSpeech
    private lateinit var resultText: TextView
    private lateinit var chartImage: ImageView
    private var selectedBase64: String? = null

    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val screenCaptureLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val serviceIntent = Intent(this, ScreenWatchService::class.java).apply {
                putExtra("RESULT_CODE", result.resultCode)
                putExtra("DATA", result.data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
            Toast.makeText(this, "ಲೈವ್ ಸ್ಕ್ರೀನ್ ವಾಚಿಂಗ್ ಆನ್ ಆಗಿದೆ! ಈಗ MT5/TradingView ತೆರೆಯಿರಿ.", Toast.LENGTH_LONG).show()
        }
    }

    private val voiceLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spokenText = matches?.firstOrNull() ?: return@registerForActivityResult
            resultText.text = "ನೀವು ಕೇಳಿದ್ದು: $spokenText\nಉತ್ತರ ಹುಡುಕಲಾಗುತ್ತಿದೆ..."
            askGeminiText(spokenText)
        }
    }

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            val stream = contentResolver.openInputStream(it)
            val bmp = BitmapFactory.decodeStream(stream)
            chartImage.setImageBitmap(bmp)
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 75, out)
            selectedBase64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            analyzeChart()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        requestAppPermissions()

        val scroll = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0B0F19")) }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 40, 40, 40)
        }

        val title = TextView(this).apply {
            text = "XAUUSD Gold AI Pro"
            textSize = 22f
            setTextColor(Color.parseColor("#EAB308"))
        }

        val badge = TextView(this).apply {
            text = "Account: $userEmail"
            textSize = 13f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, 6, 0, 24)
        }

        val btnLiveScreen = Button(this).apply {
            text = "1. 👁️ Live Screen Watching ಆನ್ ಮಾಡಿ (MT5/TV)"
            setBackgroundColor(Color.parseColor("#16A34A"))
            setTextColor(Color.WHITE)
            setOnClickListener { startLiveScreenWatch() }
        }

        val btnVoiceTalk = Button(this).apply {
            text = "2. 🎙️ ಮಾತಾಡಿ ಕೇಳಿ (Kannada Voice Chat)"
            setBackgroundColor(Color.parseColor("#EAB308"))
            setTextColor(Color.BLACK)
            setOnClickListener { startVoiceInput() }
        }

        val btnGallery = Button(this).apply {
            text = "3. 🖼️ ಚಾರ್ಟ್ ಸ್ಕ್ರೀನ್‌ಶಾಟ್ ಅಪ್‌ಲೋಡ್ ಮಾಡಿ"
            setBackgroundColor(Color.parseColor("#2563EB"))
            setTextColor(Color.WHITE)
            setOnClickListener { pickImage.launch("image/*") }
        }

        chartImage = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 480).apply { topMargin = 20 }
        }

        resultText = TextView(this).apply {
            text = "ಮೇಲಿನ ಬಟನ್ ಒತ್ತಿ ಪ್ರಾರಂಭಿಸಿ..."
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(0, 20, 0, 20)
        }

        layout.addView(title)
        layout.addView(badge)
        layout.addView(btnLiveScreen)
        layout.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(1, 16) })
        layout.addView(btnVoiceTalk)
        layout.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(1, 16) })
        layout.addView(btnGallery)
        layout.addView(chartImage)
        layout.addView(resultText)
        scroll.addView(layout)
        setContentView(scroll)
    }

    private fun requestAppPermissions() {
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 100)
        }
    }

    private fun startLiveScreenWatch() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "ದಯವಿಟ್ಟು 'Display over other apps' ಅನುಮತಿ ನೀಡಿ", Toast.LENGTH_LONG).show()
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            startActivity(intent)
            return
        }
        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        screenCaptureLauncher.launch(mgr.createScreenCaptureIntent())
    }

    private fun startVoiceInput() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "kn-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "ಕನ್ನಡದಲ್ಲಿ ಮಾತನಾಡಿ (ಉದಾ: ಇಂದಿನ Gold ನ್ಯೂಸ್ ಏನು?)")
        }
        voiceLauncher.launch(intent)
    }

    private fun askGeminiText(question: String) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prompt = "ನೀನು ಭರತ್ ಅವರ XAUUSD Gold AI ಅಸಿಸ್ಟೆಂಟ್. Google Search ಬಳಸಿ ಇಂದಿನ ಲೈವ್ Gold ಮಾರ್ಕೆಟ್ ಮಾಹಿತಿ ಆಧರಿಸಿ ಅವರ ಈ ಪ್ರಶ್ನೆಗೆ ಸರಳ ಕನ್ನಡದಲ್ಲಿ ಉತ್ತರಿಸು: $question"
                val parts = JSONArray().put(JSONObject().put("text", prompt))
                val body = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                    .put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))

                val req = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=${BuildConfig.GEMINI_API_KEY}")
                    .post(body.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                val resp = client.newCall(req).execute().body?.string() ?: ""
                val answer = JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")

                withContext(Dispatchers.Main) {
                    resultText.text = answer
                    tts.speak(answer, TextToSpeech.QUEUE_FLUSH, null, "VOICE_REPLY")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { resultText.text = "ದೋಷ: ${e.message}" }
            }
        }
    }

    private fun analyzeChart() {
        val imgB64 = selectedBase64 ?: return
        resultText.text = "7-TF, ICT, Supply/Demand, 103 ಕ್ಯಾಂಡಲ್ ಮತ್ತು ಲೈವ್ ನ್ಯೂಸ್ ಪರಿಶೀಲಿಸಲಾಗುತ್ತಿದೆ..."
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prompt = "ನೀನು ಪರಿಣಿತ XAUUSD Gold AI. ಈ ಚಾರ್ಟ್ ವಿಶ್ಲೇಷಿಸಿ ಮತ್ತು Google Search ಮೂಲಕ ಲೈವ್ Gold ಸುದ್ದಿ ಹುಡುಕಿ 7-TF, ICT, Supply/Demand, 103 ಕ್ಯಾಂಡಲ್ ಪ್ಯಾಟರ್ನ್ ಹಾಗೂ BUY/SELL/WAIT, Entry, SL, TP1-TP4 ಅನ್ನು ಕನ್ನಡದಲ್ಲಿ ನೀಡು."
                val parts = JSONArray()
                    .put(JSONObject().put("text", prompt))
                    .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", imgB64)))
                val body = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                    .put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))

                val req = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=${BuildConfig.GEMINI_API_KEY}")
                    .post(body.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                val resp = client.newCall(req).execute().body?.string() ?: ""
                val answer = JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")

                withContext(Dispatchers.Main) {
                    resultText.text = answer
                    tts.speak(answer.take(400), TextToSpeech.QUEUE_FLUSH, null, "CHART_REPLY")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { resultText.text = "ದೋಷ: ${e.message}" }
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) tts.language = Locale("kn", "IN")
    }

    override fun onDestroy() {
        tts.shutdown()
        super.onDestroy()
    }
}
