package mx.jorge.cornucopia.reloj

import android.app.Activity
import android.app.AlertDialog
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.text.InputFilter
import android.widget.EditText
import android.widget.Toast
import androidx.wear.input.RemoteInputIntentHelper
import mx.jorge.cornucopia.CatalogInput

/** Alta manual de un producto del catálogo: los mismos campos que en la ficha del teléfono. */
class NuevoCatalogoActivity : Activity() {
    companion object {
        const val EXTRA_ID = "id"
        private const val REQ_TEXT = 41
        private const val REQ_NUM = 42
    }
    private lateinit var scroll: RotaryScrollView
    private var id: String? = null
    private var nombre = ""
    private var kind = "EAN13"
    private var payload = ""
    private var weight = ""
    private var price = ""
    private var pending = ""
    private var error = ""
    private var saving = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        id = state?.getString("id") ?: intent.getStringExtra(EXTRA_ID)
        val p = id?.let { Catalogo.find(this, it) }
        if (id != null && !CatalogoManual.esLocal(this, id)) { finish(); return }
        nombre = state?.getString("nombre") ?: p?.name.orEmpty()
        kind = state?.getString("kind") ?: p?.kind ?: "EAN13"
        payload = state?.getString("payload") ?: p?.payload.orEmpty()
        weight = state?.getString("weight") ?: p?.weight.orEmpty()
        price = state?.getString("price") ?: p?.price.orEmpty()
        pending = state?.getString("pending").orEmpty()
        scroll = RotaryScrollView(this).apply { setBackgroundColor(Ui.BG) }
        setContentView(scroll)
        build()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("id", id); out.putString("nombre", nombre); out.putString("kind", kind)
        out.putString("payload", payload); out.putString("weight", weight); out.putString("price", price)
        out.putString("pending", pending)
    }

    override fun onResume() {
        super.onResume()
        if (::scroll.isInitialized) Ui.focusForRotary(scroll)
    }

    private fun build() {
        if (isFinishing || isDestroyed) return
        val side = Ui.screenPx(this)
        val width = (side * 0.71f).toInt()
        val content = Ui.column(this).apply {
            setPadding((side * 0.1f).toInt(), dp(6), (side * 0.1f).toInt(), (side * 0.19f).toInt())
        }
        content.addView(Ui.clock(this))
        content.addView(Ui.text(this, "NUEVO PRODUCTO", 14f, Ui.LAV), Ui.wrap(dp(3)))
        content.addView(Ui.text(this, "CATÁLOGO", 10f, Ui.MUTED), Ui.wrap(dp(2)))
        fun label(value: String) {
            content.addView(Ui.text(this, value, 10f, Ui.MUTED, lines = 2), Ui.widthPx(this, width, dp(7)))
        }
        fun button(value: String, primary: Boolean = false, action: () -> Unit) {
            content.addView(Ui.button(this, value, primary, sizeSp = 11f).apply {
                setOnClickListener { action() }
            }, Ui.widthPx(this, width, dp(3)))
        }
        label("NOMBRE")
        button(nombre.ifBlank { "INGRESAR NOMBRE" }) { openText("nombre", "NOMBRE", nombre) }
        label("TIPO DE CÓDIGO")
        button(Codigo.kind(kind).label) {
            val kinds = BarcodeKind.values()
            AlertDialog.Builder(this).setTitle("TIPO DE CÓDIGO")
                .setItems(kinds.map { it.label }.toTypedArray()) { _, which ->
                    kind = kinds[which].name; error = ""; build()
                }.setNegativeButton("CANCELAR", null).show()
        }
        label("CÓDIGO")
        button(payload.ifEmpty { "INGRESAR CÓDIGO" }) { openNumber("payload", payload, true) }
        if (kind == "CODE128") button("CÓDIGO CON LETRAS") { openText("payload", "CODE 128", payload) }
        label("PESO KG (OPCIONAL)")
        button(weight.ifEmpty { "INGRESAR PESO" }) { openNumber("weight", weight, false) }
        label("PRECIO APROX. (OPCIONAL)")
        button(price.ifEmpty { "INGRESAR PRECIO" }) { openNumber("price", price, false) }
        label("FOTO · PENDIENTE EN TELÉFONO")
        if (error.isNotBlank()) content.addView(Ui.text(this, error.uppercase(), 10f, Ui.WARN, lines = 5),
            Ui.widthPx(this, width, dp(6)))
        button("GUARDAR Y SINCRONIZAR", true) { guardar() }
        content.addView(Ui.text(this, "PUEDES GUARDAR SIN CONEXIÓN.", 9f, Ui.MUTED, lines = 2), Ui.widthPx(this, width, dp(7)))
        val y = scroll.scrollY
        scroll.removeAllViews(); scroll.addView(content)
        scroll.post { scroll.scrollTo(0, y) }
    }

    private fun openNumber(key: String, actual: String, code: Boolean) {
        pending = key
        startActivityForResult(Intent(this, TecladoActivity::class.java)
            .putExtra(TecladoActivity.EXTRA_KEY, key)
            .putExtra(TecladoActivity.EXTRA_LABEL, if (code) Codigo.kind(kind).label else if (key == "weight") "PESO KG" else "PRECIO")
            .putExtra(TecladoActivity.EXTRA_VALUE, if (code && !actual.matches(Regex("[0-9]+"))) "" else actual)
            .putExtra(TecladoActivity.EXTRA_DIGITS, if (code) CatalogInput.digits(kind) else 0)
            .putExtra(TecladoActivity.EXTRA_CODIGO, code)
            .putExtra(TecladoActivity.EXTRA_OPCIONAL, !code), REQ_NUM)
    }

    private fun openText(key: String, label: String, actual: String) {
        pending = key
        val input = RemoteInput.Builder("manual_catalogo").setLabel(label).build()
        val i = RemoteInputIntentHelper.createActionRemoteInputIntent()
        RemoteInputIntentHelper.putRemoteInputsExtra(i, listOf(input))
        try { startActivityForResult(i, REQ_TEXT) }
        catch (_: Exception) {
            val field = EditText(this).apply {
                setSingleLine(true); filters = arrayOf(InputFilter.LengthFilter(if (key == "nombre") 120 else 80))
                setText(actual)
            }
            AlertDialog.Builder(this).setTitle(label).setView(field)
                .setPositiveButton("OK") { _, _ -> applyValue(key, field.text.toString()) }
                .setNegativeButton("CANCELAR", null).show()
        }
    }

    private fun applyValue(key: String, raw: String) {
        when (key) {
            "nombre" -> nombre = raw.trim()
            "payload" -> payload = raw
            "weight" -> weight = raw
            "price" -> price = raw
        }
        pending = ""; error = ""; build()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        if (requestCode == REQ_TEXT) {
            val value = RemoteInput.getResultsFromIntent(data)?.getCharSequence("manual_catalogo")?.toString() ?: return
            applyValue(pending, value)
        } else if (requestCode == REQ_NUM) {
            val key = data.getStringExtra(TecladoActivity.EXTRA_KEY) ?: return
            if (key != pending) return
            applyValue(key, data.getStringExtra(TecladoActivity.EXTRA_VALUE) ?: return)
        }
    }

    private fun guardar() {
        if (saving) return
        saving = true
        val p = CatalogoManual.crearCatalogo(nombre, payload, kind, weight, price).let { draft ->
            id?.let { draft.copy(id = it) } ?: draft
        }
        val result = runCatching {
            check(id == null || CatalogoManual.esLocal(this, id)) { "YA SINCRONIZADO · EDITA EN EL TELÉFONO" }
            check(CatalogoManual.guardar(this, p)) { "NO SE PUDO GUARDAR" }
        }
        if (result.isFailure) {
            saving = false; error = result.exceptionOrNull()?.message ?: "REVISA LOS CAMPOS"; build(); return
        }
        Toast.makeText(this, "GUARDADO · PENDIENTE DE SINCRONIZAR", Toast.LENGTH_SHORT).show()
        if (id == null) startActivity(Intent(this, FichaActivity::class.java).putExtra(FichaActivity.EXTRA_ID, p.id))
        finish()
    }
}
