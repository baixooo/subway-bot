package com.breadcrumb.subwaybot

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.breadcrumb.subwaybot.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val uiHandler = Handler(Looper.getMainLooper())
    private val refresher = object : Runnable {
        override fun run() {
            updateUI()
            uiHandler.postDelayed(this, 700)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupButtons()
        updateUI()
    }

    override fun onResume() {
        super.onResume()
        uiHandler.post(refresher)
    }

    override fun onPause() {
        uiHandler.removeCallbacks(refresher)
        super.onPause()
    }

    private fun setupButtons() {
        binding.btnSafe.setOnClickListener {
            SubwayAccessibilityService.mode = SubwayAccessibilityService.Mode.SAFE
            updateUI()
            Toast.makeText(this, "Modo Seguro ativado", Toast.LENGTH_SHORT).show()
        }

        binding.btnAggressive.setOnClickListener {
            SubwayAccessibilityService.mode = SubwayAccessibilityService.Mode.AGGRESSIVE
            updateUI()
            Toast.makeText(this, "Modo Agressivo ativado", Toast.LENGTH_SHORT).show()
        }

        binding.btnStart.setOnClickListener {
            if (!isAccessibilityServiceEnabled()) {
                Toast.makeText(
                    this,
                    "Ative o serviço de acessibilidade primeiro!",
                    Toast.LENGTH_LONG
                ).show()
                openAccessibilitySettings()
                return@setOnClickListener
            }

            val service = SubwayAccessibilityService.instance
            if (service != null) {
                service.startBot()
                updateUI()
                Toast.makeText(this, "Bot iniciado! Abra o Subway Surfers.", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(
                    this,
                    "Serviço ainda não conectado. Ative a acessibilidade e volte.",
                    Toast.LENGTH_LONG
                ).show()
                openAccessibilitySettings()
            }
        }

        binding.btnStop.setOnClickListener {
            SubwayAccessibilityService.instance?.stopBot()
            SubwayAccessibilityService.isRunning = false
            updateUI()
            Toast.makeText(this, "Bot parado", Toast.LENGTH_SHORT).show()
        }

        binding.btnTest.setOnClickListener {
            val service = SubwayAccessibilityService.instance
            if (service == null) {
                Toast.makeText(this, "Ative o serviço de acessibilidade primeiro!", Toast.LENGTH_LONG).show()
                openAccessibilitySettings()
                return@setOnClickListener
            }
            service.requestDebug(6000)
            Toast.makeText(
                this,
                "Abra o Subway Surfers e deixe na corrida. Captura em 6 s.",
                Toast.LENGTH_LONG
            ).show()
        }

        binding.btnOpenAccessibility.setOnClickListener {
            openAccessibilitySettings()
        }
    }

    private fun updateUI() {
        val running = SubwayAccessibilityService.isRunning
        val mode = SubwayAccessibilityService.mode

        val status = if (running) "RODANDO" else "PARADO"
        val modeText = if (mode == SubwayAccessibilityService.Mode.SAFE) "SEGURO" else "AGRESSIVO"

        binding.statusText.text = "Status: $status\nModo: $modeText\n${SubwayAccessibilityService.status}"

        val bmp = SubwayAccessibilityService.debugBitmap
        if (bmp != null) {
            binding.debugImage.setImageBitmap(bmp)
            binding.debugImage.visibility = View.VISIBLE
        }
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        return enabledServices.any {
            it.resolveInfo.serviceInfo.packageName == packageName &&
            it.resolveInfo.serviceInfo.name.contains("SubwayAccessibilityService")
        }
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }
}
