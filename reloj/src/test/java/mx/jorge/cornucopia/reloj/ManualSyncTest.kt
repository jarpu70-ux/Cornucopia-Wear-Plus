package mx.jorge.cornucopia.reloj

import android.content.Context
import android.content.Intent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w240dp-h240dp-round-watch-xhdpi")
class ManualSyncTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val prefs get() = ctx.getSharedPreferences("reloj_productos_manuales", Context.MODE_PRIVATE)
    private val published = java.util.Collections.synchronizedList(ArrayList<String>())
    @Before fun start() {
        prefs.edit().clear().commit()
        Catalogo.dir(ctx).deleteRecursively()
        Catalogo.clearListeners()
        Enlace.transporte = object : Enlace.Transporte {
            override fun telefono(context: Context): String? = null
            override fun enviar(context: Context, nodo: String, path: String, data: ByteArray) {}
            override fun escuchar(context: Context, alRecibir: (String, ByteArray) -> Unit): () -> Unit = {}
            override fun revisarDatos(context: Context) {}
            override fun publicarManual(context: Context, id: String, raw: String) { published.add(raw) }
        }
    }
    @After fun end() {
        prefs.edit().clear().commit()
        Catalogo.clearListeners()
        Enlace.transporte = Enlace.PlayServices
    }
    private fun install(root: JSONObject) {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("catalogo.json")); zip.write(root.toString().toByteArray()); zip.closeEntry()
        }
        Catalogo.install(ctx, bytes.toByteArray().inputStream())
    }

    @Test fun migratesOldRecordAndKeepsUntilMatchingRevision() {
        val p = CatalogoManual.crear("T1", "PRUEBA", mapOf("code" to "2503538", "price" to "003000", "weight" to "00750"))
        prefs.edit().putString(p.id, JSONObject().put("id", p.id).put("seccion", p.seccion)
            .put("nombre", p.name).put("campos", JSONObject(p.campos as Map<*, *>)).toString()).commit()
        assertEquals(1L, JSONObject(CatalogoManual.pendientes(ctx).single().second).getLong("revision"))
        Enlace.sincronizar(ctx)
        val deadline = System.currentTimeMillis() + 5000
        while (published.isEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertTrue(published.isNotEmpty()) // no reachable phone is required to publish
        val p2 = Catalogo.editarT(ctx, "T1", p.id, "weight", "00850")!!
        CatalogoManual.confirmar(ctx, mapOf(p.id to (1L to "ok")))
        assertTrue(CatalogoManual.esLocal(ctx, p.id))
        val item = JSONObject(p2.campos as Map<*, *>).put("id", p.id).put("name", p.name)
        val receipt = JSONObject().put(p.id, JSONObject().put("revision", 2).put("estado", "ok"))
        install(JSONObject().put("hash", "sync").put("secciones", JSONObject().put("T1", org.json.JSONArray().put(item)))
            .put("manuales", receipt))
        assertFalse(CatalogoManual.esLocal(ctx, p.id))
        assertEquals(1, Catalogo.productosT(ctx, "T1").count { it.id == p.id })
        assertEquals("00850", Catalogo.findT(ctx, "T1", p.id)!!.campos["weight"])
    }

    @Test fun generalCatalogueLocalVisibleWithoutPhoneAndNoDuplicate() {
        val p = CatalogoManual.crearCatalogo("PRUEBA", "7501020000023", "EAN13", "0.264", "24")
        assertTrue(CatalogoManual.guardar(ctx, p))
        assertEquals(p, Catalogo.find(ctx, p.id))
        assertTrue(CatalogoManual.esLocal(ctx, p.id))
        assertTrue(runCatching { CatalogoManual.guardar(ctx, p.copy(id = CatalogoManual.crearCatalogo("OTRO", p.payload, p.kind, "", "").id)) }.isFailure)
        val item = JSONObject().put("id", p.id).put("name", p.name).put("payload", p.payload).put("kind", p.kind)
            .put("weight", p.weight).put("price", p.price)
        install(JSONObject().put("hash", "sync").put("productos", org.json.JSONArray().put(item))
            .put("manuales", JSONObject().put(p.id, JSONObject().put("revision", 1).put("estado", "ok"))))
        assertFalse(CatalogoManual.esLocal(ctx, p.id))
        assertEquals(1, Catalogo.productos(ctx).count { it.id == p.id })
        val screen = Robolectric.buildActivity(CatalogoActivity::class.java).setup().get()
        val found = ArrayList<View>()
        screen.window.decorView.findViewsWithText(found, "+ NUEVO PRODUCTO", View.FIND_VIEWS_WITH_TEXT)
        assertTrue(found.isNotEmpty())
    }

    @Test fun numericBarcodeInputPreservesLongCodesAndLeadingZeroes() {
        val a = Robolectric.buildActivity(TecladoActivity::class.java, Intent(ctx, TecladoActivity::class.java)
            .putExtra(TecladoActivity.EXTRA_KEY, "payload").putExtra(TecladoActivity.EXTRA_CODIGO, true)
            .putExtra(TecladoActivity.EXTRA_DIGITS, 0)).setup().get()
        val digits = "0032057250353800001"
        for (c in digits) a.escribir(c.toString())
        a.escribir("."); assertEquals(digits, a.texto)
        a.aceptar(); assertTrue(a.isFinishing)
    }
}
