package com.breadcrumb.subwaybot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import java.util.concurrent.Executors

class SubwayAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "SubwayBot"
        private const val SUBWAY_PACKAGE = "com.kiloo.subwaysurf"
        private const val INTERVAL = 340L

        @Volatile var isRunning = false
        @Volatile var mode = Mode.SAFE
        @Volatile var instance: SubwayAccessibilityService? = null
        @Volatile var status = "Parado"
        @Volatile var debugBitmap: Bitmap? = null
    }

    enum class Mode { SAFE, AGGRESSIVE }

    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val vision = Vision()
    private val brain = Brain()
    private var lastPkg = ""
    private var lastGestureTime = 0L
    @Volatile private var token = 0

    private val loop = object : Runnable {
        override fun run() {
            if (!isRunning) return
            val self = this

            if (!inGame()) {
                status = "Aguardando o Subway Surfers abrir..."
                vision.reset()
                brain.resetRun()
                handler.postDelayed(self, 600)
                return
            }

            val t0 = SystemClock.uptimeMillis()
            val my = ++token
            // Watchdog: se a captura nunca responder, retoma o loop
            handler.postDelayed({
                if (isRunning && token == my) handler.post(self)
            }, 2500)

            grab { soft ->
                if (soft != null) {
                    try {
                        process(soft)
                    } catch (e: Exception) {
                        Log.e(TAG, "Erro no processamento: ${e.message}")
                    } finally {
                        soft.recycle()
                    }
                } else {
                    status = "Falha ao capturar a tela"
                }
                val wait = (INTERVAL - (SystemClock.uptimeMillis() - t0)).coerceAtLeast(30L)
                handler.postDelayed(self, wait)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.d(TAG, "Service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName
            if (pkg != null) lastPkg = pkg.toString()
        }
    }

    override fun onInterrupt() {
        stopBot()
    }

    override fun onDestroy() {
        stopBot()
        instance = null
        super.onDestroy()
    }

    fun startBot() {
        if (isRunning) return
        isRunning = true
        vision.reset()
        brain.resetRun()
        status = "Iniciado"
        handler.post(loop)
        Log.d(TAG, "Bot STARTED - Mode: $mode")
    }

    fun stopBot() {
        isRunning = false
        handler.removeCallbacks(loop)
        status = "Parado"
        Log.d(TAG, "Bot STOPPED")
    }

    // ====================== VISÃO ======================

    private fun inGame(): Boolean {
        val pkg = try {
            rootInActiveWindow?.packageName?.toString()
        } catch (e: Exception) {
            null
        } ?: lastPkg
        return pkg == SUBWAY_PACKAGE
    }

    /** Tira um screenshot (só em memória, nada é salvo na galeria) e entrega como Bitmap de software. */
    private fun grab(onBitmap: (Bitmap?) -> Unit) {
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, worker, object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    var soft: Bitmap? = null
                    try {
                        val hw = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                        soft = hw?.copy(Bitmap.Config.ARGB_8888, false)
                        hw?.recycle()
                    } catch (e: Exception) {
                        Log.e(TAG, "Erro ao converter screenshot: ${e.message}")
                    }
                    try {
                        result.hardwareBuffer.close()
                    } catch (e: Exception) {
                        // ignora
                    }
                    onBitmap(soft)
                }

                override fun onFailure(errorCode: Int) {
                    Log.w(TAG, "Screenshot falhou: $errorCode")
                    onBitmap(null)
                }
            })
        } catch (e: Exception) {
            Log.e(TAG, "takeScreenshot erro: ${e.message}")
            onBitmap(null)
        }
    }

    private fun process(soft: Bitmap) {
        val frame = vision.analyze(soft.width, soft.height) { x, y -> soft.getPixel(x, y) }

        if (!frame.running) {
            status = "Jogo parado (menu/game over) - aguardando"
            vision.recalibrate()
            brain.resetRun()
            return
        }

        if (frame.calibrating) {
            status = "Calibrando o chão..."
            return
        }

        val act = brain.decide(frame, mode == Mode.AGGRESSIVE, SystemClock.uptimeMillis())
        status = "Rodando | pista ${brain.lane} | $act"
        if (act != Act.NONE) handler.post { perform(act) }
    }

    // ====================== TESTE DE VISÃO ======================

    /** Captura um frame após [delayMs], desenha o que o bot enxerga e guarda em [debugBitmap]. */
    fun requestDebug(delayMs: Long) {
        status = "Captura de teste em ${delayMs / 1000}s - abra o Subway Surfers"
        handler.postDelayed({
            grab { soft ->
                if (soft == null) {
                    status = "Falha na captura de teste"
                } else {
                    try {
                        buildDebug(soft)
                        status = "Captura de teste pronta"
                        handler.post {
                            Toast.makeText(this, "Captura pronta! Volte ao app.", Toast.LENGTH_LONG).show()
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Erro no debug: ${e.message}")
                    } finally {
                        soft.recycle()
                    }
                }
            }
        }, delayMs)
    }

    private fun buildDebug(soft: Bitmap) {
        // Calibra com este mesmo frame e depois classifica
        val v = Vision(1)
        v.analyze(soft.width, soft.height) { x, y -> soft.getPixel(x, y) }
        val f = v.analyze(soft.width, soft.height) { x, y -> soft.getPixel(x, y) }
        val act = Brain().decide(f, false, SystemClock.uptimeMillis())

        val dbg = soft.copy(Bitmap.Config.ARGB_8888, true) ?: return
        val canvas = Canvas(dbg)
        val box = Paint().apply {
            style = Paint.Style.STROKE
            strokeWidth = soft.width / 120f
        }
        val text = Paint().apply {
            color = Color.WHITE
            textSize = soft.width / 22f
            setShadowLayer(6f, 0f, 0f, Color.BLACK)
        }

        for (lane in 0 until Geo.LANES) {
            for (band in 0 until Geo.BANDS) {
                val w = Geo.window(lane, band, soft.width, soft.height)
                box.color = when {
                    f.obst[lane][band] > 0.5f -> Color.RED
                    f.coin[lane][band] > 0.2f -> Color.YELLOW
                    else -> Color.GREEN
                }
                canvas.drawRect(
                    (w[0] - w[2]).toFloat(), (w[1] - w[3]).toFloat(),
                    (w[0] + w[2]).toFloat(), (w[1] + w[3]).toFloat(), box
                )
            }
        }
        canvas.drawText("verde=livre vermelho=obst. amarelo=moeda", 20f, soft.height * 0.04f, text)
        canvas.drawText("decisao: $act", 20f, soft.height * 0.04f + text.textSize * 1.3f, text)

        val outW = 540
        val outH = (outW.toFloat() * soft.height / soft.width).toInt()
        debugBitmap = Bitmap.createScaledBitmap(dbg, outW, outH, true)
        dbg.recycle()
    }

    // ====================== GESTOS ======================

    private fun perform(act: Act) {
        when (act) {
            Act.LEFT -> swipe(0.68f, 0.55f, 0.32f, 0.55f, 80)
            Act.RIGHT -> swipe(0.32f, 0.55f, 0.68f, 0.55f, 80)
            Act.JUMP -> swipe(0.50f, 0.72f, 0.50f, 0.42f, 90)
            Act.NONE -> {}
        }
    }

    private fun swipe(
        startX: Float, startY: Float,
        endX: Float, endY: Float,
        duration: Long
    ) {
        val now = SystemClock.uptimeMillis()
        if (now - lastGestureTime < 120) return
        lastGestureTime = now

        val metrics = resources.displayMetrics
        val path = Path().apply {
            moveTo(startX * metrics.widthPixels, startY * metrics.heightPixels)
            lineTo(endX * metrics.widthPixels, endY * metrics.heightPixels)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
            .build()
        dispatchGesture(gesture, null, null)
    }
}
