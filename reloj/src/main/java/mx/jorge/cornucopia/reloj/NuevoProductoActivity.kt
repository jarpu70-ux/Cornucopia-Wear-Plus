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

/** Entry for a single T product; saved records synchronize, print-only records remain temporary. */
class NuevoProductoActivity : Activity() {
    companion object {
        const val EXTRA_SECCION = "seccion"
        private const val REQ_NUM = 21
        private const val REQ_TEXT = 22
        private const val NAME = "_nombre"
    }

    private lateinit var seccion: Secciones.Seccion
    private lateinit var scroll: RotaryScrollView
    private val campos = LinkedHashMap<String, String>()
    private var nombre = ""
    private var pending = ""
    private var sequence = -1
    private var saving = false
    private var error = ""

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        seccion = Secciones.get(intent.getStringExtra(EXTRA_SECCION)) ?: run { finish(); return }
        nombre = state?.getString("nombre").orEmpty()
        pending = state?.getString("pending").orEmpty()
        sequence = state?.getInt("sequence", -1) ?: -1
        val data = state?.getBundle("campos")
        seccion.campos.forEach { field -> campos[field.key] = data?.getString(field.key).orEmpty() }
        scroll = RotaryScrollView(this).apply { setBackgroundColor(Ui.BG) }
        setContentView(scroll)
        build()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("nombre", nombre)
        out.putString("pending", pending)
        out.putInt("sequence", sequence)
        out.putBundle("campos", Bundle().apply { campos.forEach { (k, v) -> putString(k, v) } })
    }

    override fun onResume() {
        super.onResume()
        if (::scroll.isInitialized) Ui.focusForRotary(scroll)
    }

    private fun draft() = CatalogoManual.crear(seccion.key, nombre.ifBlank { "PRODUCTO MANUAL" }, campos)

    private fun problema(c: Secciones.Campo, v: String): String? {
        if (c.key == "suffix") return if (v.matches(Regex("[A-Za-z0-9]"))) null else "SUFIJO: UNA LETRA O DÍGITO"
        if (c.key == "unitPrice" && v.count { it in '0'..'9' } > 4) return "MÁXIMO 4 DÍGITOS"
        return Secciones.problema(c, v)
    }

    private fun calculo(): Secciones.Calculo {
        for (c in seccion.campos) problema(c, campos[c.key].orEmpty())?.let {
            throw IllegalArgumentException(c.label + ": " + it)
        }
        return Secciones.calcular(draft())
    }

    private fun build() {
        if (isFinishing || isDestroyed) return
        val side = Ui.screenPx(this)
        val width = (side * 0.72f).toInt()
        val content = Ui.column(this).apply {
            setPadding((side * 0.1f).toInt(), dp(6), (side * 0.1f).toInt(), (side * 0.19f).toInt())
        }
        content.addView(Ui.clock(this))
        content.addView(Ui.text(this, "NUEVO PRODUCTO", 14f, Ui.LAV), Ui.wrap(dp(3)))
        content.addView(Ui.text(this, seccion.titulo, 10f, Ui.MUTED), Ui.wrap(dp(2)))
        fun button(label: String, primary: Boolean = false, action: () -> Unit) {
            content.addView(Ui.button(this, label, primary, sizeSp = 11f).apply {
                setOnClickListener { action() }
            }, Ui.widthPx(this, width, dp(6)))
        }
        button("DICTAR CAMPOS", true) { error = ""; sequence = 0; next() }
        button(if (nombre.isBlank()) "NOMBRE (OPCIONAL)" else "NOMBRE: " + nombre) {
            sequence = -1
            openText(NAME, "NOMBRE", nombre)
        }
        for (c in seccion.campos) {
            val value = campos[c.key].orEmpty()
            content.addView(Ui.text(this, if (c.key == "suffix") "SUFIJO · 1 LETRA O DÍGITO" else c.label,
                9f, Ui.MUTED, lines = 2), Ui.widthPx(this, width, dp(5)))
            button(value.ifEmpty { "INGRESAR" }) {
                sequence = -1
                openField(c, false)
            }
        }
        val result = runCatching { calculo() }
        result.getOrNull()?.let { calc ->
            content.addView(Ui.text(this, calc.display, 11.5f, Ui.LAV, lines = 3), Ui.widthPx(this, width, dp(10)))
            for ((label, value) in calc.extras) {
                content.addView(Ui.text(this, label + " · " + value, 10f, Ui.TEXT, lines = 2), Ui.widthPx(this, width, dp(3)))
            }
        }
        val mensaje = error.ifBlank {
            if (result.isFailure && campos.values.all { it.isNotBlank() })
                result.exceptionOrNull()?.message.orEmpty() else ""
        }
        if (mensaje.isNotBlank()) content.addView(Ui.text(this, mensaje.uppercase(), 10f, Ui.WARN, lines = 5),
            Ui.widthPx(this, width, dp(5)))
        button("SOLO IMPRIMIR", true) { imprimir() }
        button("GUARDAR Y SINCRONIZAR") { guardar() }
        content.addView(Ui.text(this, "SE ENVÍA AL TELÉFONO CUANDO HAYA CONEXIÓN.", 9f,
            Ui.MUTED, lines = 4), Ui.widthPx(this, width, dp(6)))
        val y = scroll.scrollY
        scroll.removeAllViews()
        scroll.addView(content)
        scroll.post { scroll.scrollTo(0, y) }
    }

    private fun openField(c: Secciones.Campo, auto: Boolean) {
        pending = c.key
        if (c.key == "suffix") {
            openText(c.key, "SUFIJO · UNA LETRA O DÍGITO", campos[c.key].orEmpty())
            return
        }
        startActivityForResult(Intent(this, TecladoActivity::class.java)
            .putExtra(TecladoActivity.EXTRA_KEY, c.key)
            .putExtra(TecladoActivity.EXTRA_LABEL, c.label)
            .putExtra(TecladoActivity.EXTRA_VALUE, campos[c.key].orEmpty())
            .putExtra(TecladoActivity.EXTRA_DIGITS, c.digitos)
            .putExtra(TecladoActivity.EXTRA_AUTO_VOICE, auto), REQ_NUM)
    }

    private fun openText(key: String, label: String, actual: String) {
        pending = key
        val input = RemoteInput.Builder("texto_manual").setLabel(label).build()
        val i = RemoteInputIntentHelper.createActionRemoteInputIntent()
        RemoteInputIntentHelper.putRemoteInputsExtra(i, listOf(input))
        try {
            startActivityForResult(i, REQ_TEXT)
        } catch (_: Exception) {
            val field = EditText(this).apply {
                setSingleLine(true)
                filters = arrayOf(InputFilter.LengthFilter(if (key == NAME) 60 else 1))
                setText(actual)
            }
            AlertDialog.Builder(this).setTitle(label).setView(field)
                .setPositiveButton("OK") { _, _ -> acceptText(field.text.toString()) }
                .setNegativeButton("CANCELAR") { _, _ -> sequence = -1; pending = "" }
                .setOnCancelListener { sequence = -1; pending = "" }.show()
        }
    }

    private fun acceptText(raw: String) {
        val key = pending
        val value = raw.trim()
        if (key == NAME) {
            if (value.length > 60) error = "NOMBRE: MÁXIMO 60 CARACTERES"
            else { nombre = value; error = "" }
        } else if (key == "suffix") {
            if (!value.matches(Regex("[A-Za-z0-9]"))) {
                error = "SUFIJO: UNA LETRA O DÍGITO"; sequence = -1
            } else {
                campos[key] = value; error = ""
            }
        }
        advance()
    }

    private fun next() {
        val c = seccion.campos.getOrNull(sequence)
        if (c == null) { sequence = -1; pending = ""; build(); return }
        openField(c, true)
    }

    private fun advance() {
        pending = ""
        build()
        if (sequence >= 0) { sequence++; next() }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_NUM && requestCode != REQ_TEXT) return
        if (resultCode != RESULT_OK || data == null) {
            pending = ""; sequence = -1; build(); return
        }
        if (requestCode == REQ_TEXT) {
            val text = RemoteInput.getResultsFromIntent(data)?.getCharSequence("texto_manual")?.toString()
            if (text == null) { pending = ""; sequence = -1; build(); return }
            acceptText(text)
            return
        }
        val key = data.getStringExtra(TecladoActivity.EXTRA_KEY)
        val value = data.getStringExtra(TecladoActivity.EXTRA_VALUE)
        val c = seccion.campos.firstOrNull { it.key == pending }
        if (c == null || key != c.key || value == null || problema(c, value) != null) {
            error = "REVISA EL CAMPO"; sequence = -1; pending = ""; build(); return
        }
        campos[c.key] = value
        error = ""
        advance()
    }

    private fun imprimir() {
        val r = runCatching { calculo(); draft() }
        val p = r.getOrNull() ?: run {
            error = r.exceptionOrNull()?.message.orEmpty(); build(); return
        }
        startActivity(Intent(this, ImprimirActivity::class.java)
            .putExtra(ImprimirActivity.EXTRA_SECCION, p.seccion)
            .putExtra(ImprimirActivity.EXTRA_ID, p.id)
            .putExtra(ImprimirActivity.EXTRA_MANUAL, CatalogoManual.bundle(p)))
    }

    private fun guardar() {
        if (saving) return
        if (nombre.isBlank()) { error = "INGRESA UN NOMBRE PARA GUARDAR"; build(); openText(NAME, "NOMBRE", ""); return }
        saving = true
        val p = draft()
        val result = runCatching { calculo(); check(CatalogoManual.guardar(this, p)) }
        if (result.isFailure) {
            saving = false; error = result.exceptionOrNull()?.message ?: "NO SE GUARDÓ"; build(); return
        }
        Toast.makeText(this, "GUARDADO · PENDIENTE DE SINCRONIZAR", Toast.LENGTH_SHORT).show()
        startActivity(Intent(this, FichaTActivity::class.java)
            .putExtra(FichaTActivity.EXTRA_SECCION, p.seccion).putExtra(FichaTActivity.EXTRA_ID, p.id))
        finish()
    }
}
