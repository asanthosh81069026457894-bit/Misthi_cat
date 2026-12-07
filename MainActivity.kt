package com.mishti.cat

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.*

class MainActivity : Activity() {
    private lateinit var keyBox: EditText
    private lateinit var teSwitch: Switch

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val prefs = getSharedPreferences("mishti", MODE_PRIVATE)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 3, pad, pad)
        }
        root.addView(TextView(this).apply {
            textSize = 18f
            text = "Mishti the cat\n\n1. Paste your Gemini key (starts with AIza) or Groq key (starts with gsk_)\n2. Tap Start, allow every permission\n3. Say \"hey cat\". Say \"bye\" to hide her."
        })
        keyBox = EditText(this).apply {
            hint = "Gemini or Groq API key"
            setText(prefs.getString("key", ""))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        teSwitch = Switch(this).apply {
            text = "I speak Telugu"
            isChecked = prefs.getBoolean("te", false)
        }
        root.addView(keyBox)
        root.addView(teSwitch)
        root.addView(Button(this).apply {
            text = "Start Mishti"
            setOnClickListener {
                prefs.edit().putString("key", keyBox.text.toString().trim())
                    .putBoolean("te", teSwitch.isChecked).apply()
                begin()
            }
        })
        root.addView(Button(this).apply {
            text = "Stop Mishti"
            setOnClickListener { stopService(Intent(this@MainActivity, AssistantService::class.java)) }
        })
        setContentView(root)
    }

    private fun begin() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow 'Display over other apps', come back, tap Start again", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        val need = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) need.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = need.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) { requestPermissions(missing.toTypedArray(), 1); return }
        startForegroundService(Intent(this, AssistantService::class.java))
        Toast.makeText(this, "Mishti is listening. Say: hey cat", Toast.LENGTH_LONG).show()
    }

    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) {
        if (r.isNotEmpty() && r.all { it == PackageManager.PERMISSION_GRANTED }) begin()
    }
}
