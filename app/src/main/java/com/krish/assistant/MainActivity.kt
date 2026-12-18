package com.krish.assistant

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity

class MainActivity : ComponentActivity() {
    private val perms = arrayOf(
        Manifest.permission.RECORD_AUDIO, Manifest.permission.CALL_PHONE,
        Manifest.permission.SEND_SMS, Manifest.permission.READ_CONTACTS,
        Manifest.permission.CAMERA, Manifest.permission.POST_NOTIFICATIONS
    )

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48) }
        layout.addView(TextView(this).apply { text = "Say \"Krish\" after starting"; textSize = 20f })
        layout.addView(Button(this).apply {
            text = "1. Allow all permissions"
            setOnClickListener { requestPermissions(perms, 1) }
        })
        layout.addView(Button(this).apply {
            text = "2. Start Krish"
            setOnClickListener {
                val i = Intent(this@MainActivity, KrishService::class.java)
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
            }
        })
        layout.addView(Button(this).apply {
            text = "Stop Krish"
            setOnClickListener { stopService(Intent(this@MainActivity, KrishService::class.java)) }
        })
        setContentView(layout)
    }
}
