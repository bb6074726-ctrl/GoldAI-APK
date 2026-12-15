package com.bharath.goldai

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.speech.tts.TextToSpeech
import android.util.Base64
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.Toast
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

class ScreenWatchService : Service(), TextToSpeech.OnInitListener {

    private var windowManager: WindowManager? = null
    private var floatingBtn: Button? = null
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private lateinit var tts: TextToSpeech

    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    override fun onCreate() {
        super.onCreate()
        tts = TextToSpeech(this, this)
        startForegroundNotification()
        setupFloatingButton()
    }

    private fun startForegroundNotification() {
        val channelId = "gold_ai_screen_watch"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Gold AI Screen Watch", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification = Notification.Builder(this, channelId)
            .setContentTitle("XAUUSD Gold AI Live Watching")
            .setContentText("MT5/TradingView ಚಾರ್ಟ್ ಸ್ಕ್ಯಾನ್ ಮಾಡಲು ಫ್ಲೋಟಿಂಗ್ ಬಟನ್ ಒತ್ತಿ")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .build()
        startForeground(101, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val resultCode = intent?.getIntExtra("RESULT_CODE", Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val data = intent?.getParcelableExtra<Intent>("DATA")
        if (resultCode == Activity.RESULT_OK && data != null) {
            val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjection = mgr.getMediaProjection(resultCode, data)
            setupVirtualDisplay()
        }
        return START_NOT_STICKY
    }

    private fun setupVirtualDisplay() {
        val metrics = resources.displayMetrics
        val width = metrics.widthPixels / 2
        val height = metrics.heightPixels / 2
        imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "GoldAIScreen", width, height, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface, null, null
        )
    }

    private fun setupFloatingButton() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 20
            y = 200
        }

        floatingBtn = Button(this).apply {
            text = "👁️ Scan Chart"
            setBackgroundColor(Color.parseColor("#EAB308"))
            setTextColor(Color.BLACK)
            setOnClickListener { captureAndAnalyzeLiveScreen() }
        }
        windowManager?.addView(floatingBtn, params)
    }

    private fun captureAndAnalyzeLiveScreen() {
        val img = imageReader?.acquireLatestImage() ?: run {
            Toast.makeText(this, "ಸ್ಕ್ರೀನ್ ರೀಡ್ ಆಗುತ್ತಿದೆ, 1 ಸೆಕೆಂಡ್ ಬಿಟ್ಟು ಮತ್ತೆ ಒತ್ತಿ", Toast.LENGTH_SHORT).show()
            return
        }
        val planes = img.planes
        val buffer = planes[0].buffer
        val pixelStride = planes[0].pixelStride
        val rowStride = planes[0].rowStride
        val rowPadding = rowStride - pixelStride * img.width

        val bmp = Bitmap.createBitmap(img.width + rowPadding / pixelStride, img.height, Bitmap.Config.ARGB_8888)
        bmp.copyPixelsFromBuffer(buffer)
        img.close()

        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 70, out)
        val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)

        Toast.makeText(this, "ಲೈವ್ ಚಾರ್ಟ್ ಸ್ಕ್ಯಾನ್ ಆಗುತ್ತಿದೆ...", Toast.LENGTH_SHORT).show()
        tts.speak("ಲೈವ್ ಚಾರ್ಟ್ ಪರಿಶೀಲಿಸಲಾಗುತ್ತಿದೆ", TextToSpeech.QUEUE_FLUSH, null, "SCAN_START")

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prompt = "ನೀನು XAUUSD Gold AI. ಈ ಲೈವ್ ಚಾರ್ಟ್ ಸ್ಕ್ರೀನ್ ನೋಡಿ 7-TF ಟ್ರೆಂಡ್, ICT, Supply/Demand, 103 ಕ್ಯಾಂಡಲ್ ಪ್ಯಾಟರ್ನ್ ಮತ್ತು Google Search ಲೈವ್ ನ್ಯೂಸ್ ಆಧರಿಸಿ BUY/SELL/WAIT, Entry, SL, TP1-TP4 ಅನ್ನು 3 ಚಿಕ್ಕ ಕನ್ನಡ ವಾಕ್ಯಗಳಲ್ಲಿ ತಿಳಿಸು."
                val parts = JSONArray()
                    .put(JSONObject().put("text", prompt))
                    .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", b64)))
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
                    Toast.makeText(this@ScreenWatchService, answer.take(150), Toast.LENGTH_LONG).show()
                    tts.speak(answer, TextToSpeech.QUEUE_FLUSH, null, "LIVE_RESULT")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    tts.speak("ದೋಷ ಕಂಡುಬಂದಿದೆ", TextToSpeech.QUEUE_FLUSH, null, "ERR")
                }
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) tts.language = Locale("kn", "IN")
    }

    override fun onDestroy() {
        floatingBtn?.let { windowManager?.removeView(it) }
        virtualDisplay?.release()
        mediaProjection?.stop()
        tts.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
