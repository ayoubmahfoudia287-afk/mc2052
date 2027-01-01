package com.mc2052.game

import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.*
import android.content.*
import android.graphics.*
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.Bundle
import android.view.*
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*
import kotlin.random.Random

// ================== الثوابت ==================
object C {
    const val WORLD_W = 2052
    const val WORLD_D = 2052
    const val CH = 80
    const val CS = 16

    const val AIR = 0
    const val GRASS = 1; const val DIRT = 2; const val STONE = 3; const val COBBLE = 4
    const val PLANKS = 5; const val LOG = 6; const val LEAVES = 7; const val SAND = 8
    const val WATER = 9; const val GLASS = 10; const val TORCH = 11; const val CRAFT = 12
    const val FURNACE = 13; const val BEDROCK = 14; const val COAL_ORE = 15
    const val IRON_ORE = 16; const val GOLD_ORE = 17; const val DIAMOND_ORE = 18
    const val SNOW = 19; const val GRAVEL = 20; const val OBSIDIAN = 21; const val BRICK = 22

    const val STICK = 100; const val COAL = 101; const val IRON_INGOT = 102
    const val GOLD_INGOT = 103; const val DIAMOND = 104; const val APPLE = 105
    const val BREAD = 106; const val RAW_MEAT = 107; const val COOKED_MEAT = 108

    const val W_PICK = 110; const val S_PICK = 111; const val I_PICK = 112; const val D_PICK = 113
    const val W_SWORD = 114; const val S_SWORD = 115; const val I_SWORD = 116; const val D_SWORD = 117
    const val W_AXE = 118; const val S_AXE = 119; const val I_AXE = 120; const val D_AXE = 121

    const val L_HELM = 130; const val L_CHEST = 131; const val L_LEGS = 132; const val L_BOOTS = 133
    const val I_HELM = 134; const val I_CHEST = 135; const val I_LEGS = 136; const val I_BOOTS = 137
    const val D_HELM = 138; const val D_CHEST = 139; const val D_LEGS = 140; const val D_BOOTS = 141

    const val UUID_NAME = "00001101-0000-1000-8000-00805F9B34FB"

    val SOLID = HashSet<Int>().apply {
        addAll(listOf(GRASS,DIRT,STONE,COBBLE,PLANKS,LOG,LEAVES,SAND,GLASS,TORCH,CRAFT,FURNACE,BEDROCK,COAL_ORE,IRON_ORE,GOLD_ORE,DIAMOND_ORE,SNOW,GRAVEL,OBSIDIAN,BRICK))
    }
}

data class Slot(val id: Int = 0, var count: Int = 0, var dur: Int = 0) {
    fun maxStack() = if (id in 110..141) 1 else 64
    fun copy() = Slot(id, count, dur)
}

// ================== MainActivity ==================
class MainActivity : Activity() {
    private lateinit var prefs: SharedPreferences
    private var game: GLGame? = null
    private var bt: BluetoothServer? = null
    private var client: BluetoothSocket? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("mc2052", Context.MODE_PRIVATE)
        showMenu()
    }

    private fun showMenu() {
        setContentView(MenuView(this, prefs,
            onPlay = { startGame() },
            onMode = {
                val m = if (prefs.getString("mode","SURVIVAL")=="SURVIVAL") "CREATIVE" else "SURVIVAL"
                prefs.edit().putString("mode", m).apply()
                Toast.makeText(this, "الوضع: $m", Toast.LENGTH_SHORT).show()
            },
            onInvite = { inviteFriend() },
            onJoin = { joinDialog() },
            onQuit = { finish() }
        ))
    }

    private fun startGame() {
        val gl = GLGame(this, prefs)
        game = gl
        val root = FrameLayout(this)
        root.addView(gl)
        val hud = HudView(this, gl, onBack = { saveAndMenu() }, onCraft = { showCraftDialog() }, onInvite = { inviteFriend() })
        root.addView(hud)
        gl.hud = hud
        setContentView(root)
        if (bt == null) {
            try {
                bt = BluetoothServer(prefs, onEdit = { x,y,z,id -> game?.applyRemoteEdit(x,y,z,id) })
                bt?.start()
            } catch (_: Exception) {}
        }
    }

    private fun saveAndMenu() {
        game?.save()
        try { bt?.stop(); bt = null } catch (_: Exception) {}
        try { client?.close(); client = null } catch (_: Exception) {}
        showMenu()
    }

    private fun inviteFriend() {
        val adapter = BluetoothAdapter.getDefaultAdapter()
        val mac = try { adapter?.address ?: "" } catch (_: Exception) { "" }
        val seed = prefs.getLong("seed", 2052L)
        val code = "MC2052_INVITE|seed=$seed|mac=$mac|uuid=${C.UUID_NAME}"
        AlertDialog.Builder(this)
            .setTitle("دعوة صديق (بلوتوث)")
            .setMessage("كود الغرفة:\n$code")
            .setPositiveButton("إرسال") { _, _ ->
                try {
                    val i = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "دعوة عالم MC2052")
                        putExtra(Intent.EXTRA_TEXT, code)
                    }
                    startActivity(Intent.createChooser(i, "اختر البلوتوث"))
                } catch (_: Exception) {}
            }
            .setNegativeButton("إغلاق", null).show()
    }

    private fun joinDialog() {
        val ed = EditText(this).apply { hint = "الصق كود الدعوة MC2052_INVITE|..." }
        AlertDialog.Builder(this)
            .setTitle("انضم لصديق")
            .setView(ed)
            .setPositiveButton("دخول") { _, _ ->
                val txt = ed.text.toString()
                if (txt.startsWith("MC2052_INVITE")) {
                    val seed = Regex("seed=(-?\\d+)").find(txt)?.groupValues?.get(1)?.toLongOrNull() ?: 2052L
                    val mac = Regex("mac=([0-9A-Fa-f:]+)").find(txt)?.groupValues?.get(1)
                    prefs.edit().putLong("seed", seed).apply()
                    if (mac != null && mac.isNotEmpty()) connectClient(mac, seed) else startGame()
                } else Toast.makeText(this,"كود غير صالح",Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null).show()
    }

    private fun connectClient(mac: String, seed: Long) {
        Toast.makeText(this, "جاري الاتصال بالهوست...", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val adapter = BluetoothAdapter.getDefaultAdapter() ?: return@Thread
                val dev = adapter.getRemoteDevice(mac)
                val sock = dev.createRfcommSocketToServiceRecord(UUID.fromString(C.UUID_NAME))
                sock.connect()
                client = sock
                val br = BufferedReader(InputStreamReader(sock.inputStream))
                val first = br.readLine()
                if (first != null && first.startsWith("SEED|")) {
                    val s = first.split("|")[1].toLongOrNull() ?: seed
                    prefs.edit().putLong("seed", s).apply()
                }
                runOnUiThread { startGame() }
                while (true) {
                    val line = br.readLine() ?: break
                    if (line.startsWith("BLK|")) {
                        val p = line.split("|")
                        if (p.size >= 5) {
                            val x=p[1].toInt(); val y=p[2].toInt(); val z=p[3].toInt(); val id=p[4].toInt()
                            runOnUiThread { game?.applyRemoteEdit(x,y,z,id) }
                        }
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "فشل الاتصال: ${e.message}", Toast.LENGTH_SHORT).show() }
            }
        }.start()
    }

    private fun showCraftDialog() {
        val g = game ?: return
        val recipes = listOf(
            Triple("ألواح خشب x4 (تحتاج جذع)", mapOf(C.LOG to 1), Pair(C.PLANKS, 4)),
            Triple("عصي x4 (تحتاج ألواح)", mapOf(C.PLANKS to 1), Pair(C.STICK, 4)),
            Triple("طاولة صناعة (4 ألواح)", mapOf(C.PLANKS to 4), Pair(C.CRAFT, 1)),
            Triple("فرن (8 حجر)", mapOf(C.COBBLE to 8), Pair(C.FURNACE, 1)),
            Triple("شعلة x4 (فحم+عصي)", mapOf(C.COAL to 1, C.STICK to 1), Pair(C.TORCH, 4)),
            Triple("فأس حجر (3 حجر+2 عصي)", mapOf(C.COBBLE to 3, C.STICK to 2), Pair(C.S_PICK, 1)),
            Triple("سيف حجر (2 حجر+1 عصا)", mapOf(C.COBBLE to 2, C.STICK to 1), Pair(C.S_SWORD, 1)),
            Triple("صهر حديد (خام->سبيكة)", mapOf(C.IRON_ORE to 1), Pair(C.IRON_INGOT, 1)),
            Triple("فأس حديد (3 سبائك+2 عصي)", mapOf(C.IRON_INGOT to 3, C.STICK to 2), Pair(C.I_PICK, 1)),
            Triple("سيف حديد (2 سبائك+1 عصا)", mapOf(C.IRON_INGOT to 2, C.STICK to 1), Pair(C.I_SWORD, 1)),
            Triple("فأس ألماس (3 ألماس+2 عصي)", mapOf(C.DIAMOND to 3, C.STICK to 2), Pair(C.D_PICK, 1)),
            Triple("سيف ألماس (2 ألماس+1 عصا)", mapOf(C.DIAMOND to 2, C.STICK to 1), Pair(C.D_SWORD, 1)),
            Triple("درع حديد (8 سبائك)", mapOf(C.IRON_INGOT to 8), Pair(C.I_CHEST, 1)),
            Triple("خوذة حديد (5 سبائك)", mapOf(C.IRON_INGOT to 5), Pair(C.I_HELM, 1)),
            Triple("درع ألماس (8 ألماس)", mapOf(C.DIAMOND to 8), Pair(C.D_CHEST, 1)),
            Triple("خوذة ألماس (5 ألماس)", mapOf(C.DIAMOND to 5), Pair(C.D_HELM, 1)),
            Triple("لحم مشوي (لحم نيء)", mapOf(C.RAW_MEAT to 1), Pair(C.COOKED_MEAT, 1)),
            Triple("خبز (تفاحتان)", mapOf(C.APPLE to 2), Pair(C.BREAD, 1))
        )
        val names = recipes.map { it.first }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("الصناعة")
            .setItems(names) { _, which ->
                val (title, need, out) = recipes[which]
                if (g.craft(need, out)) Toast.makeText(this, "تم صنع: $title", Toast.LENGTH_SHORT).show()
                else Toast.makeText(this, "المواد غير كافية", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إغلاق", null).show()
    }
}

// ================== شاشة البداية مثل ماين كرافت ==================
class MenuView(
    ctx: Context, private val prefs: SharedPreferences,
    val onPlay: () -> Unit, val onMode: () -> Unit,
    val onInvite: () -> Unit, val onJoin: () -> Unit, val onQuit: () -> Unit
) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    private val dirtShader = BitmapShader(makeTile(0x79553A, 0x866043, 0x6B4A30), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    private val stoneShader = BitmapShader(makeTile(0x707070, 0x7A7A7A, 0x666666), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    private val labels = arrayOf("لعب فردي (3D)", "دعوة صديق (بلوتوث)", "انضم بالكود", "تغيير الوضع", "خروج")
    private val rects = Array(5) { RectF() }
    private var pressed = -1
    private var modeText = prefs.getString("mode", "SURVIVAL") ?: "SURVIVAL"

    private fun makeTile(c1: Int, c2: Int, c3: Int): Bitmap {
        val b = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        val r = Random(2052)
        val cs = intArrayOf(c1, c2, c3)
        for (y in 0..31) for (x in 0..31) b.setPixel(x, y, cs[r.nextInt(3)])
        return b
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val bw = minOf(w * 0.74f, 520f)
        val bh = minOf(h * 0.075f, 54f).coerceAtLeast(38f)
        val gap = bh * 0.26f
        val top = h * 0.42f
        val left = (w - bw) / 2f
        for (i in 0..4) rects[i].set(left, top + i * (bh + gap), left + bw, top + i * (bh + gap) + bh)
    }

    override fun onDraw(c: Canvas) {
        paint.shader = dirtShader
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        c.drawColor(Color.argb(95, 0, 0, 0))

        tp.textSize = width * 0.15f
        for (dx in intArrayOf(-4, 4)) for (dy in intArrayOf(-4, 4)) {
            tp.color = Color.parseColor("#1B1B1B")
            c.drawText("MC2052 3D", width / 2f + dx, height * 0.20f + dy, tp)
        }
        tp.color = Color.parseColor("#C2C2C2")
        c.drawText("MC2052 3D", width / 2f, height * 0.20f, tp)

        c.save()
        c.rotate(-15f, width * 0.76f, height * 0.27f)
        tp.textSize = width * 0.045f
        tp.color = Color.YELLOW
        c.drawText("عالم 2052×2052!", width * 0.76f, height * 0.27f, tp)
        c.restore()

        for (i in 0..4) {
            val r = rects[i]
            paint.shader = stoneShader
            paint.color = if (i == pressed) Color.parseColor("#9B9BD0") else Color.WHITE
            c.drawRoundRect(r, 4f, 4f, paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 3f; paint.color = Color.BLACK
            c.drawRoundRect(r, 4f, 4f, paint); paint.style = Paint.Style.FILL
            tp.textSize = r.height() * 0.42f
            tp.color = Color.parseColor("#202020")
            c.drawText(labels[i], r.centerX() + 2f, r.centerY() + tp.textSize / 3f + 2f, tp)
            tp.color = if (i == pressed) Color.YELLOW else Color.WHITE
            c.drawText(labels[i], r.centerX(), r.centerY() + tp.textSize / 3f, tp)
        }

        tp.textSize = width * 0.034f; tp.color = Color.WHITE; tp.textAlign = Paint.Align.LEFT
        c.drawText("Mode: $modeText", 16f, height - 16f, tp)
        tp.textAlign = Paint.Align.RIGHT
        c.drawText("Realistic 3D", width - 16f, height - 16f, tp)
        tp.textAlign = Paint.Align.CENTER
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { pressed = (0..4).firstOrNull { rects[it].contains(e.x, e.y) } ?: -1; invalidate() }
            MotionEvent.ACTION_UP -> {
                val up = (0..4).firstOrNull { rects[it].contains(e.x, e.y) } ?: -1
                if (up >= 0 && up == pressed) {
                    when (up) {
                        0 -> onPlay(); 1 -> onInvite(); 2 -> onJoin()
                        3 -> { onMode(); modeText = if (modeText=="SURVIVAL") "CREATIVE" else "SURVIVAL"; invalidate() }
                        4 -> onQuit()
                    }
                }
                pressed = -1; invalidate()
            }
        }
        return true
    }
}

// ================== HUD والأزرار ==================
class HudView(
    ctx: Context, val gl: GLGame,
    val onBack: () -> Unit, val onCraft: () -> Unit, val onInvite: () -> Unit
) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    private var joyId = -1; private var lookId = -1; private var mineId = -1
    private var lastLookX = 0f; private var lastLookY = 0f
    private val btnMine = RectF(); private val btnPlace = RectF()
    private val btnJump = RectF(); private val btnFly = RectF()
    private val btnCraft = RectF(); private val btnBack = RectF(); private val btnInvite = RectF()

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val bw = w * 0.15f
        btnMine.set(w - bw*1.1f, h*0.42f, w - bw*0.1f, h*0.42f + bw)
        btnPlace.set(w - bw*2.25f, h*0.42f, w - bw*1.25f, h*0.42f + bw)
        btnJump.set(w - bw*1.2f, h*0.62f, w - bw*0.2f, h*0.62f + bw)
        btnFly.set(w - bw*2.3f, h*0.62f, w - bw*1.3f, h*0.62f + bw)
        btnCraft.set(10f, h*0.16f, 10f + bw*1.4f, h*0.16f + bw*0.65f)
        btnBack.set(10f, 10f, bw*1.5f, 60f)
        btnInvite.set(bw*1.65f, 10f, bw*3.15f, 60f)
    }

    override fun onDraw(c: Canvas) {
        paint.color = Color.WHITE; paint.strokeWidth = 2.5f
        c.drawLine(width/2f-14f, height/2f, width/2f+14f, height/2f, paint)
        c.drawLine(width/2f, height/2f-14f, width/2f, height/2f+14f, paint)

        drawBtn(c, btnMine, "تكسير/هجوم")
        drawBtn(c, btnPlace, "وضع/استخدام")
        drawBtn(c, btnJump, "قفز")
        drawBtn(c, btnFly, if (gl.flying) "نزول/طيران" else "طيران")
        drawBtn(c, btnCraft, "صناعة")
        drawBtn(c, btnBack, "قائمة")
        drawBtn(c, btnInvite, "دعوة")

        // الصحة
        paint.color = Color.parseColor("#D32F2F")
        c.drawRect(20f, 74f, 20f + (gl.health/20f)*150f, 88f, paint)
        // الجوع
        paint.color = Color.parseColor("#F57C00")
        c.drawRect(width - 170f, 74f, width - 20f - (1f - gl.food/20f)*150f, 88f, paint)
        // الدروع
        paint.color = Color.parseColor("#90A4AE")
        c.drawRect(20f, 94f, 20f + (gl.armorPoints/20f)*150f, 102f, paint)
        // XP
        paint.color = Color.parseColor("#43A047")
        c.drawRect(20f, 108f, 20f + (gl.xp % 100) * 1.5f, 115f, paint)
        tp.textSize = 22f; tp.color = Color.WHITE
        c.drawText("XP ${gl.xp} Lv${gl.level}", width/2f, 102f, tp)

        // Hotbar 9
        val s = width / 9f
        val hy = height - s - 6f
        for (i in 0..8) {
            paint.color = if (i == gl.sel) Color.argb(220, 70, 70, 70) else Color.argb(150, 0, 0, 0)
            c.drawRect(i*s, hy, (i+1)*s, hy+s, paint)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = if (i==gl.sel) 3f else 1.5f
            paint.color = if (i==gl.sel) Color.WHITE else Color.GRAY
            c.drawRect(i*s, hy, (i+1)*s, hy+s, paint); paint.style = Paint.Style.FILL
            val sl = synchronized(gl.slots) { gl.slots[i].copy() }
            if (sl.id != 0) {
                paint.color = if (sl.id < 100) blockColor(sl.id) else itemColor(sl.id)
                c.drawRect(i*s+8f, hy+8f, (i+1)*s-8f, hy+s-8f, paint)
                if (sl.count > 1) {
                    tp.textSize = 18f; tp.color = Color.WHITE; tp.textAlign = Paint.Align.RIGHT
                    c.drawText(sl.count.toString(), (i+1)*s-4f, hy+s-4f, tp)
                    tp.textAlign = Paint.Align.CENTER
                }
            }
        }

        if (gl.mining > 0f) {
            paint.color = Color.WHITE
            c.drawRect(width/2f - 80f, height/2f + 30f, width/2f - 80f + 160f * gl.mining.coerceIn(0f,1f), height/2f + 38f, paint)
        }
    }

    private fun drawBtn(c: Canvas, r: RectF, txt: String) {
        paint.color = Color.argb(145, 0, 0, 0)
        c.drawRoundRect(r, 8f, 8f, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f; paint.color = Color.WHITE
        c.drawRoundRect(r, 8f, 8f, paint); paint.style = Paint.Style.FILL
        tp.textSize = minOf(r.width()*0.22f, 26f).coerceAtLeast(12f)
        tp.color = Color.WHITE
        c.drawText(txt, r.centerX(), r.centerY() + tp.textSize/3f, tp)
    }

    private fun blockColor(id: Int): Int = when (id) {
        C.GRASS -> 0xFF55A842.toInt(); C.DIRT -> 0xFF866043.toInt(); C.STONE -> 0xFF8C8C8C.toInt()
        C.COBBLE -> 0xFF777777.toInt(); C.PLANKS -> 0xFFB88A4A.toInt(); C.LOG -> 0xFF6D4C41.toInt()
        C.LEAVES -> 0xFF2E7D32.toInt(); C.SAND -> 0xFFE6D28A.toInt(); C.WATER -> 0xFF3A8EE6.toInt()
        C.GLASS -> 0xFFB0E0E6.toInt(); C.TORCH -> 0xFFFFD54F.toInt(); C.CRAFT -> 0xFF9C6B3F.toInt()
        C.FURNACE -> 0xFF707070.toInt(); C.BEDROCK -> 0xFF2A2A2A.toInt(); C.COAL_ORE -> 0xFF333333.toInt()
        C.IRON_ORE -> 0xFFD8AF93.toInt(); C.GOLD_ORE -> 0xFFFFD700.toInt(); C.DIAMOND_ORE -> 0xFF4DD0E1.toInt()
        C.SNOW -> 0xFFFFFFFF.toInt(); C.GRAVEL -> 0xFF888888.toInt(); C.OBSIDIAN -> 0xFF1A1A2E.toInt()
        C.BRICK -> 0xFFA52A2A.toInt(); else -> 0xFF888888.toInt()
    }

    private fun itemColor(id: Int): Int = when (id) {
        C.APPLE, C.BREAD, C.RAW_MEAT, C.COOKED_MEAT -> 0xFFE53935.toInt()
        C.COAL -> 0xFF333333.toInt(); C.IRON_INGOT -> 0xFFD8D8D8.toInt(); C.GOLD_INGOT -> 0xFFFFD700.toInt()
        C.DIAMOND -> 0xFF00E5FF.toInt(); C.STICK -> 0xFF8D6E63.toInt()
               in 110..141 -> 0xFF00BFA5.toInt(); else -> 0xFFCCCCCC.toInt()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val s = width / 9f
        val hy = height - s - 6f
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = e.actionIndex
                val pid = e.getPointerId(idx)
                val x = e.getX(idx); val y = e.getY(idx)
                if (y >= hy) { gl.sel = (x / s).toInt().coerceIn(0, 8); invalidate(); return true }
                if (btnMine.contains(x,y)) { gl.miningHeld = true; mineId = pid; return true }
                if (btnPlace.contains(x,y)) { gl.placeOrUse(); return true }
                if (btnJump.contains(x,y)) { gl.jumpPressed = true; return true }
                if (btnFly.contains(x,y)) { gl.toggleFly(); return true }
                if (btnCraft.contains(x,y)) { onCraft(); return true }
                if (btnBack.contains(x,y)) { onBack(); return true }
                if (btnInvite.contains(x,y)) { onInvite(); return true }
                if (x < width * 0.42f && y > height * 0.35f) {
                    joyId = pid
                    gl.joyX = ((x - width*0.18f) / (width*0.15f)).coerceIn(-1f,1f)
                    gl.joyZ = ((y - height*0.72f) / (height*0.18f)).coerceIn(-1f,1f)
                } else {
                    lookId = pid; lastLookX = x; lastLookY = y
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (joyId >= 0) {
                    val i = e.findPointerIndex(joyId)
                    if (i >= 0) {
                        val px = e.getX(i); val py = e.getY(i)
                        gl.joyX = ((px - width*0.18f) / (width*0.15f)).coerceIn(-1f,1f)
                        gl.joyZ = ((py - height*0.72f) / (height*0.18f)).coerceIn(-1f,1f)
                    }
                }
                if (lookId >= 0) {
                    val i = e.findPointerIndex(lookId)
                    if (i >= 0) {
                        val px = e.getX(i); val py = e.getY(i)
                        gl.yaw -= (px - lastLookX) * 0.35f
                        gl.pitch = (gl.pitch - (py - lastLookY) * 0.35f).coerceIn(-89f, 89f)
                        lastLookX = px; lastLookY = py
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                val idx = e.actionIndex
                val pid = if (idx in 0 until e.pointerCount) e.getPointerId(idx) else -1
                if (pid == joyId || e.actionMasked == MotionEvent.ACTION_CANCEL) { joyId = -1; gl.joyX = 0f; gl.joyZ = 0f }
                if (pid == lookId || e.actionMasked == MotionEvent.ACTION_CANCEL) lookId = -1
                if (pid == mineId || e.actionMasked == MotionEvent.ACTION_CANCEL) { mineId = -1; gl.miningHeld = false }
            }
        }
        return true
    }
}

// ================== Chunk ==================
class Chunk(val cx: Int, val cz: Int) {
    val blocks = ByteArray(C.CS * C.CS * C.CH)
    var buffer: FloatBuffer? = null
    var vcount = 0
    var dirty = true
    fun idx(x: Int, y: Int, z: Int) = (y * C.CS + z) * C.CS + x
    fun get(x: Int, y: Int, z: Int): Int = blocks[idx(x,y,z)].toInt() and 0xFF
    fun set(x: Int, y: Int, z: Int, id: Int) { blocks[idx(x,y,z)] = id.toByte(); dirty = true }
}

// ================== محرك اللعبة 3D ==================
class GLGame(ctx: Context, val prefs: SharedPreferences) : GLSurfaceView(ctx), GLSurfaceView.Renderer {
    var hud: HudView? = null
    @Volatile var seed: Long = prefs.getLong("seed", 2052L)
    @Volatile var px = 1026f; @Volatile var py = 60f; @Volatile var pz = 1026f
    @Volatile var vx = 0f; @Volatile var vy = 0f; @Volatile var vz = 0f
    @Volatile var yaw = 0f; @Volatile var pitch = 0f
    @Volatile var onGround = false
    @Volatile var flying = false
    @Volatile var joyX = 0f; @Volatile var joyZ = 0f
    @Volatile var jumpPressed = false
    @Volatile var miningHeld = false
    @Volatile var mining = 0f
    @Volatile var sel = 0
    @Volatile var health = 20f
    @Volatile var food = 20f
    @Volatile var armorPoints = 0f
    @Volatile var xp = 0
    @Volatile var level = 0
    @Volatile var mode = prefs.getString("mode", "SURVIVAL") ?: "SURVIVAL"
    val slots = Array(9) { Slot() }

    private val edits = ConcurrentHashMap<Long, Int>()
    private val chunks = ConcurrentHashMap<Long, Chunk>()
    private val mobs = ArrayList<Mob>()

    private var prog = 0; private var uMVP = 0
    private var aPos = 0; private var aUV = 0; private var aLight = 0
    private var atlasTex = 0
    private var lastTime = System.nanoTime()
    private var targetX = -1; private var targetY = -1; private var targetZ = -1
    private var placeX = -1; private var placeY = -1; private var placeZ = -1
    private var targetMob: Mob? = null
    private var attackCd = 0f

    private var tmpVerts = FloatArray(150000)
    private var entVerts = FloatArray(8192)

    data class Mob(var x: Float, var y: Float, var z: Float, var hp: Float, var vy: Float = 0f)

    init {
        setEGLContextClientVersion(2)
        setRenderer(this)
        renderMode = RENDERMODE_CONTINUOUSLY
        loadState()
        if (prefs.getString("slots", null) == null) {
            synchronized(slots) {
                slots[0] = Slot(C.GRASS, 64)
                slots[1] = Slot(C.DIRT, 64)
                slots[2] = Slot(C.STONE, 64)
                slots[3] = Slot(C.PLANKS, 64)
                slots[4] = Slot(C.TORCH, 32)
                slots[5] = Slot(C.APPLE, 8)
                slots[6] = Slot(C.COOKED_MEAT, 8)
                slots[7] = Slot(C.S_SWORD, 1, 132)
                slots[8] = Slot(C.S_PICK, 1, 132)
            }
        }
        val th = terrainHeight(px.toInt(), pz.toInt())
        if (py < th + 1f || py > th + 20f) py = th + 2.5f
    }

    private fun ckey(cx: Int, cz: Int) = (cx.toLong() shl 32) or (cz.toLong() and 0xFFFFFFFFL)
    private fun bkey(x: Int, y: Int, z: Int) = ((x.toLong() and 0xFFF) shl 19) or ((z.toLong() and 0xFFF) shl 7) or (y.toLong() and 0x7F)

    private fun hash2(x: Int, z: Int): Float {
        var h = seed xor (x * 374761393L) xor (z * 668265263L)
        h = (h xor (h shr 13)) * 1274126177L
        return ((h and 0xFFFF).toFloat() / 65535f) * 2f - 1f
    }

    private fun terrainHeight(x: Int, z: Int): Int {
        val cont = sin(x * 0.008) * cos(z * 0.008) * 8f
        val hills = sin(x * 0.04 + z * 0.03) * 5f + cos(z * 0.05 - x * 0.02) * 4f
        val ridge = abs(sin(x * 0.015) + cos(z * 0.015)) * 10f
        val n = hash2(x / 8, z / 8) * 3f
        return (24 + cont + hills + ridge + n).toInt().coerceIn(8, 68)
    }

    private fun generateChunk(c: Chunk) {
        val cx = c.cx; val cz = c.cz
        val rnd = Random(seed xor (cx * 31L) xor (cz * 17L))
        for (lz in 0 until C.CS) for (lx in 0 until C.CS) {
            val wx = cx * C.CS + lx; val wz = cz * C.CS + lz
            val h = terrainHeight(wx, wz)
            val biome = sin(wx * 0.004) + cos(wz * 0.004)
            for (y in 0 until C.CH) {
                val id = when {
                    y == 0 -> C.BEDROCK
                    y > h + 4 -> C.STONE
                    y > h -> C.DIRT
                    y == h -> if (h <= 25) C.SAND else if (biome > 0.9f) C.SAND else if (h > 52) C.SNOW else C.GRASS
                    y >= 24 && y > h -> C.WATER
                    else -> C.AIR
                }
                c.set(lx, y, lz, id)
            }
            if (rnd.nextInt(100) < 5) {
                val cy = 12 + rnd.nextInt(20)
                for (dy in -1..1) for (dx in -1..1) for (dz in -1..1) {
                    val x = lx+dx; val z = lz+dz; val y = cy+dy
                    if (x in 0 until C.CS && z in 0 until C.CS && y in 2..h-2) c.set(x, y, z, C.AIR)
                }
            }
            for (y in 2 until minOf(h, 42)) {
                val r = rnd.nextInt(250)
                if (r < 4) c.set(lx, y, lz, C.COAL_ORE)
                else if (r < 6 && y < 32) c.set(lx, y, lz, C.IRON_ORE)
                else if (r < 7 && y < 18) c.set(lx, y, lz, C.GOLD_ORE)
                else if (r < 8 && y < 12) c.set(lx, y, lz, C.DIAMOND_ORE)
            }
            if (h > 25 && h < 52 && rnd.nextInt(100) < 5 && biome > -0.2f) {
                for (ty in h+1..minOf(h+4, C.CH-2)) c.set(lx, ty, lz, C.LOG)
                for (dy in 0..2) for (dx in -2..2) for (dz in -2..2) {
                    val x = lx+dx; val y = h+4+dy; val z = lz+dz
                    if (x in 0 until C.CS && z in 0 until C.CS && y in 0 until C.CH && abs(dx)+abs(dz) <= 3)
                        if (c.get(x,y,z) == C.AIR) c.set(x, y, z, C.LEAVES)
                }
            }
        }
        val x0 = cx * C.CS; val z0 = cz * C.CS
        for (y in 0 until C.CH) for (lz in 0 until C.CS) for (lx in 0 until C.CS) {
            edits[bkey(x0+lx, y, z0+lz)]?.let { c.set(lx, y, lz, it) }
        }
        c.dirty = true
        chunks[ckey(cx-1, cz)]?.dirty = true
        chunks[ckey(cx+1, cz)]?.dirty = true
        chunks[ckey(cx, cz-1)]?.dirty = true
        chunks[ckey(cx, cz+1)]?.dirty = true
    }

    private fun getChunk(cx: Int, cz: Int): Chunk {
        val k = ckey(cx, cz)
        var c = chunks[k]
        if (c == null) {
            c = Chunk(cx, cz); generateChunk(c); chunks[k] = c
        }
        return c
    }

    fun getBlock(x: Int, y: Int, z: Int): Int {
        if (x !in 0 until C.WORLD_W || z !in 0 until C.WORLD_D || y !in 0 until C.CH) return C.AIR
        val c = chunks[ckey(x shr 4, z shr 4)] ?: return 0
        return c.get(x and 15, y, z and 15)
    }

    fun setBlockLocal(x: Int, y: Int, z: Int, id: Int) {
        if (x !in 0 until C.WORLD_W || z !in 0 until C.WORLD_D || y !in 0 until C.CH) return
        val cx = x shr 4; val cz = z shr 4
        val c = getChunk(cx, cz)
        c.set(x and 15, y, z and 15, id)
        edits[bkey(x,y,z)] = id
        val lx = x and 15; val lz = z and 15
        if (lx == 0) chunks[ckey(cx-1, cz)]?.dirty = true
        if (lx == 15) chunks[ckey(cx+1, cz)]?.dirty = true
        if (lz == 0) chunks[ckey(cx, cz-1)]?.dirty = true
        if (lz == 15) chunks[ckey(cx, cz+1)]?.dirty = true
    }

    fun applyRemoteEdit(x: Int, y: Int, z: Int, id: Int) { queueEvent { setBlockLocal(x, y, z, id) } }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.45f, 0.65f, 0.9f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        val vs = """
            uniform mat4 uMVP;
            attribute vec3 aPos;
            attribute vec2 aUV;
            attribute float aLight;
            varying vec2 vUV;
            varying float vLight;
            varying float vDist;
            void main() {
                gl_Position = uMVP * vec4(aPos, 1.0);
                vUV = aUV; vLight = aLight; vDist = length(gl_Position.xyz);
            }
        """.trimIndent()
        val fs = """
            precision mediump float;
            uniform sampler2D uTex;
            varying vec2 vUV;
            varying float vLight;
            varying float vDist;
            void main() {
                vec4 c = texture2D(uTex, vUV) * vLight;
                float fog = clamp((vDist - 28.0) / 28.0, 0.0, 0.85);
                gl_FragColor = mix(c, vec4(0.45, 0.65, 0.9, 1.0), fog);
            }
        """.trimIndent()
        val vsh = compile(GLES20.GL_VERTEX_SHADER, vs)
        val fsh = compile(GLES20.GL_FRAGMENT_SHADER, fs)
        prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vsh); GLES20.glAttachShader(prog, fsh); GLES20.glLinkProgram(prog)
        uMVP = GLES20.glGetUniformLocation(prog, "uMVP")
        aPos = GLES20.glGetAttribLocation(prog, "aPos")
        aUV = GLES20.glGetAttribLocation(prog, "aUV")
        aLight = GLES20.glGetAttribLocation(prog, "aLight")

        atlasTex = createAtlas()
        mobs.clear()
        spawnMob()
        spawnMob()
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type); GLES20.glShaderSource(s, src); GLES20.glCompileShader(s); return s
    }

    private fun createAtlas(): Int {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint()
        p.style = Paint.Style.FILL
        c.drawColor(Color.TRANSPARENT)

        for (id in 0..22) {
            if (id == C.AIR) continue
            val tx = (id % 16) * 16; val ty = (id / 16) * 16
            val base = when (id) {
                C.GRASS -> 0xFF4CAF50.toInt(); C.DIRT -> 0xFF866043.toInt()
                C.STONE -> 0xFF888888.toInt(); C.COBBLE -> 0xFF707070.toInt()
                C.PLANKS -> 0xFFB88A4A.toInt(); C.LOG -> 0xFF6D4C41.toInt()
                C.LEAVES -> 0xFF2E7D32.toInt(); C.SAND -> 0xFFE6D28A.toInt()
                C.WATER -> 0xFF3A8EE6.toInt(); C.GLASS -> 0xFFB0E0E6.toInt()
                C.TORCH -> 0xFFFFD54F.toInt(); C.CRAFT -> 0xFF9C6B3F.toInt()
                C.FURNACE -> 0xFF707070.toInt(); C.BEDROCK -> 0xFF2A2A2A.toInt()
                C.COAL_ORE -> 0xFF555555.toInt(); C.IRON_ORE -> 0xFFB09080.toInt()
                C.GOLD_ORE -> 0xFFD4AF37.toInt(); C.DIAMOND_ORE -> 0xFF4DD0E1.toInt()
                C.SNOW -> 0xFFF5F5F5.toInt(); C.GRAVEL -> 0xFF777777.toInt()
                C.OBSIDIAN -> 0xFF1A1A2E.toInt(); C.BRICK -> 0xFFA52A2A.toInt()
                else -> 0xFFCCCCCC.toInt()
            }
            val rnd = Random(id * 777)
            for (y in 0..15) for (x in 0..15) {
                val delta = rnd.nextInt(-18, 19)
                val r = ((base shr 16 and 0xFF) + delta).coerceIn(0,255)
                val g = ((base shr 8 and 0xFF) + delta).coerceIn(0,255)
                val b = ((base and 0xFF) + delta).coerceIn(0,255)
                p.color = Color.rgb(r,g,b)
                c.drawRect((tx+x).toFloat(), (ty+y).toFloat(), (tx+x+1).toFloat(), (ty+y+1).toFloat(), p)
            }
            if (id == C.GRASS) {
                p.color = 0xFF3E8E41.toInt()
                for (x in 0..15) for (y in 0..3) c.drawRect((tx+x).toFloat(), (ty+y).toFloat(), (tx+x+1).toFloat(), (ty+y+1).toFloat(), p)
            }
            if (id in listOf(C.COAL_ORE, C.IRON_ORE, C.GOLD_ORE, C.DIAMOND_ORE)) {
                val speck = when(id) { C.COAL_ORE -> 0xFF111111.toInt(); C.IRON_ORE -> 0xFFD8C0B0.toInt(); C.GOLD_ORE -> 0xFFFFFF00.toInt(); else -> 0xFF00FFFF.toInt() }
                p.color = speck
                for (i in 0..15) {
                    val sx = rnd.nextInt(16); val sy = rnd.nextInt(16)
                    c.drawRect((tx+sx).toFloat(), (ty+sy).toFloat(), (tx+sx+2).toFloat(), (ty+sy+2).toFloat(), p)
                }
            }
        }

        // Tile 23: زومبي
        val zx = (23 % 16) * 16; val zy = (23 / 16) * 16
        p.color = 0xFF3E8E3E.toInt()
        c.drawRect(zx.toFloat(), zy.toFloat(), (zx+16).toFloat(), (zy+16).toFloat(), p)
        p.color = 0xFF111111.toInt()
        c.drawRect((zx+3).toFloat(), (zy+5).toFloat(), (zx+6).toFloat(), (zy+8).toFloat(), p)
        c.drawRect((zx+10).toFloat(), (zy+5).toFloat(), (zx+13).toFloat(), (zy+8).toFloat(), p)

        // Tile 24: إطار تحديد البلوك
        val ox = (24 % 16) * 16; val oy = (24 / 16) * 16
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2f
        p.color = Color.WHITE
        c.drawRect((ox+1).toFloat(), (oy+1).toFloat(), (ox+15).toFloat(), (oy+15).toFloat(), p)

        val tex = IntArray(1)
        GLES20.glGenTextures(1, tex, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        bmp.recycle()
        return tex[0]
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) { GLES20.glViewport(0, 0, w, h) }

    private fun addFace(ox: Float, oy: Float, oz: Float, ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float,
                        cx2: Float, cy2: Float, cz2: Float, dx: Float, dy: Float, dz: Float, tile: Int, light: Float, arr: FloatArray, startIdx: Int): Int {
        var i = startIdx
        val tileX = (tile % 16) / 16f; val tileY = (tile / 16) / 16f
        val u0 = tileX + 0.002f; val u1 = tileX + 1f/16f - 0.002f
        val v0 = tileY + 0.002f; val v1 = tileY + 1f/16f - 0.002f
        val p0x=ox+ax; val p0y=oy+ay; val p0z=oz+az
        val p1x=ox+bx; val p1y=oy+by; val p1z=oz+bz
        val p2x=ox+cx2; val p2y=oy+cy2; val p2z=oz+cz2
        val p3x=ox+dx; val p3y=oy+dy; val p3z=oz+dz
        arr[i++]=p0x; arr[i++]=p0y; arr[i++]=p0z; arr[i++]=u0; arr[i++]=v1; arr[i++]=light
        arr[i++]=p1x; arr[i++]=p1y; arr[i++]=p1z; arr[i++]=u1; arr[i++]=v1; arr[i++]=light
        arr[i++]=p2x; arr[i++]=p2y; arr[i++]=p2z; arr[i++]=u1; arr[i++]=v0; arr[i++]=light
        arr[i++]=p0x; arr[i++]=p0y; arr[i++]=p0z; arr[i++]=u0; arr[i++]=v1; arr[i++]=light
        arr[i++]=p2x; arr[i++]=p2y; arr[i++]=p2z; arr[i++]=u1; arr[i++]=v0; arr[i++]=light
        arr[i++]=p3x; arr[i++]=p3y; arr[i++]=p3z; arr[i++]=u0; arr[i++]=v0; arr[i++]=light
        return i
    }

    private fun buildMesh(c: Chunk) {
        var idx = 0
        val x0 = c.cx * C.CS; val z0 = c.cz * C.CS
        for (y in 0 until C.CH) for (lz in 0 until C.CS) for (lx in 0 until C.CS) {
            val id = c.get(lx, y, lz); if (id == C.AIR) continue
            val wx = x0 + lx; val wz = z0 + lz
            if (idx + 300 > tmpVerts.size) tmpVerts = tmpVerts.copyOf(tmpVerts.size * 2)

            val isWater = id == C.WATER
            if (y + 1 >= C.CH || getBlock(wx, y+1, wz) == C.AIR || (!isWater && getBlock(wx,y+1,wz)==C.WATER))
                idx = addFace(wx.toFloat(), y.toFloat(), wz.toFloat(), 0f,1f,0f, 0f,1f,1f, 1f,1f,1f, 1f,1f,0f, id, 1f, tmpVerts, idx)
            if (!isWater) {
                if (y - 1 < 0 || getBlock(wx, y-1, wz) == C.AIR)
                    idx = addFace(wx.toFloat(), y.toFloat(), wz.toFloat(), 0f,0f,1f, 0f,0f,0f, 1f,0f,0f, 1f,0f,1f, id, 0.55f, tmpVerts, idx)
                if (getBlock(wx, y, wz-1) == C.AIR)
                    idx = addFace(wx.toFloat(), y.toFloat(), wz.toFloat(), 1f,0f,0f, 0f,0f,0f, 0f,1f,0f, 1f,1f,0f, id, 0.8f, tmpVerts, idx)
                if (getBlock(wx, y, wz+1) == C.AIR)
                    idx = addFace(wx.toFloat(), y.toFloat(), wz.toFloat(), 0f,0f,1f, 1f,0f,1f, 1f,1f,1f, 0f,1f,1f, id, 0.8f, tmpVerts, idx)
                if (getBlock(wx-1, y, wz) == C.AIR)
                    idx = addFace(wx.toFloat(), y.toFloat(), wz.toFloat(), 0f,0f,0f, 0f,0f,1f, 0f,1f,1f, 0f,1f,0f, id, 0.7f, tmpVerts, idx)
                if (getBlock(wx+1, y, wz) == C.AIR)
                    idx = addFace(wx.toFloat(), y.toFloat(), wz.toFloat(), 1f,0f,1f, 1f,0f,0f, 1f,1f,0f, 1f,1f,1f, id, 0.7f, tmpVerts, idx)
            }
        }
        if (idx == 0) { c.vcount = 0; c.buffer = null; c.dirty = false; return }
        val arr = tmpVerts.copyOf(idx)
        val fb = ByteBuffer.allocateDirect(arr.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        fb.put(arr); fb.position(0)
        c.buffer = fb; c.vcount = arr.size / 6; c.dirty = false
    }

    private fun raycast() {
        val cp = cos(Math.toRadians(pitch.toDouble())).toFloat()
        val
        val cy = cos(Math.toRadians(yaw.toDouble())).toFloat()
        val dirX = -sy * cp; val dirY = sp; val dirZ = -cy * cp
        val ox = px; val oy = py + 1.62f; val oz = pz
        var lastX = -1; var lastY = -1; var lastZ = -1
        var t = 0f
        while (t < 5f) {
            val bx = floor(ox + dirX*t).toInt(); val by = floor(oy + dirY*t).toInt(); val bz = floor(oz + dirZ*t).toInt()
            val id = getBlock(bx,by,bz)
            if (id != C.AIR && id != C.WATER) { targetX = bx; targetY = by; targetZ = bz; placeX = lastX; placeY = lastY; placeZ = lastZ; break }
            lastX = bx; lastY = by; lastZ = bz; t += 0.08f
        }
        if (t >= 5f) { targetX = -1; targetY = -1; targetZ = -1 }

        // البحث عن عدو قريب في اتجاه النظر
        targetMob = null
        var best = 4.5f
        for (m in mobs) {
            val dx = m.x - ox; val dy = (m.y + 0.9f) - oy; val dz = m.z - oz
            val dist = sqrt(dx*dx + dy*dy + dz*dz)
            if (dist < best && dist > 0.1f) {
                val dot = (dx*dirX + dy*dirY + dz*dirZ) / dist
                if (dot > 0.82f) { best = dist; targetMob = m }
            }
        }
    }

    fun placeOrUse() { queueEvent { doPlaceOrUse() } }

    private fun doPlaceOrUse() {
        val s = synchronized(slots) { slots[sel] }
        if (s.id == C.AIR) {
            if (targetX >= 0 && (getBlock(targetX,targetY,targetZ) == C.CRAFT || getBlock(targetX,targetY,targetZ) == C.FURNACE)) {
                post { hud?.performClick() }
            }
            return
        }
        // طعام
        if (s.id in listOf(C.APPLE, C.BREAD, C.RAW_MEAT, C.COOKED_MEAT)) {
            if (food < 20f) {
                val add = when(s.id) { C.COOKED_MEAT -> 8f; C.BREAD -> 5f; C.APPLE -> 4f; else -> 2f }
                food = (food + add).coerceAtMost(20f)
                synchronized(slots) {
                    s.count--
                    if (s.count <= 0) slots[sel] = Slot()
                }
            }
            return
        }
        // دروع
        if (s.id in 130..141) {
            val add = when(s.id) {
                C.I_CHEST, C.D_CHEST -> 8f
                C.I_HELM, C.D_HELM -> 5f
                else -> 2f
            }
            armorPoints = (armorPoints + add).coerceAtMost(20f)
            synchronized(slots) {
                s.count--
                if (s.count <= 0) slots[sel] = Slot()
            }
            return
        }
        // وضع بلوك
        if (s.id in 1..22 && placeX >= 0) {
            if (!collidesBlock(placeX, placeY, placeZ)) {
                setBlockLocal(placeX, placeY, placeZ, s.id)
                if (mode != "CREATIVE") {
                    synchronized(slots) {
                        s.count--
                        if (s.count <= 0) slots[sel] = Slot()
                    }
                }
            }
        }
    }

    private fun collidesBlock(bx: Int, by: Int, bz: Int): Boolean {
        val minX = floor(px - 0.3f).toInt(); val maxX = floor(px + 0.3f).toInt()
        val minY = floor(py).toInt(); val maxY = floor(py + 1.8f).toInt()
        val minZ = floor(pz - 0.3f).toInt(); val maxZ = floor(pz + 0.3f).toInt()
        return bx in minX..maxX && by in minY..maxY && bz in minZ..maxZ
    }

    @Synchronized
    fun craft(need: Map<Int,Int>, out: Pair<Int,Int>): Boolean {
        val temp = slots.map { it.copy() }.toMutableList()
        for ((id, cnt) in need) {
            var rem = cnt
            for (sl in temp) if (sl.id == id) { val take = minOf(sl.count, rem); sl.count -= take; rem -= take }
            if (rem > 0) return false
        }
        for (i in temp.indices) if (temp[i].count <= 0) temp[i] = Slot()
        var added = false
        val maxSt = if (out.first in 110..141) 1 else 64
        for (sl in temp) if (sl.id == out.first && sl.count + out.second <= maxSt) { sl.count += out.second; added = true; break }
        if (!added) for (i in temp.indices) if (temp[i].id == 0) { temp[i] = Slot(out.first, out.second, 100); added = true; break }
        if (added) { temp.forEachIndexed { i, sl -> slots[i] = sl }; return true }
        return false
    }

    @Synchronized
    private fun addItem(id: Int, count: Int) {
        val maxSt = if (id in 110..141) 1 else 64
        for (sl in slots) if (sl.id == id && sl.count < maxSt) {
            val take = minOf(maxSt - sl.count, count)
            sl.count += take
            if (take == count) return
        }
        for (i in slots.indices) if (slots[i].id == 0) { slots[i] = Slot(id, count, 100); return }
    }

    private fun dropFor(id: Int) {
        val item = when(id) {
            C.GRASS, C.DIRT -> C.DIRT
            C.STONE -> C.COBBLE
            C.LOG -> C.LOG
            C.PLANKS -> C.PLANKS
            C.SAND -> C.SAND
            C.COAL_ORE -> C.COAL
            C.IRON_ORE -> C.IRON_ORE
            C.GOLD_ORE -> C.GOLD_ORE
            C.DIAMOND_ORE -> C.DIAMOND
            C.LEAVES -> C.APPLE
            else -> -1
        }
        if (item >= 0) addItem(item, 1)
    }

    fun toggleFly() { if (mode == "CREATIVE") { flying = !flying; vy = 0f; jumpPressed = false } }

    private fun spawnMob() {
        val ang = Random.nextFloat() * 6.28f
        val dist = 8f + Random.nextFloat() * 8f
        val mx = (px + cos(ang) * dist).coerceIn(2f, C.WORLD_W - 3f)
        val mz = (pz + sin(ang) * dist).coerceIn(2f, C.WORLD_D - 3f)
        val my = terrainHeight(mx.toInt(), mz.toInt()) + 1f
        mobs.add(Mob(mx, my, mz, 14f))
    }

    private fun update(dt: Float) {
        val pcx = floor(px).toInt() shr 4; val pcz = floor(pz).toInt() shr 4
        var gen = 0
        for (cx in pcx-2..pcx+2) for (cz in pcz-2..pcz+2) {
            if (cx >= 0 && cz >= 0 && cx * C.CS < C.WORLD_W && cz * C.CS < C.WORLD_D) {
                if (!chunks.containsKey(ckey(cx, cz)) && gen < 1) { getChunk(cx, cz); gen++ }
            }
        }
        var built = 0
        for (c in chunks.values) if (c.dirty && built < 2) { buildMesh(c); built++ }

        val speed = if (flying) 10f else 4.3f
        val sinY = sin(Math.toRadians(yaw.toDouble())).toFloat()
        val cosY = cos(Math.toRadians(yaw.toDouble())).toFloat()
        val fwd = -joyZ; val str = joyX
        val mvX = (str * cosY - fwd * sinY) * speed
        val mvZ = (-str * sinY - fwd
