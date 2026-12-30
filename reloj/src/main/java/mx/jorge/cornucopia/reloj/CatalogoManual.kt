package mx.jorge.cornucopia.reloj

import android.content.Context
import android.os.Bundle
import org.json.JSONObject
import java.util.UUID

/** Products entered on the watch remain local; a phone catalogue refresh cannot erase them. */
object CatalogoManual {
    private const val PREFS = "reloj_productos_manuales"
    private const val PREFIX = "local-wear-"

    fun esLocal(id: String?): Boolean = id?.startsWith(PREFIX) == true

    fun crear(seccion: String, nombre: String, campos: Map<String, String>): ProductoT =
        ProductoT(seccion, PREFIX + UUID.randomUUID(), nombre.trim(), LinkedHashMap(campos))

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun serializar(p: ProductoT): String {
        val campos = JSONObject()
        p.campos.forEach { (k, v) -> campos.put(k, v) }
        return JSONObject().put("seccion", p.seccion).put("id", p.id)
            .put("nombre", p.name).put("campos", campos).toString()
    }

    private fun leer(value: String): ProductoT? = runCatching {
        val o = JSONObject(value)
        val id = o.getString("id")
        val seccion = o.getString("seccion")
        if (!esLocal(id) || Secciones.get(seccion) == null) return@runCatching null
        val c = o.getJSONObject("campos")
        val campos = c.keys().asSequence().associateWith { c.getString(it) }
        ProductoT(seccion, id, o.getString("nombre"), campos)
    }.getOrNull()

    @Synchronized
    fun productos(context: Context, seccion: String): List<ProductoT> =
        prefs(context).all.values.mapNotNull { (it as? String)?.let(::leer) }
            .filter { it.seccion == seccion }.sortedWith(compareBy<ProductoT> { it.name.lowercase() }.thenBy { it.id })

    /** New records must be fully validated by the unchanged formula engine. */
    @Synchronized
    fun guardar(context: Context, p: ProductoT): Boolean {
        require(esLocal(p.id) && p.name.isNotBlank())
        Secciones.calcular(p)
        val ok = prefs(context).edit().putString(p.id, serializar(p)).commit()
        if (ok) Catalogo.notifyChanged()
        return ok
    }

    /** Editing is local, including intermediate values that may temporarily exceed the amount limit. */
    @Synchronized
    fun editar(context: Context, seccion: String, id: String, campo: String, valor: String): ProductoT? {
        val p = productos(context, seccion).firstOrNull { it.id == id } ?: return null
        val field = Secciones.get(seccion)?.campos?.firstOrNull { it.key == campo } ?: return null
        val valido = if (campo == "suffix") valor.matches(Regex("[A-Za-z0-9]"))
            else Secciones.problema(field, valor) == null &&
                (campo != "unitPrice" || valor.count { it in '0'..'9' } <= 4)
        if (!valido) return null
        val updated = p.copy(campos = p.campos + (campo to valor))
        if (!prefs(context).edit().putString(id, serializar(updated)).commit()) return null
        Catalogo.notifyChanged()
        return updated
    }

    @Synchronized
    fun eliminar(context: Context, id: String): Boolean {
        if (!esLocal(id)) return false
        val ok = prefs(context).edit().remove(id).commit()
        if (ok) Catalogo.notifyChanged()
        return ok
    }

    /** An ephemeral record travels with the confirmation screen; nothing is written to the catalogue. */
    fun bundle(p: ProductoT): Bundle = Bundle().apply { putString("producto", serializar(p)) }

    fun desdeBundle(value: Bundle?): ProductoT? {
        val p = value?.getString("producto")?.let(::leer) ?: return null
        return runCatching { Secciones.calcular(p); p }.getOrNull()
    }
}
