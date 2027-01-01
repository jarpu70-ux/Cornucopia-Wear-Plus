package mx.jorge.cornucopia

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** The watch publishes persistent DataItems; the catalogue snapshot carries durable receipts. */
object WatchManual {
    const val PREFIX = "/cornucopia/manual/"
    private val validId = Regex("local-wear-[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
    private val fields = mapOf(
        "T1" to listOf("code","price","weight"), "T1.3" to listOf("code","price","weight"),
        "T1.2" to listOf("first","second","third","measure","suffix"),
        "T2" to listOf("productCode","quantity","unitPrice"), "T3" to listOf("code","price","weight"),
        "CATALOGO" to listOf("payload","kind","weight","price")
    )

    fun procesar(context: Context, path: String, raw: String): Boolean {
        if (!path.startsWith(PREFIX) || raw.length > 4096) return false
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return false
        val id = o.optString("id")
        val section = o.optString("seccion")
        val keys = fields[section] ?: return false
        val revision = o.optLong("revision", 0)
        if (!validId.matches(id) || path != PREFIX + id || revision <= 0) return false
        val record = JSONObject().put("id", id).put("name", o.optString("nombre").trim())
        val campos = o.optJSONObject("campos") ?: return false
        var error = ""
        try {
            val name = record.getString("name")
            require(name.isNotBlank() && name.length <= 120) { "NOMBRE NO VÁLIDO" }
            require(campos.length() == keys.size) { "CAMPOS INCOMPLETOS" }
            for (key in keys) {
                val value = campos.get(key) as? String ?: throw IllegalArgumentException("CAMPO NO VÁLIDO")
                require(value.length <= 120) { "CAMPO DEMASIADO LARGO" }
                record.put(key, value)
            }
            fun v(key: String) = record.getString(key)
            when (section) {
                "T1" -> FormulaEngine.calculateT1(v("code"), v("price"), v("weight"))
                "T1.3" -> FormulaEngine.calculateT13(v("code"), v("price"), v("weight"))
                "T1.2" -> FormulaEngine.calculateT12(v("first"), v("second"), v("third"), v("measure"), v("suffix"))
                "T2" -> FormulaEngine.calculateT2(v("quantity"), v("unitPrice"), v("productCode"))
                "T3" -> FormulaEngine.calculateT3(v("code"), v("price"), v("weight"))
                "CATALOGO" -> CatalogInput.validate(v("kind"), v("payload"), v("name"), v("weight"), v("price"))
                else -> throw IllegalArgumentException("SECCIÓN DESCONOCIDA")
            }
        } catch (e: Exception) {
            error = (e.message ?: "REVISA LOS CAMPOS").uppercase().take(160)
        }
        val changed = CatalogStore(context).importWatchProduct(section, id, revision, record, error)
        WatchLink.markWatchSeen(context)
        if (changed) {
            CatalogBackup.markChanged(context)
            WatchLink.catalogChanged(context)
        }
        return changed
    }

    /** Re-read persistent items when opening the phone or when the watch requests a sync. */
    fun revisar(context: Context) {
        if (!WatchLink.watchSeen(context)) return
        runCatching {
            val buffer = Tasks.await(Wearable.getDataClient(context).dataItems, 15, TimeUnit.SECONDS)
            try {
                for (item in buffer) {
                    val path = item.uri.path ?: continue
                    if (!path.startsWith(PREFIX)) continue
                    runCatching { procesar(context, path, DataMapItem.fromDataItem(item).dataMap.getString("registro", "")) }
                }
            } finally { buffer.release() }
        }
    }
}
