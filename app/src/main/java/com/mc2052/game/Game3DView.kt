package com.mc2052.game

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*
import kotlin.random.Random

class Game3DView(ctx: Context, val prefs: android.content.SharedPreferences) : GLSurfaceView(ctx), GLSurfaceView.Renderer {
    val world = World(prefs)
    @Volatile var px = 1026f; @Volatile var py = 60f; @Volatile var pz = 1026f
    @Volatile var vx = 0f; @Volatile var vy = 0f; @Volatile var vz = 0f
    @Volatile var yaw = 0f; @Volatile var pitch = 0f
    @Volatile var onGround = false; @Volatile var flying = false
    @Volatile var joyX = 0f; @Volatile var joyZ = 0f
    @Volatile var jumpPressed = false; @Volatile var miningHeld = false
    @Volatile var mining = 0f; @Volatile var sel = 0
    @Volatile var health = 20f; @Volatile var food = 20f; @Volatile var armorPoints = 0f
    @Volatile var xp = 0; @Volatile var level = 0
    @Volatile var mode = prefs.getString("mode", "SURVIVAL") ?: "SURVIVAL"
    val slots = Array(9) { Slot() }
    val mobs = ArrayList<Mob>()

    private var prog = 0; private var uMVP = 0; private var aPos = 0; private var aUV = 0; private var aLight = 0
    private var atlasTex = 0; private var lastTime = System.nanoTime()
    private var targetX = -1; private var targetY = -1; private var targetZ = -1
    private var placeX = -1; private var placeY = -1; private var placeZ = -1
    private var targetMob: Mob? = null; private var attackCd = 0f
    private var tmpVerts = FloatArray(150000)
    private val entVerts = FloatArray(4096)

    init {
        setEGLContextClientVersion(2); setRenderer(this); renderMode = RENDERMODE_CONTINUOUSLY
        loadState(); loadSlots()
        if (prefs.getString("slots", null) == null) {
            synchronized(slots) {
                slots[0] = Slot(C.GRASS, 64); slots[1] = Slot(C.DIRT, 64); slots[2] = Slot(C.STONE, 64)
                slots[3] = Slot(C.PLANKS, 64); slots[4] = Slot(C.TORCH, 32); slots[5] = Slot(C.APPLE, 8)
                slots[6] = Slot(C.COOKED_MEAT, 8); slots[7] = Slot(C.S_SWORD, 1, 132); slots[8] = Slot(C.S_PICK, 1, 132)
            }
        }
        val th = world.terrainHeight(px.toInt(), pz.toInt())
        if (py < th + 1f || py > th + 20f) py = th + 2.5f
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type); GLES20.glShaderSource(s, src); GLES20.glCompileShader(s); return s
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.45f, 0.65f, 0.9f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST); GLES20.glEnable(GLES20.GL_CULL_FACE); GLES20.glCullFace(GLES20.GL_BACK)
        GLES20.glEnable(GLES20.GL_BLEND); GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        val vs = "uniform mat4 uMVP; attribute vec3 aPos; attribute vec2 aUV; attribute float aLight; varying vec2 vUV; varying float vLight; varying float vDist; void main(){ gl_Position=uMVP*vec4(aPos,1.0); vUV=aUV; vLight=aLight; vDist=length(gl_Position.xyz); }"
        val fs = "precision mediump float; uniform sampler2D uTex; varying vec2 vUV; varying float vLight; varying float vDist; void main(){ vec4 c=texture2D(uTex,vUV)*vLight; float fog=clamp((vDist-28.0)/28.0,0.0,0.85); gl_FragColor=mix(c,vec4(0.45,0.65,0.9,1.0),fog); }"
        prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, compile(GLES20.GL_VERTEX_SHADER, vs))
        GLES20.glAttachShader(prog, compile(GLES20.GL_FRAGMENT_SHADER, fs))
        GLES20.glLinkProgram(prog)
        uMVP = GLES20.glGetUniformLocation(prog, "uMVP")
        aPos = GLES20.glGetAttribLocation(prog, "aPos")
        aUV = GLES20.glGetAttribLocation(prog, "aUV")
        aLight = GLES20.glGetAttribLocation(prog, "aLight")
        val tex = IntArray(1); GLES20.glGenTextures(1, tex, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        val bmp = World.makeAtlas(); GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0); bmp.recycle()
        atlasTex = tex[0]
        mobs.clear(); spawnMob(); spawnMob()
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) { GLES20.glViewport(0, 0, w, h) }

    private fun addFace(ox: Float, oy: Float, oz: Float, ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float,
                        cx2: Float, cy2: Float, cz2: Float, dx: Float, dy: Float, dz: Float, tile: Int, light: Float, arr: FloatArray, start: Int): Int {
        var i = start
        val tx = (tile % 16) / 16f; val ty = (tile / 16) / 16f
        val u0 = tx + 0.002f; val u1 = tx + 1f/16f - 0.002f; val v0 = ty + 0.002f; val v1 = ty + 1f/16f - 0.002f
        val p0x=ox+ax; val p0y=oy+ay; val p0z=oz+az; val p1x=ox+bx; val p1y=oy+by; val p1z=oz+bz
        val p2x=ox+cx2; val p2y=oy+cy2; val p2z=oz+cz2; val p3x=ox+dx; val p3y=oy+dy; val p3z=oz+dz
        arr[i++]=p0x; arr[i++]=p0y; arr[i++]=p0z; arr[i++]=u0; arr[i++]=v1; arr[i++]=light
        arr[i++]=p1x; arr[i++]=p1y; arr[i++]=p1z; arr[i++]=u1; arr[i++]=v1; arr[i++]=light
        arr[i++]=p2x; arr[i++]=p2y; arr[i++]=p2z; arr[i++]=u1; arr[i++]=v0; arr[i++]=light
        arr[i++]=p0x; arr[i++]=p0y; arr[i++]=p0z; arr[i++]=u0; arr[i++]=v1; arr[i++]=light
        arr[i++]=p2x; arr[i++]=p2y; arr[i++]=p2z; arr[i++]=u1; arr[i++]=v0; arr[i++]=light
        arr[i++]=p3x; arr[i++]=p3y; arr[i++]=p3z; arr[i++]=u0; arr[i++]=v0; arr[i++]=light
        return i
    }

    private fun buildMesh(c: Chunk) {
        var idx = 0; val x0 = c.cx * C.CS; val z0 = c.cz * C.CS
        for (y in 0 until C.CH) for (lz in 0 until C.CS) for (lx in 0 until C.CS) {
            val id = c.get(lx, y, lz); if (id == C.AIR) continue
            val wx = x0 + lx; val wz = z0 + lz
            if (idx + 250 > tmpVerts.size) tmpVerts = tmpVerts.copyOf(tmpVerts.size * 2)
            val isWater = id == C.WATER
            if (y + 1 >= C.CH || world.getBlock(wx, y+1, wz) == C.AIR || (!isWater && world.getBlock(wx,y+1,wz)==C.WATER))
                idx = addFace(wx.toFloat(), y.toFloat(), wz.toFloat(), 0f,1f,0f, 0f,1f,1f, 1f,1f,1f, 1f,1f,0f, id, 1f, tmpVerts, idx)
            if (!isWater) {
                if (y - 1 < 0 || world.getBlock(wx, y-1, wz) == C.AIR)
                    idx = addFace(wx.toFloat(), y.toFloat(), wz.toFloat(), 0f,0f,1f, 0f,0f,0f, 1f,0f,0f, 1f,0f,1f, id, 0.55f, tmpVerts, idx)
                if (world.getBlock(wx, y, wz-1) == C.AIR)
                    idx = addFace(wx.toFloat(), y.toFloat(), wz.toFloat(), 1f,0f,0f, 0f,0f,0f, 0f,1f,0f, 1f,1f,0f, id, 0.8f, tmpVerts, idx)
                if (world.getBlock(wx, y, wz+1) == C.AIR)
                    idx = addFace(wx.toFloat(), y.toFloat(), wz.toFloat(), 0f,0f,1f, 1f,0f,1f, 1f,1f,1f, 0f,1f,1f, id, 0.8f, tmpVerts, idx)
                if (world.getBlock(wx-1, y, wz) == C.AIR)
                    idx = addFace(wx.toFloat(), y.toFloat(), wz.toFloat(), 0f,0f,0f, 0f,0f,1f, 0f,1f,1f, 0f,1f,0f, id, 0.7f, tmpVerts, idx)
                if (world.getBlock(wx+1, y, wz) == C.AIR)
                    idx = addFace(wx.toFloat(), y.toFloat(), wz.toFloat(), 1f,0f,1f, 1f,0f,0f, 1f,1f,0f, 1f,1f,1f, id, 0.7f, tmpVerts, idx)
            }
        }
        if (idx == 0) { c.vcount = 0; c.buffer = null; c.dirty = false; return }
        val arr = tmpVerts.copyOf(idx)
        val fb = ByteBuffer.allocateDirect(arr.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        fb.put(arr); fb.position(0); c.buffer = fb; c.vcount = arr.size / 6; c.dirty = false
    }

    private fun raycast() {
        val cp = cos(Math.toRadians(pitch.toDouble())).toFloat(); val sp = sin(Math.toRadians(pitch.toDouble())).toFloat()
        val sy = sin(Math.toRadians(yaw.toDouble())).toFloat(); val cy = cos(Math.toRadians(yaw.toDouble())).toFloat()
        val dirX = -sy * cp; val dirY = sp; val dirZ = -cy * cp
        val ox = px; val oy = py + 1.62f; val oz = pz
        var lx = -1; var ly = -1; var lz = -1; var t = 0f
        while (t < 5f) {
            val bx = floor(ox + dirX*t).toInt(); val by = floor(oy + dirY*t).toInt(); val bz = floor(oz + dirZ*t).toInt()
            val id = world.getBlock(bx,by,bz)
            if (id != C.AIR && id != C.WATER) { targetX = bx; targetY = by; targetZ = bz; placeX = lx; placeY = ly; placeZ = lz; break }
            lx = bx; ly = by; lz = bz; t += 0.08f
        }
        if (t >= 5f) { targetX = -1; targetY = -1; targetZ = -1 }
        targetMob = null; var best = 4.5f
        for (m in mobs) {
            val dx = m.x - ox; val dy = (m.y + 0.9f) - oy; val dz = m.z - oz
            val dist = sqrt(dx*dx + dy*dy + dz*dz)
            if (dist < best && dist > 0.1f && (dx*dirX + dy*dirY + dz*dirZ) / dist > 0.82f) { best = dist; targetMob = m }
        }
    }

    fun applyRemoteEdit(x: Int, y: Int, z: Int, id: Int) { queueEvent { world.setBlock(x, y, z, id) } }

    fun placeOrUse() {
        queueEvent {
            val s = synchronized(slots) { slots[sel] }
            when {
                s.id in listOf(C.APPLE, C.BREAD, C.RAW_MEAT, C.COOKED_MEAT) -> {
                    if (food < 20f) {
                        food = (food + when(s.id){ C.COOKED_MEAT->8f; C.BREAD->5f; C.APPLE->4f; else->2f }).coerceAtMost(20f)
                        synchronized(slots) { s.count--; if (s.count<=0) slots[sel]=Slot() }
                    }
                }
                s.id in 130..141 -> {
                    armorPoints = (armorPoints + if (s.id in listOf(C.I_CHEST,C.D_CHEST)) 8f else if (s.id in listOf(C.I_HELM,C.D_HELM)) 5f else 2f).coerceAtMost(20f)
                    synchronized(slots) { s.count--; if (s.count<=0) slots[sel]=Slot() }
                }
                s.id in 1..22 && placeX >= 0 && !collidesBlock(placeX,placeY,placeZ) -> {
                    world.setBlock(placeX, placeY, placeZ, s.id)
                    if (mode != "CREATIVE") synchronized(slots) { s.count--; if (s.count<=0) slots[sel]=Slot() }
                }
            }
        }
    }

    @Synchronized fun craft(need: Map<Int,Int>, out: Pair<Int,Int>): Boolean {
        val temp = slots.map { it.copy() }.toMutableList()
        for ((id, cnt) in need) {
            var rem = cnt
            for (sl in temp) if (sl.id == id) { val take = minOf(sl.count, rem); sl.count -= take; rem -= take }
            if (rem > 0) return false
        }
        for (i in temp.indices) if (temp[i].count <= 0) temp[i] = Slot()
        var added = false; val maxSt = if (out.first in 110..141) 1 else 64
        for (sl in temp) if (sl.id == out.first && sl.count + out.second <= maxSt) { sl.count += out.second; added = true; break }
        if (!added) for (i in temp.indices) if (temp[i].id == 0) { temp[i] = Slot(out.first, out.second, 100); added = true; break }
        if (added) { temp.forEachIndexed { i, sl -> slots[i] = sl }; return true }
        return false
    }

    @Synchronized private fun addItem(id: Int, count: Int) {
        val maxSt = if (id in 110..141) 1 else 64
        for (sl in slots) if (sl.id == id && sl.count < maxSt) { val t = minOf(maxSt - sl.count, count); sl.count += t; if (t == count) return }
        for (i in slots.indices) if (slots[i].id == 0) { slots[i] = Slot(id, count, 100); return }
    }

    private fun dropFor(id: Int) {
        val item = when(id) {
            C.GRASS, C.DIRT -> C.DIRT; C.STONE -> C.COBBLE; C.LOG -> C.LOG; C.PLANKS -> C.PLANKS; C.SAND -> C.SAND
            C.COAL_ORE -> C.COAL; C.IRON_ORE -> C.IRON_ORE; C.GOLD_ORE -> C.GOLD_ORE; C.DIAMOND_ORE -> C.DIAMOND; C.LEAVES -> C.APPLE; else -> -1
        }
        if (item >= 0) addItem(item, 1)
    }

    fun toggleFly() { if (mode == "CREATIVE") { flying = !flying; vy = 0f; jumpPressed = false } }

    private fun spawnMob() {
        val ang = Random.nextFloat() * 6.28f; val dist = 8f + Random.nextFloat() * 8f
        val mx = (px + cos(ang) * dist).coerceIn(2f, C.WORLD_W - 3f)
        val mz = (pz + sin(ang) * dist).coerceIn(2f, C.WORLD_D - 3f)
        mobs.add(Mob(mx, world.terrainHeight(mx.toInt(), mz.toInt()) + 1f, mz, 14f))
    }

    private fun collidesBlock(bx: Int, by: Int, bz: Int): Boolean {
        return bx in floor(px-0.3f).toInt()..floor(px+0.3f).toInt() && by in floor(py).toInt()..floor(py+1.8f).toInt() && bz in floor(pz-0.3f).toInt()..floor(pz+0.3f).toInt()
    }

    private fun collides(x: Float, y: Float, z: Float): Boolean {
        for (bx in floor(x-0.3f).toInt()..floor(x+0.3f).toInt())
            for (by in floor(y).toInt()..floor(y+1.8f).toInt())
                for (bz in floor(z-0.3f).toInt()..floor(z+0.3f).toInt())
                    if (world.getBlock(bx, by, bz) in C.SOLID) return true
        return false
    }

    private fun update(dt: Float) {
        val pcx = floor(px).toInt() shr 4; val pcz = floor(pz).toInt() shr 4
        var gen = 0
        for (cx in pcx-2..pcx+2) for (cz in pcz-2..pcz+2)
            if (cx >= 0 && cz >= 0 && cx*C.CS < C.WORLD_W && cz*C.CS < C.WORLD_D && !world.chunks.containsKey(world.ckey(cx,cz)) && gen < 1) { world.getChunk(cx, cz); gen++ }
        var built = 0
        for (c in world.chunks.values) if (c.dirty && built < 2) { buildMesh(c); built++ }
        val speed = if (flying) 10f else 4.3f
        val sinY = sin(Math.toRadians(yaw.toDouble())).toFloat(); val cosY = cos(Math.toRadians(yaw.toDouble())).toFloat()
        val fwd = -joyZ; val str = joyX
        if (abs(joyX) > 0.05f || abs(joyZ) > 0.05f) { vx = (str*cosY - fwd*sinY)*speed; vz = (-str*sinY - fwd*cosY)*speed } else { vx *= 0.6f; vz *= 0.6f }
        if (flying) vy = if (jumpPressed) 6f else 0f else {
            vy -= 24f * dt; if (vy < -30f) vy = -30f
            if (jumpPressed && onGround) { vy = 8.4f; onGround = false }
        }
        jumpPressed = false
        val nx = px + vx*dt; if (!collides(nx, py, pz)) px = nx
        val nz = pz + vz*dt; if (!collides(px, py, nz)) pz = nz
        val ny = py + vy*dt; if (!collides(px, ny, pz)) { py = ny; onGround = false } else { if (vy < 0f) onGround = true; vy = 0f }
        px = px.coerceIn(1f, C.WORLD_W-2f); pz = pz.coerceIn(1f, C.WORLD_D-2f)

        if (mode != "CREATIVE") {
            food = (food - 0.002f).coerceAtLeast(0f)
            if (food <= 0f) health = (health - 0.02f).coerceAtLeast(0f)
            else if (food > 16f && health < 20f) health = (health + 0.005f).coerceAtMost(20f)
        } else { food = 20f; health = 20f }

        val dead = ArrayList<Mob>()
        for (m in mobs) {
            val dx = px - m.x; val dz = pz - m.z; val d = sqrt(dx*dx + dz*dz)
            if (d > 1.4f && d < 22f) {
                val sp = 1.4f * dt / d
                val mx = m.x + dx*sp; val mz = m.z + dz*sp
                if (!collides(mx, m.y, mz)) { m.x = mx; m.z = mz }
            } else if (d <= 1.4f && mode != "CREATIVE") {
                health = (health - 0.04f * (1f - armorPoints * 0.02f)).coerceAtLeast(0f)
            }
            if (m.hp <= 0f) dead.add(m)
        }
        if (dead.isNotEmpty()) { mobs.removeAll(dead); xp += 5 * dead.size }
        if (mobs.size < 2 && Random.nextFloat() < dt) spawnMob()

        raycast(); attackCd = (attackCd - dt).coerceAtLeast(0f)
        if (miningHeld) {
            if (targetMob != null && attackCd <= 0f) {
                val dmg = when(slots[sel].id) { C.D_SWORD->9f; C.I_SWORD->7f; C.S_SWORD->5f; else->2f }
                targetMob!!.hp -= dmg; attackCd = 0.45f; mining = 0f
            } else if (targetX >= 0) {
                val id = world.getBlock(targetX, targetY, targetZ)
                val hard = when(id) { C.STONE, C.COBBLE -> 2.5f; C.LOG -> 1.8f; C.DIRT, C.GRASS -> 0.7f; C.BEDROCK -> 99f; else -> 1.2f }
                val tool = slots[sel].id
                val sp = if (mode == "CREATIVE") 10f else when { tool in 112..113 && hard > 1 -> 3.5f; tool in 110..111 -> 2.2f; else -> 1f }
                mining += dt * sp / hard
                if (mining >= 1f) {
                    if (id != C.BEDROCK) { world.setBlock(targetX, targetY, targetZ, C.AIR); dropFor(id); xp += 1; if (xp >= 7 + level*7) { xp = 0; level++ } }
                    mining = 0f
                }
            }
        } else mining = 0f
    }

    private fun bind(buf: FloatBuffer) {
        buf.position(0); GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 24, buf); GLES20.glEnableVertexAttribArray(aPos)
        buf.position(3); GLES20.glVertexAttribPointer(aUV, 2, GLES20.GL_FLOAT, false, 24, buf); GLES20.glEnableVertexAttribArray(aUV)
        buf.position(5); GLES20.glVertexAttribPointer(aLight, 1, GLES20.GL_FLOAT, false, 24, buf); GLES20.glEnableVertexAttribArray(aLight)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime(); val dt = ((now - lastTime)/1_000_000_000f).coerceIn(0.001f, 0.05f); lastTime = now
        update(dt)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(prog); GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, atlasTex)
        val proj = FloatArray(16); val view = FloatArray(16); val vp = FloatArray(16)
        Matrix.perspectiveM(proj, 0, 70f, width.toFloat()/height.coerceAtLeast(1), 0.1f, 110f)
        Matrix.setIdentityM(view, 0); Matrix.rotateM(view, 0, -pitch, 1f, 0f, 0f); Matrix.rotateM(view, 0, -yaw, 0f, 1f, 0f); Matrix.translateM(view, 0, -px, -(py+1.62f), -pz)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
        GLES20.glUniformMatrix4fv(uMVP, 1, false, vp, 0)
        for (c in world.chunks.values) { if (c.vcount == 0 || c.buffer == null) continue; bind(c.buffer!!); GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, c.vcount) }

        var ei = 0
        for (m in mobs) {
            if (ei + 250 > entVerts.size) break
            val x = m.x - 0.35f; val y = m.y; val z = m.z - 0.35f; val w = 0.7f; val h = 1.8f
            ei = addFace(x,y,z, 0f,1f,0f, 0f,1f,w, w,1f,w, w,1f,0f, 23, 0.95f, entVerts, ei)
            ei = addFace(x,y,z, w,0f,0f, 0f,0f,0f, 0f,h,0f, w,h,0f, 23, 0.75f, entVerts, ei)
            ei = addFace(x,y,z, 0f,0f,w, w,0f,w, w,h,w, 0f,h,w, 23, 0.75f, entVerts, ei)
            ei = addFace(x,y,z, 0f,0f,0f, 0f,0f,w, 0f,h,w, 0f,h,0f, 23, 0.65f, entVerts, ei)
            ei = addFace(x,y,z, w,0f,w, w,0f,0f, w,h,0f, w,h,w, 23, 0.65f, entVerts, ei)
        }
        if (targetX >= 0 && ei + 250 <= entVerts.size) {
            val x = targetX - 0.02f; val y = targetY - 0.02f; val z = targetZ - 0.02f; val w = 1.04f
            ei = addFace(x,y,z, 0f,w,0f, 0f,w,w, w,w,w, w,w,0f, 24, 1f, entVerts, ei)
            ei = addFace(x,y,z, 0f,0f,w, 0f,0f,0f, w,0f,0f, w,0f,w, 24, 1f, entVerts, ei)
            ei = addFace(x,y,z, w,0f,0f, 0f,0f,0f, 0f,w,0f, w,w,0f, 24, 1f, entVerts, ei)
            ei = addFace(x,y,z, 0f,0f,w, w,0f,w, w,w,w, 0f,w,w, 24, 1f, entVerts, ei)
            ei = addFace(x,y,z, 0f,0f,0f, 0f,0f,w, 0f,w,w, 0f,w,0f, 24, 1f, entVerts, ei)
            ei = addFace(x,y,z, w,0f,w, w,0f,0f, w,w,0f, w,w,w, 24, 1f, entVerts, ei)
        }
        if (ei > 0) {
            val fb = ByteBuffer.allocateDirect(ei * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            fb.put(entVerts, 0, ei); fb.position(0); bind(fb); GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, ei / 6)
        }
    }

    fun save() {
        world.saveEdits()
        prefs.edit().putFloat("px", 
