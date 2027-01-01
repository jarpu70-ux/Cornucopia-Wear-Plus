package mx.jorge.cornucopia.reloj

import android.content.Context
import android.os.Bundle
import mx.jorge.cornucopia.CatalogInput
import org.json.JSONObject
import java.util.UUID

/** Pending creations are durable until the phone confirms the same revision. */
object CatalogoManual {
    private const val PREFS = "reloj_productos_manuales"
    private const val PREFIX = "local-wear-"
    const val CATALOGO = "CATALOGO"

    // Prefix is an identity format, not an indication that a synced product is still local.
    fun esLocal(id: String?): Boolean = id?.startsWith(PREFIX) == true
    fun esLocal(context: Context, id: String?): Boolean = id != null && prefs(context).contains(id)

    fun crear(seccion: String, nombre: String, campos: Map<String, String>): ProductoT =
        ProductoT(seccion, PREFIX + UUID.randomUUID(), nombre.trim(), LinkedHashMap(campos))

    fun crearCatalogo(name: String, payload: String, kind: String, weight: String, price: String): Producto =
        Producto(PREFIX + UUID.randomUUID(), name.trim(), payload, kind, weight, price, false)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun serializar(p: ProductoT, revision: Long = 1L): JSONObject =
        JSONObject().put("seccion", p.seccion).put("id", p.id)
            .put("nombre", p.name).put("campos", JSONObject(p.campos as Map<*, *>)).put("revision", revision)

    private fun serializar(p: Producto, revision: Long = 1L): JSONObject =
        JSONObject().put("seccion", CATALOGO).put("id", p.id).put("nombre", p.name)
            .put("campos", JSONObject().put("payload", p.payload).put("kind", p.kind)
                .put("weight", p.weight).put("price", p.price)).put("revision", revision)

    private fun leer(value: String): ProductoT? = runCatching {
        val o = JSONObject(value)
        val id = o.getString("id")
        val seccion = o.getString("seccion")
        if (!esLocal(id) || Secciones.get(seccion) == null) return@runCatching null
        val c = o.getJSONObject("campos")
        val campos = c.keys().asSequence().associateWith { c.getString(it) }
        ProductoT(seccion, id, o.getString("nombre"), campos)
    }.getOrNull()

    private fun leerCatalogo(value: String): Producto? = runCatching {
        val o = JSONObject(value)
        if (o.getString("seccion") != CATALOGO || !esLocal(o.getString("id"))) return@runCatching null
        val c = o.getJSONObject("campos")
        Producto(o.getString("id"), o.getString("nombre"), c.getString("payload"), c.getString("kind"),
            c.getString("weight"), c.getString("price"), false)
    }.getOrNull()

    @Synchronized
    fun productos(context: Context, seccion: String): List<ProductoT> =
        prefs(context).all.values.mapNotNull { (it as? String)?.let(::leer) }
            .filter { it.seccion == seccion }.sortedWith(compareBy<ProductoT> { it.name.lowercase() }.thenBy { it.id })

    @Synchronized
    fun catalogo(context: Context): List<Producto> =
        prefs(context).all.values.mapNotNull { (it as? String)?.let(::leerCatalogo) }

    private fun registro(context: Context, id: String): JSONObject? =
        prefs(context).getString(id, null)?.let { runCatching { JSONObject(it) }.getOrNull() }

    private fun revision(context: Context, id: String): Long =
        (registro(context, id)?.optLong("revision", 1L) ?: 0L) + 1L

    @Synchronized
    fun guardar(context: Context, p: ProductoT): Boolean {
        require(esLocal(p.id) && p.name.isNotBlank())
        Secciones.calcular(p)
        return escribir(context, p.id, serializar(p, revision(context, p.id)))
    }

    @Synchronized
    fun guardar(context: Context, p: Producto): Boolean {
        require(esLocal(p.id) && !p.foto)
        require(esLocal(context, p.id) || Catalogo.copia(context).productos.none { it.id == p.id }) { "YA SINCRONIZADO · EDITA EN TELÉFONO" }
        CatalogInput.validate(p.kind, p.payload, p.name, p.weight, p.price)
        require(Catalogo.productos(context).none { it.id != p.id && it.payload == p.payload }) { "CÓDIGO YA REGISTRADO" }
        return escribir(context, p.id, serializar(p, revision(context, p.id)))
    }

    private fun escribir(context: Context, id: String, o: JSONObject): Boolean {
        val ok = prefs(context).edit().putString(id, o.toString()).commit()
        if (ok) {
            Catalogo.notifyChanged()
            Enlace.publicarManual(context, id)
        }
        return ok
    }

    @Synchronized
    fun editar(context: Context, seccion: String, id: String, campo: String, valor: String): ProductoT? {
        val p = productos(context, seccion).firstOrNull { it.id == id } ?: return null
        val field = Secciones.get(seccion)?.campos?.firstOrNull { it.key == campo } ?: return null
        val valido = if (campo == "suffix") valor.matches(Regex("[A-Za-z0-9]"))
            else Secciones.problema(field, valor) == null &&
                (campo != "unitPrice" || valor.count { it in '0'..'9' } <= 4)
        if (!valido) return null
        val updated = p.copy(campos = p.campos + (campo to valor))
        // Preserve intermediate entries locally; the phone independently validates before accepting.
        if (!escribir(context, id, serializar(updated, revision(context, id)))) return null
        return updated
    }

    /** Old records had no revision; they migrate automatically to revision 1. */
    @Synchronized
    fun pendientes(context: Context): List<Pair<String, String>> =
        prefs(context).all.mapNotNull { (id, value) ->
            if (!esLocal(id) || value !is String) return@mapNotNull null
            val o = runCatching { JSONObject(value) }.getOrNull() ?: return@mapNotNull null
            if (o.optString("id") != id || (leer(value) == null && leerCatalogo(value) == null)) return@mapNotNull null
            o.put("revision", o.optLong("revision", 1L)).remove("error")
            id to o.toString()
        }

    @Synchronized
    fun estado(context: Context, id: String): String {
        val o = registro(context, id) ?: return ""
        return o.optString("error").ifEmpty { "PENDIENTE DE SINCRONIZAR" }
    }

    @Synchronized
    fun confirmar(context: Context, recibos: Map<String, Pair<Long, String>>) {
        val editor = prefs(context).edit()
        val confirmados = ArrayList<String>()
        var cambio = false
        for ((id, receipt) in recibos) {
            val local = registro(context, id) ?: continue
            if (receipt.first != local.optLong("revision", 1L)) continue
            if (receipt.second == "ok") {
                editor.remove(id); confirmados.add(id); cambio = true
            } else if (receipt.second.isNotBlank() && local.optString("error") != receipt.second) {
                editor.putString(id, local.put("error", receipt.second).toString()); cambio = true
            }
        }
        if (cambio && editor.commit()) {
            for (id in confirmados) Enlace.retirarManual(context, id)
            Catalogo.notifyChanged()
        }
    }

    @Synchronized
    fun eliminar(context: Context, id: String): Boolean {
        if (!esLocal(context, id)) return false
        val ok = prefs(context).edit().remove(id).commit()
        if (ok) { Enlace.retirarManual(context, id); Catalogo.notifyChanged() }
        return ok
    }

    /** Ephemeral print-only records never enter the synchronization queue. */
    fun bundle(p: ProductoT): Bundle = Bundle().apply { putString("producto", serializar(p).toString()) }

    fun desdeBundle(value: Bundle?): ProductoT? {
        val p = value?.getString("producto")?.let(::leer) ?: return null
        return runCatching { Secciones.calcular(p); p }.getOrNull()
    }
}
