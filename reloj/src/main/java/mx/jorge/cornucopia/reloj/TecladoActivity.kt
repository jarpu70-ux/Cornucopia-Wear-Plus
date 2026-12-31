package mx.jorge.cornucopia.reloj

import android.app.Activity
import android.app.AlertDialog
import android.app.RemoteInput
import android.speech.RecognizerIntent
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import androidx.wear.input.RemoteInputIntentHelper
import android.content.Intent
import android.content.ComponentName
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView

/**
 * 1.1 · TECLADO numérico grande para los campos T. [EXTRA_DIGITS] > 0 = exactamente esas
 * cifras (los ceros iniciales se conservan); 0 = número con punto decimal.
 * La primera tecla reemplaza el valor anterior (como una calculadora).
 */
class TecladoActivity : Activity() {
    companion object {
        const val EXTRA_KEY = "campo"
        const val EXTRA_LABEL = "etiqueta"
        const val EXTRA_VALUE = "valor"
        const val EXTRA_DIGITS = "digitos"
        const val EXTRA_AUTO_VOICE = "auto_voz"
        private const val REQ_VOZ = 31
        private const val REQ_VOZ_WEAR = 32

        // Se solicita reconocimiento local, pero depende del proveedor y sus idiomas instalados.
        internal fun intentDictado(prompt: String) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)

        internal data class ServicioVoz(val nombre: String, val componente: ComponentName) {
            fun intent(voice: Intent): Intent = Intent(voice).setComponent(componente)
        }

        internal fun serviciosVoz(pm: PackageManager, encontrados: List<ResolveInfo>): List<ServicioVoz> =
            encontrados.mapNotNull { info ->
                val act = info.activityInfo ?: return@mapNotNull null
                if (!act.exported || !act.enabled) return@mapNotNull null
                val nombre = info.loadLabel(pm).toString().ifBlank { act.packageName }
                ServicioVoz(nombre, ComponentName(act.packageName, act.name))
            }.distinctBy { it.componente }.sortedWith(compareBy({ it.nombre }, { it.componente.flattenToString() }))
    }

    var texto = ""
        private set
    private var nuevo = true
    private var digitos = 0
    private var seleccionado = -1
    private val maxDigits: Int get() = if (intent.getStringExtra(EXTRA_KEY) == "unitPrice") 4 else 8
    private lateinit var display: TextView
    private lateinit var aviso: TextView
    private lateinit var ok: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        digitos = intent.getIntExtra(EXTRA_DIGITS, 0)
        texto = savedInstanceState?.getString("texto") ?: intent.getStringExtra(EXTRA_VALUE).orEmpty()
        nuevo = savedInstanceState?.getBoolean("nuevo") ?: true
        seleccionado = savedInstanceState?.getInt("seleccionado", -1) ?: -1
        val side = Ui.screenPx(this)
        val root = FrameLayout(this)
        root.setBackgroundColor(Ui.BG)
        fun at(view: View, cx: Float, cy: Float, w: Int, h: Int) {
            root.addView(view, FrameLayout.LayoutParams(w, h).apply {
                leftMargin = (side * cx - w / 2f).toInt(); topMargin = (side * cy - h / 2f).toInt()
            })
        }

        at(Ui.text(this, intent.getStringExtra(EXTRA_LABEL).orEmpty(), 8.5f, Ui.MUTED, lines = 1),
            0.5f, 0.125f, (side * 0.7f).toInt(), dp(14))
        display = TextView(this).apply {
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Ui.TEXT)
            gravity = Gravity.CENTER
            maxLines = 1
            background = Ui.rounded(Ui.INSET, dp(10).toFloat())
            contentDescription = "VALOR · TOCA PARA CORREGIR UN DÍGITO"
            setOnClickListener { seleccionarDigito() }
        }
        at(display, 0.5f, 0.215f, (side * 0.42f).toInt(), (side * 0.1f).toInt())
        val mic = ImageView(this).apply {
            setImageResource(R.drawable.ic_mic)
            contentDescription = "DICTAR NÚMERO"
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Ui.INDIGO) }
            setPadding(dp(7), dp(7), dp(7), dp(7))
            setOnClickListener { dictar() }
        }
        at(mic, 0.20f, 0.215f, (side * 0.14f).toInt(), (side * 0.14f).toInt())
        aviso = Ui.text(this, "", 7.5f, Ui.MUTED, lines = 1)
        at(aviso, 0.5f, 0.292f, (side * 0.6f).toInt(), dp(12))

        val key = (side * 0.128f).toInt()
        val xs = floatArrayOf(0.346f, 0.5f, 0.654f)
        val ys = floatArrayOf(0.375f, 0.517f, 0.658f, 0.8f)
        val labels = arrayOf("1", "2", "3", "4", "5", "6", "7", "8", "9")
        for (i in labels.indices) at(tecla(labels[i]) { escribir(labels[i]) }, xs[i % 3], ys[i / 3], key, key)
        at(borrar(), xs[0], ys[3], key, key)
        at(tecla("0") { escribir("0") }, xs[1], ys[3], key, key)
        ok = tecla("OK", primary = true) { aceptar() }.apply { textSize = 12f }
        at(ok, xs[2], ys[3], key, key)
        if (digitos == 0) {
            // Punto decimal junto al valor (no cabe una quinta fila en la pantalla redonda).
            at(tecla(".") { escribir(".") }.apply { contentDescription = "PUNTO" }, 0.8f, 0.215f,
                (side * 0.1f).toInt(), (side * 0.1f).toInt())
        }
        setContentView(root)
        refresh()
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_AUTO_VOICE, false)) {
            root.post { if (!isFinishing && !isDestroyed) dictar() }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("texto", texto)
        outState.putBoolean("nuevo", nuevo)
        outState.putInt("seleccionado", seleccionado)
    }

    private fun tecla(label: String, primary: Boolean = false, action: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 16f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        includeFontPadding = false
        setTextColor(if (primary) 0xFFFFFFFF.toInt() else Ui.TEXT)
        background = if (primary) GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Ui.INDIGO_LIGHT, Ui.INDIGO))
            .apply { shape = GradientDrawable.OVAL }
            else GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Ui.SECONDARY) }
        elevation = dp(2).toFloat()
        setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            action()
        }
    }

    private fun borrar(): View = FrameLayout(this).apply {
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Ui.SECONDARY) }
        elevation = dp(2).toFloat()
        contentDescription = "BORRAR"
        addView(ImageView(this@TecladoActivity).apply { setImageResource(R.drawable.ic_backspace) },
            FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER))
        setOnClickListener { borrarUno() }
        setOnLongClickListener { texto = ""; nuevo = false; seleccionado = -1; refresh(); true }
    }

    fun escribir(c: String) {
        if (seleccionado in texto.indices) {
            // Only replace one digit; a decimal point is never silently moved.
            if (c.length == 1 && c[0] in '0'..'9' && texto[seleccionado] != '.') {
                texto = texto.replaceRange(seleccionado, seleccionado + 1, c)
                seleccionado = -1
                nuevo = false
                refresh()
            }
            return
        }
        if (nuevo) { texto = ""; nuevo = false }
        if (c == ".") {
            if (digitos > 0 || texto.contains('.')) return
            if (texto.isEmpty()) texto = "0"
        } else if (digitos > 0 && texto.length >= digitos) return
        else if (digitos == 0 && texto.replace(".", "").length >= maxDigits) return
        texto += c
        refresh()
    }

    fun borrarUno() {
        if (seleccionado in texto.indices) {
            seleccionado = -1
            refresh()
            return
        }
        if (nuevo) { texto = ""; nuevo = false } else if (texto.isNotEmpty()) texto = texto.dropLast(1)
        refresh()
    }

    private fun campo() = Secciones.Campo(intent.getStringExtra(EXTRA_KEY).orEmpty(), "", digitos)

    private fun problemaActual(): String? =
        if (digitos > 0 && texto.any { it !in '0'..'9' }) "SOLO DÍGITOS 0–9"
        else if (digitos == 0 && texto.count { it in '0'..'9' } > maxDigits) "DEMASIADOS DÍGITOS"
        else Secciones.problema(campo(), texto)

    private fun seleccionarDigito() {
        val indices = texto.indices.filter { texto[it] in '0'..'9' }
        if (indices.isEmpty()) return
        val opciones = indices.mapIndexed { i, pos -> "DÍGITO " + (i + 1) + ": " + texto[pos] }.toTypedArray()
        AlertDialog.Builder(this).setTitle("CORREGIR DÍGITO")
            .setItems(opciones) { _, which ->
                seleccionado = indices[which]
                nuevo = false
                refresh()
            }.setNegativeButton("CANCELAR", null).show()
    }

    fun dictar() {
        val prompt = if (digitos > 0) "DICTA " + digitos + " DÍGITOS, UNO POR UNO"
            else "DICTA DÍGITOS Y PUNTO DECIMAL"
        val voice = intentDictado(prompt)
        val servicios = try {
            serviciosVoz(packageManager, packageManager.queryIntentActivities(voice, PackageManager.MATCH_DEFAULT_ONLY))
        } catch (_: Exception) {
            emptyList()
        }
        if (servicios.isNotEmpty()) {
            // Se elige explícitamente cada vez. No se usa la preferencia «Siempre» de Android,
            // ni se cambia la configuración global del reloj.
            val repetidos = servicios.groupingBy { it.nombre }.eachCount()
            val opciones = servicios.map { servicio ->
                if (repetidos[servicio.nombre] == 1) servicio.nombre
                else servicio.nombre + " · " + servicio.componente.packageName
            } + listOf("SELECTOR DEL SISTEMA", "ENTRADA DEL RELOJ")
            AlertDialog.Builder(this).setTitle("ELIGE SERVICIO DE VOZ")
                .setItems(opciones.toTypedArray()) { _, which ->
                    if (which == servicios.size) abrirSelectorSistema(voice, prompt)
                    else if (which == servicios.size + 1) abrirEntradaWear(prompt)
                    else try {
                        startActivityForResult(servicios[which].intent(voice), REQ_VOZ)
                    } catch (_: Exception) {
                        avisar("SERVICIO NO DISPONIBLE · ELIGE OTRO")
                    }
                }
                .setNegativeButton("CANCELAR", null).show()
        } else {
            // Algunos relojes no exponen los componentes por separado. El selector del sistema
            // es el segundo intento; no se relanza implícitamente al proveedor predeterminado.
            abrirSelectorSistema(voice, prompt)
        }
    }

    private fun abrirSelectorSistema(voice: Intent, prompt: String) {
        try {
            startActivityForResult(Intent.createChooser(voice, "ELIGE SERVICIO DE VOZ"), REQ_VOZ)
        } catch (_: Exception) {
            abrirEntradaWear(prompt)
        }
    }

    private fun abrirEntradaWear(prompt: String) {
        try {
            val input = RemoteInput.Builder("voz_numero").setLabel(prompt).build()
            val i = RemoteInputIntentHelper.createActionRemoteInputIntent()
            RemoteInputIntentHelper.putRemoteInputsExtra(i, listOf(input))
            startActivityForResult(i, REQ_VOZ_WEAR)
        } catch (_: Exception) {
            avisar("VOZ NO DISPONIBLE · USA TECLADO")
        }
    }

    private fun avisar(message: String) {
        aviso.text = message
        aviso.setTextColor(Ui.WARN)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_VOZ && requestCode != REQ_VOZ_WEAR) return
        if (resultCode != RESULT_OK || data == null) return
        val raw: List<String> = if (requestCode == REQ_VOZ)
            data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty()
        else listOfNotNull(RemoteInput.getResultsFromIntent(data)?.getCharSequence("voz_numero")?.toString())
        val candidatos = raw.mapNotNull { DictadoNumerico.interpretar(it, digitos, maxDigits) }.distinct()
        when (candidatos.size) {
            0 -> avisar("NO COINCIDE · REPITE DÍGITO A DÍGITO")
            1 -> aplicarDictado(candidatos[0])
            else -> AlertDialog.Builder(this).setTitle("CONFIRMA LO QUE DIJISTE")
                .setItems(candidatos.toTypedArray()) { _, which -> aplicarDictado(candidatos[which]) }
                .setNegativeButton("CANCELAR", null).show()
        }
    }

    /** No automatic save: the user reviews the digits and presses OK. */
    private fun aplicarDictado(value: String) {
        texto = value
        nuevo = false
        seleccionado = -1
        refresh()
    }

    fun aceptar() {
        val problema = problemaActual()
        if (problema != null) {
            aviso.text = problema
            aviso.setTextColor(Ui.WARN)
            display.performHapticFeedback(HapticFeedbackConstants.REJECT)
            return
        }
        setResult(RESULT_OK, Intent().putExtra(EXTRA_KEY, intent.getStringExtra(EXTRA_KEY)).putExtra(EXTRA_VALUE, texto))
        finish()
    }

    private fun refresh() {
        display.text = if (seleccionado in texto.indices) SpannableString(texto).apply {
            setSpan(BackgroundColorSpan(Ui.INDIGO_LIGHT), seleccionado, seleccionado + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        } else texto.ifEmpty { " " }
        val problema = problemaActual()
        aviso.setTextColor(Ui.MUTED)
        aviso.text = when {
            seleccionado in texto.indices -> "ELIGE EL DÍGITO CORRECTO"
            nuevo -> "DICTA O ESCRIBE EL VALOR"
            problema != null -> problema
            else -> "REVISA · TOCA OK"
        }
        ok.alpha = if (problema == null) 1f else 0.45f
    }
}
