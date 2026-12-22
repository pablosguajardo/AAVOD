package ar.com.psg.video

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.webkit.JavascriptInterface
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// Puente JS "iptv" para assets/iptv.html (telefono y auto). Lee assets/iptv.db (generada por extras/iptv/iptv.py) en solo lectura.
// Filtros vacios = sin filtro. Pais "und" = canales sin pais. Orden: por id (= alfabetico, ver iptv.py).
internal class IptvBridge(private val ctx: Context) {
    private var db: SQLiteDatabase? = null

    @Synchronized
    private fun open(): SQLiteDatabase? {
        db?.let { return it }
        return runCatching {
            val file = File(ctx.filesDir, "iptv.db")
            val stamp = ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime
            val marker = File(ctx.filesDir, "iptv.db.stamp")
            if (!file.exists() || marker.takeIf { it.exists() }?.readText() != stamp.toString()) {
                ctx.assets.open("iptv.db").use { input -> file.outputStream().use { input.copyTo(it) } }
                marker.writeText(stamp.toString())
            }
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)
        }.onFailure { android.util.Log.d("AAVODiptv", "no se pudo abrir iptv.db: $it") }.getOrNull()?.also { db = it }
    }

    private fun table(d: SQLiteDatabase, name: String) = JSONArray().also { out ->
        d.rawQuery("SELECT code, name, n FROM $name ORDER BY n DESC, name", null).use {
            while (it.moveToNext()) out.put(JSONObject().put("c", it.getString(0)).put("n", it.getString(1)).put("k", it.getInt(2)))
        }
    }

    @JavascriptInterface
    fun meta(): String {
        val d = open() ?: return "{}"
        return JSONObject().put("languages", table(d, "language")).put("countries", table(d, "country"))
            .put("categories", table(d, "category")).toString()
    }

    @JavascriptInterface
    fun list(view: String, lang: String, country: String, cat: String, q: String, offset: Int, limit: Int): String {
        if (view == "mine") return listMine(offset, limit)
        val d = open() ?: return "[]"
        val ctry = if (country == "und") "" else country
        val favs = prefs(ctx).getStringSet("iptvFavs", emptySet()).orEmpty()
        if (view == "favs" && favs.isEmpty()) return "[]"
        val only = if (view == "favs") " AND key IN (" + favs.take(500).joinToString(",") { "'" + it.replace("'", "''") + "'" } + ")" else ""
        val sql = "SELECT id, name, country, logo, key FROM channel WHERE " +
            "(?1 = '' OR id IN (SELECT channel_id FROM channel_lang WHERE lang = ?1)) AND " +
            "(?2 = '*' OR country = ?2) AND " +
            "(?3 = '' OR id IN (SELECT channel_id FROM channel_cat WHERE cat = ?3)) AND " +
            "(?6 = '' OR name LIKE ?6 ESCAPE '\\')$only ORDER BY id LIMIT ?4 OFFSET ?5"
        val text = q.trim().take(60)
        val pattern = if (text.isEmpty()) "" else "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
        val args = arrayOf(
            lang, if (country.isEmpty()) "*" else ctry, cat, limit.coerceIn(1, 200).toString(),
            offset.coerceAtLeast(0).toString(), pattern,
        )
        val out = JSONArray()
        d.rawQuery(sql, args).use {
            while (it.moveToNext()) {
                val key = it.getString(4) ?: ""
                out.put(
                    JSONObject().put("i", it.getLong(0)).put("n", it.getString(1)).put("c", it.getString(2) ?: "")
                        .put("g", it.getString(3) ?: "").put("k", key).put("f", key in favs),
                )
            }
        }
        return out.toString()
    }

    // Alterna favorito por clave estable del canal (el id numerico cambia al regenerar la base). Devuelve el estado nuevo.
    @JavascriptInterface
    @Synchronized
    fun toggleFav(key: String): Boolean {
        if (key.isEmpty()) return false
        val p = prefs(ctx)
        val set = p.getStringSet("iptvFavs", emptySet()).orEmpty().toMutableSet()
        val on = set.add(key)
        if (!on) set.remove(key)
        p.edit().putStringSet("iptvFavs", set).apply()
        return on
    }

    // Canales agregados por el usuario (solo se cargan desde el telefono). Se guardan como JSON [{n, u}] en las preferencias.
    // Su "id" es negativo (-(posicion+1)) y su clave de favorito es "user:<url>".
    private fun mine(): JSONArray = runCatching { JSONArray(prefs(ctx).getString("iptvMine", "[]")) }.getOrDefault(JSONArray())

    private fun listMine(offset: Int, limit: Int): String {
        val all = mine()
        val favs = prefs(ctx).getStringSet("iptvFavs", emptySet()).orEmpty()
        val out = JSONArray()
        for (i in offset.coerceAtLeast(0) until minOf(all.length(), offset.coerceAtLeast(0) + limit.coerceIn(1, 200))) {
            val o = all.getJSONObject(i)
            val key = "user:" + o.getString("u")
            out.put(JSONObject().put("i", -(i + 1).toLong()).put("n", o.getString("n")).put("c", "").put("g", "").put("k", key).put("f", key in favs))
        }
        return out.toString()
    }

    // Agregar y quitar solo desde el telefono: el auto no tiene teclado.
    @JavascriptInterface
    fun canAdd(): Boolean = ctx !is androidx.car.app.CarContext

    @JavascriptInterface
    @Synchronized
    fun addMine(name: String, url: String): Boolean {
        val u = url.trim()
        if (!canAdd() || !(u.startsWith("https://") || u.startsWith("http://"))) return false
        val all = mine()
        for (i in 0 until all.length()) if (all.getJSONObject(i).getString("u") == u) return false
        all.put(JSONObject().put("n", name.trim().ifEmpty { u.substringAfter("://").substringBefore('/') }).put("u", u))
        prefs(ctx).edit().putString("iptvMine", all.toString()).apply()
        return true
    }

    @JavascriptInterface
    @Synchronized
    fun removeMine(id: Long): Boolean {
        if (!canAdd() || id >= 0) return false
        val all = mine()
        val at = (-id - 1).toInt()
        if (at !in 0 until all.length()) return false
        val rest = JSONArray()
        for (i in 0 until all.length()) if (i != at) rest.put(all.get(i))
        prefs(ctx).edit().putString("iptvMine", rest.toString()).apply()
        return true
    }

    @JavascriptInterface
    fun streams(id: Long): String {
        if (id < 0) {
            val all = mine()
            val at = (-id - 1).toInt()
            return if (at in 0 until all.length()) JSONArray().put(JSONArray().put(all.getJSONObject(at).getString("u")).put("")).toString() else "[]"
        }
        val d = open() ?: return "[]"
        val out = JSONArray()
        d.rawQuery("SELECT url, quality FROM stream WHERE channel_id = ?", arrayOf(id.toString())).use {
            while (it.moveToNext()) out.put(JSONArray().put(it.getString(0)).put(it.getString(1) ?: ""))
        }
        return out.toString()
    }
}
