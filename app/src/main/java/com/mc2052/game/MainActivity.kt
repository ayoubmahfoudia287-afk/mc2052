package com.mc2052.game

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#1E3A2F"))
            setPadding(40, 40, 40, 40)
        }

        val title = TextView(this).apply {
            text = "MC2052"
            textSize = 42f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "عالم 2052×2052 — وضع تجريبي"
            textSize = 18f
            setTextColor(Color.parseColor("#A0D8B0"))
            gravity = Gravity.CENTER
            setPadding(0, 10, 0, 40)
        }

        val btnCreate = Button(this).apply {
            text = "إنشاء عالم جديد"
            textSize = 20f
            setOnClickListener {
                Toast.makeText(this@MainActivity, "قريباً: إنشاء العالم", Toast.LENGTH_SHORT).show()
            }
        }

        val btnJoin = Button(this).apply {
            text = "ادعو صديقي (بلوتوث)"
            textSize = 20f
            setOnClickListener {
                Toast.makeText(this@MainActivity, "قريباً: إرسال الدعوة", Toast.LENGTH_SHORT).show()
            }
        }

        layout.addView(title)
        layout.addView(subtitle)
        layout.addView(btnCreate)
        layout.addView(btnJoin)

        setContentView(layout)
    }
}
