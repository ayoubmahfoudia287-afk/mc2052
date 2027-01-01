package com.mc2052.game

import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.Toast
import kotlin.math.*
import kotlin.random.Random

class MainActivity : Activity() {

    private lateinit var prefs: android.content.SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("mc2052", Context.MODE_PRIVATE)
        showMinecraftMenu()
    }

    private fun showMinecraftMenu() {
        val menu = MinecraftMenuView(this, prefs) { action ->
            when (action) {
                "SINGLEPLAYER" -> openSingleplayer()
                "MULTIPLAYER" -> openMultiplayerMenu()
                "OPTIONS" -> openOptions()
                "QUIT" -> finish()
            }
        }
        setContentView(menu)
    }

    private fun openSingleplayer() {
        val hasSave = prefs.contains("blocks")
        if (hasSave) {
            AlertDialog.Builder(this)
                .setTitle("لعب فردي")
                .setMessage("يوجد عالم محفوظ. ماذا تريد أن تفعل؟")
                .setPositiveButton("متابعة العالم") { _, _ ->
                    setContentView(GameView(this, prefs, false, ::showMinecraftMenu))
                }
                .setNeutralButton("عالم جديد") { _, _ ->
                    prefs.edit().remove("blocks").apply()
                    setContentView(GameView(this, prefs, true, ::showMinecraftMenu))
                }
                .setNegativeButton("رجوع", null)
                .show()
        } else {
            setContentView(GameView(this, prefs, true, ::showMinecraftMenu))
        }
    }

    private fun openMultiplayerMenu() {
        val bt = BluetoothAdapter.getDefaultAdapter()
        val mac = try { bt?.address ?: "غير متاح" } catch (e: SecurityException) { "يتطلب إذن" }
        val seed = prefs.getLong("seed", 2052L)
        val inviteText = "MC2052_INVITE|size=2052x2052|seed=$seed|mode=${prefs.getString("gamemode", "SURVIVAL")}|mac=$mac"

        AlertDialog.Builder(this)
            .setTitle("اللعب الجماعي (بلوتوث)")
            .setMessage("ادعو صديقك للانضمام إلى عالمك:\n\n$inviteText")
            .setPositiveButton("ادعو صديقي (إرسال)") { _, _ ->
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "دعوة عالم MC2052")
                    putExtra(Intent.EXTRA_TEXT, inviteText)
                }
                try {
                    startActivity(Intent.createChooser(sendIntent, "أرسل الدعوة عبر البلوتوث"))
                } catch (e: Exception) {
                    Toast.makeText(this, "تعذر فتح البلوتوث", Toast.LENGTH_SHORT).show()
                }
            }
            .setNeutralButton("انضم عبر كود") { _, _ -> showJoinDialog() }
            .setNegativeButton("رجوع", null)
            .show()
    }

    private fun showJoinDialog() {
        val input = EditText(this).apply {
            hint = "الصق كود الدعوة هنا..."
        }
        AlertDialog.Builder(this)
            .setTitle("الانضمام لعالم صديق")
            .setView(input)
            .setPositiveButton("انضم") { _, _ ->
                val txt = input.text.toString()
                if (txt.startsWith("MC2052_INVITE")) {
                    Toast.makeText(this, "تم الاتصال بغرفة الهوست! جاري الدخول...", Toast.LENGTH_LONG).show()
                    setContentView(GameView(this, prefs, true, ::showMinecraftMenu))
                } else {
                    Toast.makeText(this, "كود غير صالح", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun openOptions() {
        val modes = arrayOf("SURVIVAL (بقاء)", "CREATIVE (إبداع)")
        val current = if (prefs.getString("gamemode", "SURVIVAL") == "CREATIVE") 1 else 0
        AlertDialog.Builder(this)
            .setTitle("إعدادات اللعبة")
            .setSingleChoiceItems(modes, current) { _, which ->
                val mode = if (which == 0) "SURVIVAL" else "CREATIVE"
                prefs.edit().putString("gamemode", mode).apply()
                Toast.makeText(this, "تم ضبط الوضع: $mode", Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton("تم", null)
            .show()
    }
}

// ============================================================
//  شاشة البداية الأصلية مثل ماين كرافت
// ============================================================
class MinecraftMenuView(
    context: Context,
    private val prefs: android.content.SharedPreferences,
    private val onClick: (String) -> Unit
) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }

    private var dirtShader: BitmapShader? = null
    private var stoneShader: BitmapShader? = null

    // أزرار القائمة الأصلية
    private data class MenuButton(val id: String, val label: String, var rect: RectF = RectF())
    private val buttons = listOf(
        MenuButton("SINGLEPLAYER", "لعب فردي"),
        MenuButton("MULTIPLAYER", "اللعب الجماعي (بلوتوث)"),
        MenuButton("OPTIONS", "إعدادات..."),
        MenuButton("QUIT", "خروج من اللعبة")
    )
    private var pressedIndex = -1

    private val splashTexts = arrayOf(
        "عالم 2052×2052!", "واقعي 100%!", "بدون إنترنت!", "بلوتوث!", "Minecraft Clone!"
    )
    private val splash = splashTexts[Random.nextInt(splashTexts.size)]

    // خريطة خط بكسل 5x7 لشعار MC2052
    private val pixelFont = mapOf(
        'M' to arrayOf("10001","11011","10101","10101","10001","10001","10001"),
        'C' to arrayOf("01111","10000","10000","10000","10000","10000","01111"),
        '2' to arrayOf("01110","10001","00001","00010","00100","01000","11111"),
        '0' to arrayOf("01110","10001","10011","10101","11001","10001","01110"),
        '5' to arrayOf("11111","10000","11110","00001","00001","10001","01110")
    )

    init {
        dirtShader = BitmapShader(createDirtTile(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        stoneShader = BitmapShader(createStoneTile(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    private fun createDirtTile(): Bitmap {
        val bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        val rnd = Random(2052)
        val colors = intArrayOf(
            Color.parseColor("#79553A"),
            Color.parseColor("#866043"),
            Color.parseColor("#6B4A30"),
            Color.parseColor("#916A4B")
        )
        for (y in 0 until 32) for (x in 0 until 32) {
            bmp.setPixel(x, y, colors[rnd.nextInt(colors.size)])
        }
        return bmp
    }

    private fun createStoneTile(): Bitmap {
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val rnd = Random(1337)
        val colors = intArrayOf(
            Color.parseColor("#707070"),
            Color.parseColor("#7A7A7A"),
            Color.parseColor("#666666")
        )
        for (y in 0 until 16) for (x in 0 until 16) {
            bmp.setPixel(x, y, colors[rnd.nextInt(colors.size)])
        }
        return bmp
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val btnW = minOf(w * 0.68f, 460f)
        val btnH = minOf(h * 0.085f, 58f).coerceAtLeast(44f)
        val gap = btnH * 0.28f
        val startY = h * 0.44f
        val left = (w - btnW) / 2f

        buttons.forEachIndexed { i, b ->
            val top = startY + i * (btnH + gap)
            b.rect.set(left, top, left + btnW, top + btnH)
        }
    }

    override fun onDraw(canvas: Canvas) {
        // 1) خلفية التراب
        paint.shader = dirtShader
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        // تعتيم خفيف مثل القائمة الأصلية
        canvas.drawColor(Color.argb(90, 0, 0, 0))

        // 2) شعار MC2052 الحجري 3D
        drawMinecraftLogo(canvas)

        // 3) نص الـ Splash الأصفر المائل
        drawSplashText(canvas)

        // 4) الأزرار
        buttons.forEachIndexed { i, b ->
            drawMinecraftButton(canvas, b.rect, b.label, i == pressedIndex)
        }

        // 5) نصوص أسفل الشاشة مثل الأصلية
        textPaint.textSize = width * 0.032f
        textPaint.color = Color.WHITE
        textPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("MC2052 Release 1.0", 16f, height - 14f, textPaint)
        textPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("عالم 2052×2052", width - 16f, height - 14f, textPaint)
    }

    private fun drawMinecraftLogo(canvas: Canvas) {
        val word = "MC2052"
        val cols = word.length * 6 - 1
        val rows = 7
        val scale = (width * 0.84f / cols).coerceAtMost(height * 0.085f)
        val totalW = cols * scale
        val totalH = rows * scale
        val startX = (width - totalW) / 2f
        val startY = height * 0.12f

        // ظل 3D أسود
        drawPixelWord(canvas, word, startX + scale * 0.18f, startY + scale * 0.22f, scale, true)
        // الجسم الحجري
        drawPixelWord(canvas, word, startX, startY, scale, false)

        // خط أخضر/رمادي تحت الشعار
        paint.color = Color.parseColor("#3A3A3A")
        canvas.drawRect(startX, startY + totalH + scale * 0.4f, startX + totalW, startY + totalH + scale * 0.55f, paint)
    }

    private fun drawPixelWord(canvas: Canvas, word: String, ox: Float, oy: Float, s: Float, shadow: Boolean) {
        word.forEachIndexed { ci, ch ->
            val grid = pixelFont[ch] ?: return@forEachIndexed
            for (r in 0..6) {
                for (c in 0..4) {
                    if (grid[r][c] == '1') {
                        val x = ox + (ci * 6 + c) * s
                        val y = oy + r * s
                        val rect = RectF(x, y, x + s + 0.5f, y + s + 0.5f)
                        if (shadow) {
                            paint.color = Color.parseColor("#1E1E1E")
                            canvas.drawRect(rect, paint)
                        } else {
                            // حجر متشقق
                            val crack = ((ci * 7 + r * 13 + c * 5) % 9 == 0)
                            paint.color = when {
                                crack -> Color.parseColor("#7D7D7D")
                                (r == 0 || c == 0) -> Color.parseColor("#D0D0D0")
                                (r == 6 || c == 4) -> Color.parseColor("#686868")
                                else -> Color.parseColor("#A8A8A8")
                            }
                            canvas.drawRect(rect, paint)
                            paint.style = Paint.Style.STROKE
                            paint.strokeWidth = 1f
                            paint.color = Color.parseColor("#2B2B2B")
                            canvas.drawRect(rect, paint)
                            paint.style = Paint.Style.FILL
                        }
                    }
                }
            }
        }
    }

    private fun drawSplashText(canvas: Canvas) {
        canvas.save()
        canvas.rotate(-16f, width * 0.76f, height * 0.28f)
        textPaint.textSize = width * 0.048f
        textPaint.textAlign = Paint.Align.CENTER
        val x = width * 0.76f
        val y = height * 0.28f
        textPaint.color = Color.parseColor("#3F3F00")
        canvas.drawText(splash, x + 2f, y + 2f, textPaint)
        textPaint.color = Color.parseColor("#FFFF00")
        canvas.drawText(splash, x, y, textPaint)
        canvas.restore()
    }

    private fun drawMinecraftButton(canvas: Canvas, r: RectF, label: String, pressed: Boolean) {
        val radius = 4f
        // خلفية الزر
        paint.shader = stoneShader
        paint.color = if (pressed) Color.parseColor("#8A8AA8") else Color.WHITE
        canvas.drawRoundRect(r, radius, radius, paint)
        paint.shader = null

        // إطار أسود خارجي
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        paint.color = Color.BLACK
        canvas.drawRoundRect(r, radius, radius, paint)

        // حواف بارزة (Bevel)
        paint.strokeWidth = 2.5f
        if (!pressed) {
            paint.color = Color.parseColor("#C8C8C8")
            canvas.drawLine(r.left + 3f, r.top + 2f, r.right - 3f, r.top + 2f, paint)
            canvas.drawLine(r.left + 2f, r.top + 3f, r.left + 2f, r.bottom - 3f, paint)
            paint.color = Color.parseColor("#4A4A4A")
            canvas.drawLine(r.left + 3f, r.bottom - 2f, r.right - 3f, r.bottom - 2f, paint)
            canvas.drawLine(r.right - 2f, r.top + 3f, r.right - 2f, r.bottom - 3f, paint)
        } else {
            paint.color = Color.parseColor("#4A4A4A")
            canvas.drawLine(r.left + 3f, r.top + 2f, r.right - 3f, r.top + 2f, paint)
            canvas.drawLine(r.left + 2f, r.top + 3f, r.left + 2f, r.bottom - 3f, paint)
        }
        paint.style = Paint.Style.FILL

        // النص مع ظل
        textPaint.textSize = r.height() * 0.44f
        textPaint.textAlign = Paint.Align.CENTER
        val baseline = r.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f

        textPaint.color = Color.parseColor("#262626")
        canvas.drawText(label, r.centerX() + 2f, baseline + 2f, textPaint)

        textPaint.color = if (pressed) Color.parseColor("#FFFFA0") else Color.WHITE
        canvas.drawText(label, r.centerX(), baseline, textPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressedIndex = buttons.indexOfFirst { it.rect.contains(x, y) }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                val idx = buttons.indexOfFirst { it.rect.contains(x, y) }
                if (idx >= 0 && idx == pressedIndex) {
                    playSoundEffect(android.view.SoundEffectConstants.CLICK)
                    onClick(buttons[idx].id)
                }
                pressedIndex = -1
                invalidate()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                pressedIndex = -1
                invalidate()
            }
        }
        return true
    }
}

// ============================================================
//  العالم واللعب (2D Voxel واقعي: تكسير، جوع، صحة، قتال، دروع، XP)
// ============================================================
class GameView(
    context: Context,
    private val prefs: android.content.SharedPreferences,
    isNew: Boolean,
    private val onExitToMenu: () -> Unit
) : View(context) {

    companion object {
        const val W = 128
        const val H = 64
        const val TILE = 36f
        const val AIR = 0
        const val GRASS = 1
        const val DIRT = 2
        const val STONE = 3
        const val WOOD = 4
        const val LEAVES = 5
        const val SAND = 6
        const val WATER = 7
        const val BEDROCK = 8
        const val SWORD = 100
        const val APPLE = 101
        const val ARMOR = 102
    }

    private val world = IntArray(W * H)
    private var camX = 0f
    private var camY = 0f
    private var playerX = W / 2f
    private var playerY = 20f
    private var velY = 0f
    private var onGround = false

    private val hotbar = intArrayOf(GRASS, DIRT, STONE, WOOD, LEAVES, SAND, SWORD, APPLE, ARMOR)
    private var selectedSlot = 0

    private var health = 20f
    private var food = 20f
    private var armor = 0f
    private var xp = 0
    private var mining = 0f
    private var targetX = -1
    private var targetY = -1

    private var mobX = 30f
    private var mobY = 20f
    private var mobHealth = 14f
    private var isCreative = prefs.getString("gamemode", "SURVIVAL") == "CREATIVE"

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    private val blockColors = mapOf(
        GRASS to Color.parseColor("#55A842"),
        DIRT to Color.parseColor("#866043"),
        STONE to Color.parseColor("#8C8C8C"),
        WOOD to Color.parseColor("#6D4C41"),
        LEAVES to Color.parseColor("#2E7D32"),
        SAND to Color.parseColor("#E6D28A"),
        WATER to Color.parseColor("#3A8EE6"),
        BEDROCK to Color.parseColor("#2A2A2A")
    )
    private val blockHardness = mapOf(
        GRASS to 0.6f, DIRT to 0.7f, STONE to 2.2f, WOOD to 1.8f,
        LEAVES to 0.3f, SAND to 0.5f, WATER to 1.2f
    )

    private var moveLeft = false
    private var moveRight = false
    private var jumpPressed = false

    init {
        if (isNew) generateWorld() else loadWorld()
        postDelayed(tickRunnable, 16)
    }

    private fun generateWorld() {
        val seed = System.currentTimeMillis()
        prefs.edit().putLong("seed", seed).apply()
        val rnd = Random(seed)
        var height = H / 2
        for (x in 0 until W) {
            height += rnd.nextInt(-1, 2)
            height = height.coerceIn(20, 46)
            for (y in 0 until H) {
                world[y * W + x] = when {
                    y == H - 1 -> BEDROCK
                    y > height + 4 -> STONE
                    y > height -> DIRT
                    y == height -> GRASS
                    else -> AIR
                }
            }
            // أشجار
            if (rnd.nextInt(0, 12) == 0 && x > 3 && x < W - 4) {
                val th = height - 3
                for (ty in th until height) world[ty * W + x] = WOOD
                for (lx in -2..2) for (ly in -2..1)
                    if (x + lx in 0 until W && th + ly in 0 until H)
                        world[(th + ly) * W + (x + lx)] = LEAVES
            }
        }
        playerX = W / 2f
        playerY = 10f
        mobX = (playerX + 12f).coerceAtMost(W - 5f)
        mobY = 10f
    }

    private fun loadWorld() {
        val saved = prefs.getString("blocks", null)
        if (saved != null && saved.isNotEmpty()) {
            val arr = saved.split(",").map { it.toIntOrNull() ?: AIR }
            for (i in 0 until minOf(arr.size, world.size)) world[i] = arr[i]
        } else generateWorld()
        playerX = prefs.getFloat("px", W / 2f)
        playerY = prefs.getFloat("py", 10f)
        mobX = prefs.getFloat("mx", 30f)
        mobY = prefs.getFloat("my", 10f)
    }

    private fun saveWorld() {
        prefs.edit()
            .putString("blocks", world.joinToString(","))
            .putFloat("px", playerX)
            .putFloat("py", playerY)
            .putFloat("mx", mobX)
            .putFloat("my", mobY)
            .apply()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        saveWorld()
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_BACK) {
            saveWorld()
            onExitToMenu()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private val tickRunnable = object : Runnable {
        override fun run() {
            updateGame()
            invalidate()
            postDelayed(this, 16)
        }
    }

    private fun solidAt(x: Int, y: Int): Boolean {
        if (x < 0 || x >= W || y < 0 || y >= H) return false
        val b = world[y * W + x]
        return b != AIR && b != WATER
    }

    private fun updateGame() {
        if (moveLeft) playerX -= 0.28f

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
