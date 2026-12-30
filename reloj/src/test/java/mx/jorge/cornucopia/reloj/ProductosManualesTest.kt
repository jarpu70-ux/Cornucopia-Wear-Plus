package mx.jorge.cornucopia.reloj

import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.test.core.app.ApplicationProvider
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
class ProductosManualesTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun preparar() {
        ctx.getSharedPreferences("reloj_productos_manuales", Context.MODE_PRIVATE).edit().clear().commit()
        Directo.setActivo(ctx, false)
        Catalogo.clearListeners()
        Catalogo.dir(ctx).deleteRecursively()
    }

    @After fun limpiar() {
        ctx.getSharedPreferences("reloj_productos_manuales", Context.MODE_PRIVATE).edit().clear().commit()
        Catalogo.clearListeners()
    }

    private fun t1() = CatalogoManual.crear("T1", "Producto de prueba",
        mapOf("code" to "2503538", "price" to "003000", "weight" to "00750"))

    @Test fun formulasSinCambiosYSufijoVisual() {
        val p = t1()
        assertEquals("2503538003000007509", Secciones.calcular(p).payload)
        assertEquals("2503538003000007507", Secciones.calcular(p.copy(seccion = "T1.3")).payload)
        val t12 = CatalogoManual.crear("T1.2", "T12", mapOf("first" to "1234567", "second" to "00000",
            "third" to "1", "measure" to "00001", "suffix" to "A"))
        val c = Secciones.calcular(t12)
        assertEquals("1234567000001000014", c.payload)
        assertEquals(c.payload + "A", c.display)
        val t2 = CatalogoManual.crear("T2", "T2", mapOf("productCode" to "1234567", "quantity" to "1", "unitPrice" to "1.23"))
        assertEquals("1234567001234", Secciones.calcular(t2).payload)
        val t3 = CatalogoManual.crear("T3", "T3", mapOf("code" to "12345678", "price" to "23.4457", "weight" to "1"))
        assertEquals("123456780023454", Secciones.calcular(t3).payload)
    }

    @Test fun persisteSinConvertirseEnUnCambioParaTelefono() {
        val p = t1()
        assertTrue(CatalogoManual.guardar(ctx, p))
        assertEquals(p, Catalogo.findT(ctx, "T1", p.id))
        val edited = Catalogo.editarT(ctx, "T1", p.id, "price", "003250")!!
        assertEquals("003250", edited.campos["price"])
        assertFalse(edited.pendiente)
        assertFalse(Catalogo.pendientesPorMandar(ctx).any { it.id == p.id })
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use {
            it.putNextEntry(ZipEntry("catalogo.json"))
            it.write("""{"hash":"nuevo","productos":[],"secciones":{}}""".toByteArray())
            it.closeEntry()
        }
        Catalogo.install(ctx, bytes.toByteArray().inputStream())
        assertEquals(edited, Catalogo.findT(ctx, "T1", p.id))
        assertTrue(CatalogoManual.eliminar(ctx, p.id))
        assertNull(Catalogo.findT(ctx, "T1", p.id))
    }

    @Test fun temporalNoGuardadoYNoSeEnviaAlTelefono() {
        val p = t1()
        assertEquals(p, CatalogoManual.desdeBundle(CatalogoManual.bundle(p)))
        assertNull(Catalogo.findT(ctx, "T1", p.id))
        val i = Intent(ctx, ImprimirActivity::class.java)
            .putExtra(ImprimirActivity.EXTRA_ID, p.id)
            .putExtra(ImprimirActivity.EXTRA_SECCION, p.seccion)
            .putExtra(ImprimirActivity.EXTRA_MANUAL, CatalogoManual.bundle(p))
        val activity = Robolectric.buildActivity(ImprimirActivity::class.java, i).setup().get()
        fun buscar(v: View): Button? {
            if (v is Button && v.text.toString() == "IMPRIMIR") return v
            if (v is ViewGroup) for (j in 0 until v.childCount) buscar(v.getChildAt(j))?.let { return it }
            return null
        }
        val button = buscar(activity.findViewById(android.R.id.content))
        assertNotNull(button)
        button!!.performClick()
        assertEquals(ImprimirActivity.Fase.ERROR, activity.fase)
        assertNull(Catalogo.findT(ctx, "T1", p.id))
    }
}
