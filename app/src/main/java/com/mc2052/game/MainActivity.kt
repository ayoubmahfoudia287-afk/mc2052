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

// ====== أرقام البلوكات والأدوات (لا تبدلها) ======
object C {
    const val WORLD_W = 2052
    const val WORLD_D = 2052
    const val CH = 96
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
                bt = BluetoothServer(prefs) { x,y,z,id -> game?.applyRemoteEdit(x,y,z,id) }
                bt?.start()
            } catch (_: Exception) {}
        }
    }

    private fun saveAndMenu() {
        game?.save()
        try { bt?.stop(); bt = null } catch (_: Exception) {}
        showMenu()
    }

    private fun inviteFriend() {
        val adapter = BluetoothAdapter.getDefaultAdapter()
        val mac = try { adapter?.address ?: "" } catch (e: Exception) { "" }
        val seed = prefs.getLong("seed", 2052L)
        val code = "MC2052_INVITE|seed=$seed|mac=$mac|uuid=${C.UUID_NAME}"
        AlertDialog.Builder(this)
            .setTitle("دعوة صديق (بلوتوث)")
            .setMessage("كود الغرفة:\n$code")
            .setPositiveButton("إرسال") { _, _ ->
                try {
                    val i = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, code)
                    }
                    startActivity(Intent.createChooser(i, "اختر البلوتوث"))
                } catch (_: Exception) {}
            }
            .setNegativeButton("إغلاق", null).show()
    }

    private fun joinDialog() {
        val ed = EditText(this).apply { hint = "الصق كود الدعوة هنا" }
        AlertDialog.Builder(this)
            .setTitle("انضم لصديق")
            .setView(ed)
            .setPositiveButton("دخول") { _, _ ->
                val txt = ed.text.toString()
                if (txt.startsWith("MC2052_INVITE")) {
                    val seed = Regex("seed=(-?\\d+)").find(txt)?.groupValues?.get(1)?.toLongOrNull() ?: 2052L
                    prefs.edit().putLong("seed", seed).apply()
                    startGame()
                } else Toast.makeText(this,"كود غير صالح",Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null).show()
    }

    private fun showCraftDialog() {
        val g = game ?: return
        val recipes = listOf(
            Triple("ألواح (4)", mapOf(C.LOG to 1), Pair(C.PLANKS, 4)),
            Triple("عصي (4)", mapOf(C.PLANKS to 1), Pair(C.STICK, 4)),
            Triple("طاولة صناعة", mapOf(C.PLANKS to 4), Pair(C.CRAFT, 1)),
            Triple("فرن", mapOf(C.COBBLE to 8), Pair(C.FURNACE, 1)),
            Triple("فأس حجر", mapOf(C.COBBLE to 3, C.STICK to 2), Pair(C.S_PICK, 1)),
            Triple("سيف حجر", mapOf(C.COBBLE to 2, C.STICK to 1), Pair(C.S_SWORD, 1)),
            Triple("فأس حديد", mapOf(C.IRON_INGOT to 3, C.STICK to 2), Pair(C.I_PICK, 1)),
            Triple("سيف حديد", mapOf(C.IRON_INGOT to 2, C.STICK to 1), Pair(C.I_SWORD, 1)),
            Triple("سيف ألماس", mapOf(C.DIAMOND to 2, C.STICK to 1), Pair(C.D_SWORD, 1)),
            Triple("فأس ألماس", mapOf(C.DIAMOND to 3, C.STICK to 2), Pair(C.D_PICK, 1)),
            Triple("درع حديد", mapOf(C.IRON_INGOT to 8), Pair(C.I_CHEST, 1)),
            Triple("خوذة حديد", mapOf(C.IRON_INGOT to 5), Pair(C.I_HELM, 1)),
            Triple("درع ألماس", mapOf(C.DIAMOND to 8), Pair(C.D_CHEST, 1)),
            Triple("خوذة ألماس", mapOf(C.DIAMOND to 5), Pair(C.D_HELM, 1)),
            Triple("لحم مشوي", mapOf(C.RAW_MEAT to 1), Pair(C.COOKED_MEAT, 1)),
            Triple("خبز", mapOf(C.SAND to 2), Pair(C.BREAD, 1))
        )
        val names = recipes.map { it.first }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("الصناعة")
            .setItems(names) { _, which ->
                val (_, need, out) = recipes[which]
                if (g.craft(need, out)) Toast.makeText(this, "تم الصنع", Toast.LENGTH_SHORT).show()
                else Toast.makeText(this, "المواد غير كافية", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إغلاق", null).show()
    }
}

// ================== قائمة البداية ==================
class MenuView(
    ctx: Context, prefs: SharedPreferences,
    val onPlay: () -> Unit, val onMode: () -> Unit,
    val onInvite: () -> Unit, val onJoin: () -> Unit, val onQuit: () -> Unit
) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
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
        val top = h * 0.40f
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
        c.rotate(-16f, width * 0.75f, height * 0.27f)
        tp.textSize = width * 0.042f
        tp.color = Color.YELLOW
        c.drawText("عالم 2052×2052!", width * 0.75f, height * 0.27f, tp)
        c.restore()

        for (i in 0..4) {
            val r = rects[i]
            paint.shader = stoneShader
            paint.color = if (i == pressed) Color.parseColor("#9B9BD0") else Color.WHITE
            c.drawRoundRect(r, 4f, 4f, paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 3f; paint.color = Color.BLACK
            c.drawRoundRect(r, 4f, 4f, paint); paint.style = Paint.Style.FILL
            tp.textSize = r.height() * 0.40f
            tp.color = Color.parseColor("#202020")
            c.drawText(labels[i], r.centerX() + 2f, r.centerY() + tp.textSize / 3f + 2f, tp)
            tp.color = if (i == pressed) Color.YELLOW else Color.WHITE
            c.drawText(labels[i], r.centerX(), r.centerY() + tp.textSize / 3f, tp)
        }

        tp.textSize = width * 0.032f; tp.color = Color.WHITE; tp.textAlign = Paint.Align.LEFT
        c.drawText("Mode: $modeText", 16f, height - 16f, tp)
        tp.textAlign = Paint.Align.RIGHT
        c.drawText("MC2052 Realistic 3D", width - 16f, height - 16f, tp)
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

// ================== HUD وأزرار التحكم ==================
class HudView(
    ctx: Context, val gl: GLGame,
    val onBack: () -> Unit, val onCraft: () -> Unit, val onInvite: () -> Unit
) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private var joyId = -1; private var lookId = -1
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
        btnCraft.set(10f, h*0.16f, 10f + bw*1.2f, h*0.16f + bw*0.6f)
        btnBack.set(10f, 10f, bw*1.5f, 60f)
        btnInvite.set(bw*1.6f, 10f, bw*3.1f, 60f)
    }

    override fun onDraw(c: Canvas) {
        paint.color = Color.WHITE; paint.strokeWidth = 2f
        c.drawLine(width/2f-12f, height/2f, width/2f+12f, height/2f, paint)
        c.drawLine(width/2f, height/2f-12f, width/2f, height/2f+12f, paint)

        drawBtn(c, btnMine, "تكسير")
        drawBtn(c, btnPlace, "وضع/أكل")
        drawBtn(c, btnJump, "قفز")
        drawBtn(c, btnFly, if (gl.flying) "هبوط" else "طيران")
        drawBtn(c, btnCraft, "صناعة")
        drawBtn(c, btnBack, "قائمة")
        drawBtn(c, btnInvite, "دعوة")

        paint.color = Color.parseColor("#D32F2F")
        c.drawRect(20f, 70f, 20f + (gl.health/20f)*150f, 86f, paint)
        paint.color = Color.parseColor("#F57C00")
        c.drawRect(width - 170f, 70f, width - 20f - (1f - gl.food/20f)*150f, 86f, paint)
        paint.color = Color.parseColor("#43A047")
        c.drawRect(20f, 94f, 20f + (gl.xp % 100) * 1.5f, 102f, paint)
        tp.textSize = 22f; tp.color = Color.WHITE
        c.drawText("XP ${gl.xp} Lv${gl.level}", width/2f, 88f, tp)

        val s = width / 9f
        val hy = height - s - 6f
        for (i in 0..8) {
            paint.color = if (i == gl.sel) Color.argb(220, 70, 70, 70) else Color.argb(150, 0, 0, 0)
            c.drawRect(i*s, hy, (i+1)*s, hy+s, paint)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = if (i==gl.sel) 3f else 1.5f
            paint.color = if (i==gl.sel) Color.WHITE else Color.GRAY
            c.drawRect(i*s, hy, (i+1)*s, hy+s, paint); paint.style = Paint.Style.FILL
            val sl = gl.slots[i]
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
        paint.color = Color.argb(140, 0, 0, 0)
        c.drawRoundRect(r, 8f, 8f, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 2f; paint.color = Color.WHITE
        c.drawRoundRect(r, 8f, 8f, paint); paint.style = Paint.Style.FILL
        tp.textSize = 22f; tp.color = Color.WHITE
        c.drawText(txt, r.centerX(), r.centerY() + 8f, tp)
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
        val x = e.x; val y = e.y
        val s = width / 9f; val hy = height - s - 6f
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (y >= hy) { gl.sel = (x / s).toInt().coerceIn(0, 8); invalidate(); return true }
                if (btnMine.contains(x,y)) { gl.miningHeld = true; return true }
                if (btnPlace.contains(x,y)) { gl.placeOrUse(); return true }
                if (btnJump.contains(x,y)) { gl.jumpPressed = true; return true }
                if (btnFly.contains(x,y)) { gl.toggleFly(); return true }
                if (btnCraft.contains(x,y)) { onCraft(); return true }
                if (btnBack.contains(x,y)) { onBack(); return true }
                if (btnInvite.contains(x,y)) { onInvite(); return true }
                if (x < width * 0.42f && y > height * 0.35f) {
                    joyId = e.pointerId
                    gl.joyX = ((x - width*0.18f) / (width*0.15f)).coerceIn(-1f,1f)
                    gl.joyZ = ((y - height*0.72f) / (height*0.18f)).coerceIn(-1f,1f)
                } else {
                    lookId = e.pointerId; lastLookX = x; lastLookY = y
                }
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    val pid = e.getPointerId(i); val px = e.getX(i); val py = e.getY(i)
                    if (pid == joyId) {
                        gl.joyX = ((px - width*0.18f) / (width*0.15f)).coerceIn(-1f,1f)
                        gl.joyZ = ((py - height*0.72f) / (height*0.18f)).coerceIn(-1f,1f)
                    } else if (pid == lookId) {
                        gl.yaw -= (px - lastLookX) * 0.35f
                        gl.pitch = (gl.pitch - (py - lastLookY) * 0.35f).coerceIn(-89f, 89f)
                        lastLookX = px; lastLookY = py
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                gl.miningHeld = false; joyId = -1; lookId = -1; gl.joyX = 0f; gl.joyZ = 0f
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
 
