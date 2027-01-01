package mx.jorge.cornucopia

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WatchManualTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val originalSender = WatchLink.sender
    @Before fun setup() {
        ctx.getSharedPreferences("cod_catalog_v1", Context.MODE_PRIVATE).edit().clear().commit()
        ctx.getSharedPreferences("cornucopia_reloj", Context.MODE_PRIVATE).edit().clear().commit()
        WatchLink.sender = object: WatchLink.Sender {
            override fun putData(context: Context, path: String, values: Map<String, Any>) {}
            override fun sendMessage(context: Context, nodeId: String, path: String, data: ByteArray) {}
        }
    }
    @After fun cleanup() { WatchLink.sender = originalSender }

    private fun packet(section: String, fields: Map<String, String>, id: String = "local-wear-" + UUID.randomUUID(),
                       revision: Long = 1L): JSONObject =
        JSONObject().put("id", id).put("seccion", section).put("nombre", "Prueba del reloj")
            .put("revision", revision).put("campos", JSONObject(fields as Map<*, *>))
    private fun send(o: JSONObject) = WatchManual.procesar(ctx, WatchManual.PREFIX + o.getString("id"), o.toString())
    private fun receipt(o: JSONObject) = CatalogStore(ctx).watchReceiptSummary().getJSONObject(o.getString("id"))

    @Test fun importsAllSectionsWithSameFormulaAndNoDuplicateOnReplay() {
        val records = listOf(
            packet("T1", mapOf("code" to "2503538", "price" to "003000", "weight" to "00750")),
            packet("T1.3", mapOf("code" to "2503538", "price" to "003000", "weight" to "00750")),
            packet("T1.2", mapOf("first" to "1234567", "second" to "00000", "third" to "1", "measure" to "00001", "suffix" to "A")),
            packet("T2", mapOf("productCode" to "1234567", "quantity" to "1", "unitPrice" to "1.23")),
            packet("T3", mapOf("code" to "12345678", "price" to "23.4457", "weight" to "1"))
        )
        val expected = listOf("2503538003000007509", "2503538003000007507", "1234567000001000014", "1234567001234", "123456780023454")
        for ((i, o) in records.withIndex()) {
            assertTrue(send(o)); assertFalse(send(o))
            assertEquals("ok", receipt(o).getString("estado"))
            val p = WatchPrinter.tProduct(ctx, o.getString("seccion"), o.getString("id"), null)
            assertEquals(expected[i], p.payload)
        }
        val s = CatalogStore(ctx); val t1id = records[0].getString("id")
        assertEquals(1, s.t1.count { it.id == t1id })
        val newer = JSONObject(records[0].toString()).put("revision", 2)
        newer.getJSONObject("campos").put("weight", "00850")
        assertTrue(send(newer))
        assertEquals("00850", s.t1.single { it.id == t1id }.weight)
        assertFalse(send(records[0])) // out-of-order old revision
        val old = s.t1.single { it.id == t1id }
        s.saveT1(CatalogStore.T1Item(old.id, old.name, old.code, "007000", old.weight))
        val newerAgain = JSONObject(newer.toString()).put("revision", 3)
        assertTrue(send(newerAgain))
        assertNotEquals("ok", receipt(newerAgain).getString("estado"))
        assertEquals("007000", s.t1.single { it.id == t1id }.price)
    }

    @Test fun catalogueValidatesAvoidsDuplicateAndDoesNotRequirePhoto() {
        val o = packet("CATALOGO", mapOf("kind" to "EAN13", "payload" to "7501020000023",
            "weight" to "0.264", "price" to "24"))
        assertTrue(send(o)); assertFalse(send(o))
        val store = CatalogStore(ctx)
        val p = store.findScanned(o.getString("id"))!!
        assertEquals("7501020000023", p.payload); assertEquals("0.264", p.weight); assertEquals("24", p.price)
        assertFalse(ProductPhotos.has(ctx, p.id))
        val other = packet("CATALOGO", mapOf("kind" to "EAN13", "payload" to p.payload, "weight" to "", "price" to ""))
        assertTrue(send(other))
        assertEquals("CÓDIGO YA REGISTRADO EN TELÉFONO", receipt(other).getString("estado"))
        assertEquals(1, store.scanned.count { it.payload == p.payload })
        val invalid = packet("CATALOGO", mapOf("kind" to "EAN13", "payload" to "7501020000024", "weight" to "", "price" to ""))
        assertTrue(send(invalid)); assertNotEquals("ok", receipt(invalid).getString("estado"))
        assertNull(store.findScanned(invalid.getString("id")))
        store.moveScannedToTrash(p.id)
        assertFalse(send(o))
        assertNull(store.findScanned(p.id))
        val newer = JSONObject(o.toString()).put("revision", 2)
        assertTrue(send(newer)); assertNotEquals("ok", receipt(newer).getString("estado"))
        assertNull(store.findScanned(p.id))
    }
}
