package com.mc2052.game

import android.content.SharedPreferences
import android.graphics.*
import org.json.JSONObject
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.*
import kotlin.random.Random

object C {
    const val WORLD_W = 2052; const val WORLD_D = 2052; const val CH = 80; const val CS = 16
    const val AIR = 0; const val GRASS = 1; const val DIRT = 2; const val STONE = 3; const val COBBLE = 4
    const val PLANKS = 5; const val LOG = 6; const val LEAVES = 7; const val SAND = 8; const val WATER = 9
    const val GLASS = 10; const val TORCH = 11; const val CRAFT = 12; const val FURNACE = 13
    const val BEDROCK = 14; const val COAL_ORE = 15; const val IRON_ORE = 16; const val GOLD_ORE = 17
    const val DIAMOND_ORE = 18; const val SNOW = 19; const val GRAVEL = 20; const val OBSIDIAN = 21; const val BRICK = 22

    const val STICK = 100; const val COAL = 101; const val IRON_INGOT = 102; const val GOLD_INGOT = 103
    const val DIAMOND = 104; const val APPLE = 105; const val BREAD = 106; const val RAW_MEAT = 107; const val COOKED_MEAT = 108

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

class Chunk(val cx: Int, val cz: Int) {
    val blocks = ByteArray(C.CS * C.CS * C.CH)
    var buffer: FloatBuffer? = null
    var vcount = 0
    var dirty = true
    fun idx(x: Int, y: Int, z: Int) = (y * C.CS + z) * C.CS + x
    fun get(x: Int, y: Int, z: Int): Int = blocks[idx(x,y,z)].toInt() and 0xFF
    fun set(x: Int, y: Int, z: Int, id: Int) { blocks[idx(x,y,z)] = id.toByte(); dirty = true }
}

data class Mob(var x: Float, var y: Float, var z: Float, var hp: Float)

class World(val prefs: SharedPreferences) {
    @Volatile var seed: Long = prefs.getLong("seed", 2052L)
    val chunks = ConcurrentHashMap<Long, Chunk>()
    val edits = ConcurrentHashMap<Long, Int>()

    init { loadEdits() }

    fun ckey(cx: Int, cz: Int) = (cx.toLong() shl 32) or (cz.toLong() and 0xFFFFFFFFL)
    fun bkey(x: Int, y: Int, z: Int) = ((x.toLong() and 0xFFF) shl 19) or ((z.toLong() and 0xFFF) shl 7) or (y.toLong() and 0x7F)

    private fun hash2(x: Int, z: Int): Float {
        var h = seed xor (x * 374761393L) xor (z * 668265263L)
        h = (h xor (h shr 13)) * 1274126177L
        return ((h and 0xFFFF).toFloat() / 65535f) * 2f - 1f
    }

    fun terrainHeight(x: Int, z: Int): Int {
        val cont = sin(x * 0.008) * cos(z * 0.008) * 8f
        val hills = sin(x * 0.04 + z * 0.03) * 5f + cos(z * 0.05 - x * 0.02) * 4f
        val ridge = abs(sin(x * 0.015) + cos(z * 0.015)) * 10f
        val n = hash2(x / 8, z / 8) * 3f
        return (24 + cont + hills + ridge + n).toInt().coerceIn(8, 68)
    }

    fun generateChunk(c: Chunk) {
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
        chunks[ckey(cx-1, cz)]?.dirty = true; chunks[ckey(cx+1, cz)]?.dirty = true
        chunks[ckey(cx, cz-1)]?.dirty = true; chunks[ckey(cx, cz+1)]?.dirty = true
    }

    fun getChunk(cx: Int, cz: Int): Chunk {
        val k = ckey(cx, cz)
        var c = chunks[k]
        if (c == null) { c = Chunk(cx, cz); generateChunk(c); chunks[k] = c }
        return c
    }

    fun getBlock(x: Int, y: Int, z: Int): Int {
        if (x !in 0 until C.WORLD_W || z !in 0 until C.WORLD_D || y !in 0 until C.CH) return C.AIR
        val c = chunks[ckey(x shr 4, z shr 4)] ?: return 0
        return c.get(x and 15, y, z and 15)
    }

    fun setBlock(x: Int, y: Int, z: Int, id: Int) {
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

    fun saveEdits() {
        val ej = JSONObject()
        for ((k,v) in edits) ej.put(k.toString(), v)
        prefs.edit().putLong("seed", seed).putString("edits", ej.toString()).apply()
    }

    private fun loadEdits() {
        val ej = prefs.getString("edits", null) ?: return
        try {
            val obj = JSONObject(ej); val it = obj.keys()
            while (it.hasNext()) { val k = it.next(); edits[k.toLong()] = obj.getInt(k) }
        } catch (_: Exception) {}
    }

    companion object {
        fun makeAtlas(): Bitmap {
            val bmp = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp); val p = Paint(); p.style = Paint.Style.FILL
            c.drawColor(Color.TRANSPARENT)
            for (id in 1..22) {
                val tx = (id % 16) * 16; val ty = (id / 16) * 16
                val base = when (id) {
                    C.GRASS -> 0xFF4CAF50.toInt(); C.DIRT -> 0xFF866043.toInt(); C.STONE -> 0xFF888888.toInt()
                    C.COBBLE -> 0xFF707070.toInt(); C.PLANKS -> 0xFFB88A4A.toInt(); C.LOG -> 0xFF6D4C41.toInt()
                    C.LEAVES -> 0xFF2E7D32.toInt(); C.SAND -> 0xFFE6D28A.toInt(); C.WATER -> 0xFF3A8EE6.toInt()
                    C.GLASS -> 0xFFB0E0E6.toInt(); C.TORCH -> 0xFFFFD54F.toInt(); C.CRAFT -> 0xFF9C6B3F.toInt()
                    C.FURNACE -> 0xFF707070.toInt(); C.BEDROCK -> 0xFF2A2A2A.toInt(); C.COAL_ORE -> 0xFF555555.toInt()
                    C.IRON_ORE -> 0xFFB09080.toInt(); C.GOLD_ORE -> 0xFFD4AF37.toInt(); C.DIAMOND_ORE -> 0xFF4DD0E1.toInt()
                    C.SNOW -> 0xFFF5F5F5.toInt(); C.GRAVEL -> 0xFF777777.toInt(); C.OBSIDIAN -> 0xFF1A1A2E.toInt()
                    C.BRICK -> 0xFFA52A2A.toInt(); else -> 0xFFCCCCCC.toInt()
                }
                val rnd = Random(id * 777)
                for (y in 0..15) for (x in 0..15) {
                    val d = rnd.nextInt(-18, 19)
                    p.color = Color.rgb(((base shr 16 and 0xFF)+d).coerceIn(0,255), ((base shr 8 and 0xFF)+d).coerceIn(0,255), ((base and 0xFF)+d).coerceIn(0,255))
                    c.drawRect((tx+x).toFloat(), (ty+y).toFloat(), (tx+x+1).toFloat(), (ty+y+1).toFloat(), p)
                }
                if (id == C.GRASS) { p.color = 0xFF3E8E41.toInt(); for (x in 0..15) for (y in 0..3) c.drawRect((tx+x).toFloat(), (ty+y).toFloat(), (tx+x+1).toFloat(), (ty+y+1).toFloat(), p) }
                if (id in listOf(C.COAL_ORE, C.IRON_ORE, C.GOLD_ORE, C.DIAMOND_ORE)) {
                    p.color = when(id) { C.COAL_ORE -> 0xFF111111.toInt(); C.IRON_ORE -> 0xFFD8C0B0.toInt(); C.GOLD_ORE -> 0xFFFFFF00.toInt(); else -> 0xFF00FFFF.toInt() }
                    for (i in 0..15) { val sx = rnd.nextInt(16); val sy = rnd.nextInt(16); c.drawRect((tx+sx).toFloat(), (ty+sy).toFloat(), (tx+sx+2).toFloat(), (ty+sy+2).toFloat(), p) }
                }
            }
            val zx = (23 % 16) * 16; val zy = (23 / 16) * 16
            p.color = 0xFF3E8E3E.toInt(); c.drawRect(zx.toFloat(), zy.toFloat(), (zx+16).toFloat(), (zy+16).toFloat(), p)
            p.color = 0xFF111111.toInt(); c.drawRect((zx+3).toFloat(), (zy+5).toFloat(), (zx+6).toFloat(), (zy+8).toFloat(), p); c.drawRect((zx+10).toFloat(), (zy+5).toFloat(), (zx+13).toFloat(), (zy+8).toFloat(), p)
            val ox = (24 % 16) * 16; val oy = (24 / 16) * 16
            p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = Color.WHITE
            c.drawRect((ox+1).toFloat(), (oy+1).toFloat(), (ox+15).toFloat(), (oy+15).toFloat(), p)
            return bmp
        }
    }
}
