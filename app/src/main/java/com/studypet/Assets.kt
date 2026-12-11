package com.studypet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

class SayEv(val at: Int, val text: String, val secs: Float)

class Clip(
    val name: String, val f: IntArray, val ms: IntArray, val says: List<SayEv>,
    val loopS: Int, val loopE: Int, val mvFrom: Int, val mvSpeed: Float
) {
    val size: Int get() = f.size
}

/** Sprite sheet + animation clips exported from the desktop version. */
object Atlas {
    lateinit var normal: Bitmap
    lateinit var jersey: Bitmap
    var cw = 32
    var ch = 30
    var cols = 32
    private val clips = HashMap<String, Clip>()
    private val groups = HashMap<String, MutableList<Clip>>()
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        val o = BitmapFactory.Options().apply { inScaled = false }
        normal = ctx.assets.open("pet_atlas.png").use { BitmapFactory.decodeStream(it, null, o)!! }
        jersey = ctx.assets.open("pet_atlas_jersey.png").use { BitmapFactory.decodeStream(it, null, o)!! }
        val j = JSONObject(ctx.assets.open("anim.json").bufferedReader().use { it.readText() })
        cw = j.getInt("cw"); ch = j.getInt("ch"); cols = j.getInt("cols")
        val cj = j.getJSONObject("clips")
        val it = cj.keys()
        while (it.hasNext()) {
            val name = it.next()
            val o2 = cj.getJSONObject(name)
            val fa = o2.getJSONArray("f"); val ma = o2.getJSONArray("ms")
            val f = IntArray(fa.length()) { i -> fa.getInt(i) }
            val ms = IntArray(ma.length()) { i -> ma.getInt(i) }
            val says = ArrayList<SayEv>()
            val sa = o2.getJSONArray("say")
            for (i in 0 until sa.length()) {
                val s = sa.getJSONArray(i)
                says.add(SayEv(s.getInt(0), s.getString(1), s.getDouble(2).toFloat()))
            }
            var ls = -1; var le = -1
            if (o2.has("loop")) { val l = o2.getJSONArray("loop"); ls = l.getInt(0); le = l.getInt(1) }
            var mf = -1; var msp = 0f
            if (o2.has("mv")) { val m = o2.getJSONArray("mv"); mf = m.getInt(0); msp = m.getDouble(1).toFloat() }
            val clip = Clip(name, f, ms, says, ls, le, mf, msp)
            clips[name] = clip
            val prefix = name.substringBefore('#')
            groups.getOrPut(prefix) { ArrayList() }.add(clip)
        }
        loaded = true
    }

    fun get(name: String): Clip? = clips[name]
    fun pick(prefix: String): Clip? {
        val g = groups[prefix] ?: return clips[prefix]
        return g[Random.nextInt(g.size)]
    }
    fun bitmap(jerseyOn: Boolean): Bitmap = if (jerseyOn) jersey else normal
}

class SpriteDef(val rows: List<String>, val pal: Map<Char, Int>)

object Sprites {
    val icons = HashMap<String, SpriteDef>()
    val items = HashMap<String, SpriteDef>()
    lateinit var dogA: List<String>
    lateinit var dogB: List<String>
    lateinit var dogPal: Map<Char, Int>
    lateinit var snowman: SpriteDef
    private var loaded = false

    private fun rowsOf(a: JSONArray): List<String> = (0 until a.length()).map { a.getString(it) }
    private fun palOf(o: JSONObject): Map<Char, Int> {
        val m = HashMap<Char, Int>()
        val it = o.keys()
        while (it.hasNext()) { val k = it.next(); m[k[0]] = Color.parseColor(o.getString(k)) }
        return m
    }
    private fun defOf(o: JSONObject) = SpriteDef(rowsOf(o.getJSONArray("rows")), palOf(o.getJSONObject("pal")))

    fun load(ctx: Context) {
        if (loaded) return
        val j = JSONObject(ctx.assets.open("sprites.json").bufferedReader().use { it.readText() })
        val ic = j.getJSONObject("icons"); var it = ic.keys()
        while (it.hasNext()) { val k = it.next(); icons[k] = defOf(ic.getJSONObject(k)) }
        val im = j.getJSONObject("items"); it = im.keys()
        while (it.hasNext()) { val k = it.next(); items[k] = defOf(im.getJSONObject(k)) }
        dogA = rowsOf(j.getJSONArray("dogA")); dogB = rowsOf(j.getJSONArray("dogB"))
        dogPal = palOf(j.getJSONObject("dogPal"))
        snowman = defOf(j.getJSONObject("snowman"))
        loaded = true
    }

    fun draw(c: Canvas, rows: List<String>, pal: Map<Char, Int>, x: Float, y: Float, sc: Float,
             paint: Paint, flip: Boolean = false) {
        for (j in rows.indices) {
            val row = rows[j]
            for (i in row.indices) {
                val ch = if (flip) row[row.length - 1 - i] else row[i]
                val col = pal[ch] ?: continue
                paint.color = col
                c.drawRect(x + i * sc, y + j * sc, x + (i + 1) * sc, y + (j + 1) * sc, paint)
            }
        }
    }
    fun draw(c: Canvas, d: SpriteDef, x: Float, y: Float, sc: Float, paint: Paint, flip: Boolean = false) =
        draw(c, d.rows, d.pal, x, y, sc, paint, flip)
}

class RewardDef(val key: String, val name: String, val mins: Int, val short: String)

object Texts {
    private val lists = HashMap<String, List<String>>()
    val rewards = LinkedHashMap<String, RewardDef>()
    val defaultMissions = ArrayList<Mission>()
    private var loaded = false

    fun load(ctx: Context) {
        if (loaded) return
        val j = JSONObject(ctx.assets.open("texts.json").bufferedReader().use { it.readText() })
        val it = j.keys()
        while (it.hasNext()) {
            val k = it.next()
            val v = j.get(k)
            if (v is JSONArray && k != "missions") {
                lists[k] = (0 until v.length()).map { i -> v.getString(i) }
            }
        }
        val r = j.getJSONObject("rewards"); val rk = r.keys()
        while (rk.hasNext()) {
            val k = rk.next(); val o = r.getJSONObject(k)
            rewards[k] = RewardDef(k, o.getString("name"), o.getInt("mins"), o.getString("short"))
        }
        val ms = j.getJSONArray("missions")
        for (i in 0 until ms.length()) {
            val o = ms.getJSONObject(i)
            defaultMissions.add(Mission(o.getString("title"), o.getInt("minutes"), o.getString("reward")))
        }
        loaded = true
    }

    fun pick(key: String): String {
        val l = lists[key] ?: return ""
        return if (l.isEmpty()) "" else l[Random.nextInt(l.size)]
    }
}
