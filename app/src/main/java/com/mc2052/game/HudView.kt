package com.mc2052.game

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View

class HudView(
    ctx: Context,
    val game: Game3DView,
    val onBack: () -> Unit,
    val onCraft: () -> Unit,
    val onInvite: () -> Unit
) : View(ctx) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    private var joyId = -1
    private var lookId = -1
    private var mineId = -1
    private var lastLookX = 0f
    private var lastLookY = 0f

    private val btnMine = RectF()
    private val btnPlace = RectF()
    private val btnJump = RectF()
    private val btnFly = RectF()
    private val btnCraft = RectF()
    private val btnBack = RectF()
    private val btnInvite = RectF()

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val bw = w * 0.15f
        btnMine.set(w - bw * 1.1f, h * 0.42f, w - bw * 0.1f, h * 0.42f + bw)
        btnPlace.set(w - bw * 2.25f, h * 0.42f, w - bw * 1.25f, h * 0.42f + bw)
        btnJump.set(w - bw * 1.2f, h * 0.62f, w - bw * 0.2f, h * 0.62f + bw)
        btnFly.set(w - bw * 2.3f, h * 0.62f, w - bw * 1.3f, h * 0.62f + bw)
        btnCraft.set(10f, h * 0.16f, 10f + bw * 1.4f, h * 0.16f + bw * 0.65f)
        btnBack.set(10f, 10f, bw * 1.5f, 60f)
        btnInvite.set(bw * 1.65f, 10f, bw * 3.15f, 60f)
    }

    override fun onDraw(c: Canvas) {
        // Crosshair
        paint.color = Color.WHITE
        paint.strokeWidth = 2.5f
        c.drawLine(width / 2f - 14f, height / 2f, width / 2f + 14f, height / 2f, paint)
        c.drawLine(width / 2f, height / 2f - 14f, width / 2f, height / 2f + 14f, paint)

        // الأزرار
        drawBtn(c, btnMine, "تكسير/هجوم")
        drawBtn(c, btnPlace, "وضع/استخدام")
        drawBtn(c, btnJump, "قفز")
        drawBtn(c, btnFly, if (game.flying) "هبوط/طيران" else "طيران")
        drawBtn(c, btnCraft, "صناعة")
        drawBtn(c, btnBack, "قائمة")
        drawBtn(c, btnInvite, "دعوة")

        // الصحة
        paint.color = Color.parseColor("#D32F2F")
        c.drawRect(20f, 74f, 20f + (game.health / 20f) * 150f, 88f, paint)
        // الجوع
        paint.color = Color.parseColor("#F57C00")
        c.drawRect(width - 170f, 74f, width - 20f - (1f - game.food / 20f) * 150f, 88f, paint)
        // الدروع
        paint.color = Color.parseColor("#90A4AE")
        c.drawRect(20f, 94f, 20f + (game.armorPoints / 20f) * 150f, 102f, paint)
        // XP
        paint.color = Color.parseColor("#43A047")
        c.drawRect(20f, 108f, 20f + (game.xp % 100) * 1.5f, 115f, paint)

        tp.textSize = 22f
        tp.color = Color.WHITE
        c.drawText("XP ${game.xp} Lv${game.level}", width / 2f, 102f, tp)

        // Hotbar 9 خانات
        val s = width / 9f
        val hy = height - s - 6f
        for (i in 0..8) {
            paint.color = if (i == game.sel) Color.argb(220, 70, 70, 70) else Color.argb(150, 0, 0, 0)
            c.drawRect(i * s, hy, (i + 1) * s, hy + s, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = if (i == game.sel) 3f else 1.5f
            paint.color = if (i == game.sel) Color.WHITE else Color.GRAY
            c.drawRect(i * s, hy, (i + 1) * s, hy + s, paint)
            paint.style = Paint.Style.FILL

            val sl = synchronized(game.slots) { game.slots[i].copy() }
            if (sl.id != 0) {
                paint.color = if (sl.id < 100) blockColor(sl.id) else itemColor(sl.id)
                c.drawRect(i * s + 8f, hy + 8f, (i + 1) * s - 8f, hy + s - 8f, paint)
                if (sl.count > 1) {
                    tp.textSize = 18f
                    tp.color = Color.WHITE
                    tp.textAlign = Paint.Align.RIGHT
                    c.drawText(sl.count.toString(), (i + 1) * s - 4f, hy + s - 4f, tp)
                    tp.textAlign = Paint.Align.CENTER
                }
            }
        }

        // شريط التكسير
        if (game.mining > 0f) {
            paint.color = Color.WHITE
            c.drawRect(
                width / 2f - 80f, height / 2f + 30f,
                width / 2f - 80f + 160f * game.mining.coerceIn(0f, 1f),
                height / 2f + 38f, paint
            )
        }
    }

    private fun drawBtn(c: Canvas, r: RectF, txt: String) {
        paint.color = Color.argb(145, 0, 0, 0)
        c.drawRoundRect(r, 8f, 8f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = Color.WHITE
        c.drawRoundRect(r, 8f, 8f, paint)
        paint.style = Paint.Style.FILL

        tp.textSize = minOf(r.width() * 0.22f, 26f).coerceAtLeast(12f)
        tp.color = Color.WHITE
        c.drawText(txt, r.centerX(), r.centerY() + tp.textSize / 3f, tp)
    }

    private fun blockColor(id: Int): Int = when (id) {
        C.GRASS -> 0xFF55A842.toInt()
        C.DIRT -> 0xFF866043.toInt()
        C.STONE -> 0xFF8C8C8C.toInt()
        C.COBBLE -> 0xFF777777.toInt()
        C.PLANKS -> 0xFFB88A4A.toInt()
        C.LOG -> 0xFF6D4C41.toInt()
        C.LEAVES -> 0xFF2E7D32.toInt()
        C.SAND -> 0xFFE6D28A.toInt()
        C.WATER -> 0xFF3A8EE6.toInt()
        C.GLASS -> 0xFFB0E0E6.toInt()
        C.TORCH -> 0xFFFFD54F.toInt()
        C.CRAFT -> 0xFF9C6B3F.toInt()
        C.FURNACE -> 0xFF707070.toInt()
        C.BEDROCK -> 0xFF2A2A2A.toInt()
        C.COAL_ORE -> 0xFF333333.toInt()
        C.IRON_ORE -> 0xFFD8AF93.toInt()
        C.GOLD_ORE -> 0xFFFFD700.toInt()
        C.DIAMOND_ORE -> 0xFF4DD0E1.toInt()
        C.SNOW -> 0xFFFFFFFF.toInt()
        C.GRAVEL -> 0xFF888888.toInt()
        C.OBSIDIAN -> 0xFF1A1A2E.toInt()
        C.BRICK -> 0xFFA52A2A.toInt()
        else -> 0xFF888888.toInt()
    }

    private fun itemColor(id: Int): Int = when (id) {
        C.APPLE, C.BREAD, C.RAW_MEAT, C.COOKED_MEAT -> 0xFFE53935.toInt()
        C.COAL -> 0xFF333333.toInt()
        C.IRON_INGOT -> 0xFFD8D8D8.toInt()
        C.GOLD_INGOT -> 0xFFFFD700.toInt()
        C.DIAMOND -> 0xFF00E5FF.toInt()
        C.STICK -> 0xFF8D6E63.toInt()
        in 110..141 -> 0xFF00BFA5.toInt()
        else -> 0xFFCCCCCC.toInt()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val s = width / 9f
        val hy = height - s - 6f
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = e.actionIndex
                val pid = e.getPointerId(idx)
                val x = e.getX(idx)
                val y = e.getY(idx)

                if (y >= hy) {
                    game.sel = (x / s).toInt().coerceIn(0, 8)
                    invalidate()
                    return true
                }
                if (btnMine.contains(x, y)) { game.miningHeld = true; mineId = pid; return true }
                if (btnPlace.contains(x, y)) { game.placeOrUse(); return true }
                if (btnJump.contains(x, y)) { game.jumpPressed = true; return true }
                if (btnFly.contains(x, y)) { game.toggleFly(); return true }
                if (btnCraft.contains(x, y)) { onCraft(); return true }
                if (btnBack.contains(x, y)) { onBack(); return true }
                if (btnInvite.contains(x, y)) { onInvite(); return true }

                if (x < width * 0.42f && y > height * 0.35f) {
                    joyId = pid
                    game.joyX = ((x - width * 0.18f) / (width * 0.15f)).coerceIn(-1f, 1f)
                    game.joyZ = ((y - height * 0.72f) / (height * 0.18f)).coerceIn(-1f, 1f)
                } else {
                    lookId = pid
                    lastLookX = x
                    lastLookY = y
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (joyId >= 0) {
                    val i = e.findPointerIndex(joyId)
                    if (i >= 0) {
                        val px = e.getX(i)
                        val py = e.getY(i)
                        game.joyX = ((px - width * 0.18f) / (width * 0.15f)).coerceIn(-1f, 1f)
                        game.joyZ = ((py - height * 0.72f) / (height * 0.18f)).coerceIn(-1f, 1f)
                    }
                }
                if (lookId >= 0) {
                    val i = e.findPointerIndex(lookId)
                    if (i >= 0) {
                        val px = e.getX(i)
                        val py = e.getY(i)
                        game.yaw -= (px - lastLookX) * 0.35f
                        game.pitch = (game.pitch - (py - lastLookY) * 0.35f).coerceIn(-89f, 89f)
                        lastLookX = px
                        lastLookY = py
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                val idx = e.actionIndex
                val pid = if (idx in 0 until e.pointerCount) e.getPointerId(idx) else -1
                if (pid == joyId || e.actionMasked == MotionEvent.ACTION_CANCEL) {
                    joyId = -1
                    game.joyX = 0f
                    game.joyZ = 0f
                }
                if (pid == lookId || e.actionMasked == MotionEvent.ACTION_CANCEL) lookId = -1
                if (pid == mineId || e.actionMasked == MotionEvent.ACTION_CANCEL) {
                    mineId = -1
                    game.miningHeld = false
                }
            }
        }
        return true
    }
}
