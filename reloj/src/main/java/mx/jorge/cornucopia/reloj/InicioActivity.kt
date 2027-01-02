package mx.jorge.cornucopia.reloj

import android.app.Activity
import android.content.Intent
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import mx.jorge.cornucopia.PrintSettings
import mx.jorge.cornucopia.PrinterStatusStore

/** 1.1 · INICIO: Catálogo y las secciones T, como en el teléfono. */
class InicioActivity : Activity() {
    companion object {
        const val EXTRA_ABRIR_SECCION = "mx.jorge.cornucopia.reloj.ABRIR_SECCION"
        private const val REQUEST_ESTADO_BLUETOOTH = 18
    }

    lateinit var scroll: RotaryScrollView
        private set
    private val refresh = Runnable { build() }
    private val statusPrefs by lazy { getSharedPreferences("cornucopia_printer_status", Context.MODE_PRIVATE) }
    private val printPrefs by lazy { getSharedPreferences("cornucopia_print", Context.MODE_PRIVATE) }
    private val statusListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        actualizarPanel()
    }
    private lateinit var nombreImpresora: TextView
    private lateinit var etiquetas: TextView
    private lateinit var medida: TextView
    private lateinit var bateria: TextView
    private lateinit var fechaLectura: TextView
    private lateinit var estadoConsulta: TextView
    private lateinit var actualizar: Button
    private var consultando = false
    private var mensajeConsulta = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scroll = RotaryScrollView(this)
        scroll.setBackgroundColor(Ui.BG)
        setContentView(scroll)
        build()
        if (savedInstanceState == null) abrirSeccionSolicitada(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        abrirSeccionSolicitada(intent)
    }

    private fun abrirSeccionSolicitada(intent: Intent) {
        // La actividad de sección sigue siendo privada. Solo se aceptan las cinco claves.
        val seccion = Secciones.get(intent.getStringExtra(EXTRA_ABRIR_SECCION))
        intent.removeExtra(EXTRA_ABRIR_SECCION)
        if (seccion != null) {
            startActivity(Intent(this, SeccionActivity::class.java)
                .putExtra(SeccionActivity.EXTRA_SECCION, seccion.key))
        }
    }

    override fun onStart() {
        super.onStart()
        Catalogo.addListener(refresh)
        statusPrefs.registerOnSharedPreferenceChangeListener(statusListener)
        printPrefs.registerOnSharedPreferenceChangeListener(statusListener)
        build()
        Enlace.sincronizar(this)
    }

    override fun onResume() {
        super.onResume()
        Ui.focusForRotary(scroll)
    }

    override fun onStop() {
        Catalogo.removeListener(refresh)
        statusPrefs.unregisterOnSharedPreferenceChangeListener(statusListener)
        printPrefs.unregisterOnSharedPreferenceChangeListener(statusListener)
        super.onStop()
    }

    private fun count(n: Int) = when (n) {
        0 -> "SIN PRODUCTOS"
        1 -> "1 PRODUCTO"
        else -> "$n PRODUCTOS"
    }

    private fun build() {
        if (isDestroyed) return
        val side = Ui.screenPx(this)
        val copia = Catalogo.copia(this)
        val content = Ui.column(this).apply {
            setPadding((side * 0.1f).toInt(), dp(8), (side * 0.1f).toInt(), (side * 0.18f).toInt())
        }
        content.addView(Ui.clock(this))
        content.addView(Ui.text(this, "CORNUCOPIA", 14f, Ui.LAV), Ui.wrap(dp(3)))

        if (copia.hash.isEmpty()) {
            content.addView(Ui.text(this, "AÚN NO LLEGA EL CATÁLOGO. ABRE CORNUCOPIA EN EL TELÉFONO (1.30 O MÁS NUEVA).",
                11f, Ui.MUTED, lines = 6).apply { setPadding(dp(8), 0, dp(8), 0) }, Ui.wrap(dp(12)))
            val retry = Ui.button(this, "REINTENTAR", primary = false, sizeSp = 12f)
            retry.setOnClickListener { Enlace.sincronizar(this) }
            content.addView(retry, Ui.wrap(dp(10)))
        }
        run {
            val size = dp(38)
            val catalogo = Ui.fila(this, Ui.etiqueta("C", size), "CATÁLOGO", count(Catalogo.productos(this).size))
            catalogo.setOnClickListener { startActivity(Intent(this, CatalogoActivity::class.java)) }
            content.addView(catalogo, matchWidth(dp(6)))
            for (s in Secciones.TODAS) {
                val n = Catalogo.productosT(this, s.key).size
                val row = Ui.fila(this, Ui.etiqueta(s.etiqueta, size), s.key, count(n))
                row.setOnClickListener {
                    startActivity(Intent(this, SeccionActivity::class.java).putExtra(SeccionActivity.EXTRA_SECCION, s.key))
                }
                content.addView(row, matchWidth(0))
            }
            // 1.2: imprimir directo con la impresora o siempre por el teléfono.
            val directo = Directo.activo(this)
            val toggle = Ui.button(this, if (directo) "IMPRIMIR DIRECTO: SÍ" else "IMPRIMIR DIRECTO: NO",
                primary = directo, sizeSp = 11f)
            toggle.contentDescription = toggle.text
            toggle.setOnClickListener {
                Directo.setActivo(this, !Directo.activo(this))
                build()
            }
            content.addView(toggle, Ui.wrap(dp(10)))
            content.addView(Ui.text(this, if (directo) "SI NO ENCUENTRA LA IMPRESORA, USA EL TELÉFONO (NO PARA PRODUCTOS LOCALES)"
                else "POR TELÉFONO · LOS PRODUCTOS LOCALES REQUIEREN DIRECTO", 8f, Ui.MUTED, lines = 2), Ui.wrap(dp(4)))
            val pendientes = Catalogo.pendientesPorMandar(this).size + CatalogoManual.pendientes(this).size
            if (pendientes > 0) {
                content.addView(Ui.text(this, if (pendientes == 1) "1 CAMBIO POR CONFIRMAR EN EL TELÉFONO"
                    else "$pendientes CAMBIOS POR CONFIRMAR EN EL TELÉFONO", 8.5f, Ui.WARN, lines = 2), Ui.wrap(dp(6)))
            }
        }
        content.addView(panelImpresora(), matchWidth(dp(12)))
        val y = scroll.scrollY
        scroll.removeAllViews()
        scroll.addView(content)
        scroll.post { scroll.scrollTo(0, y) }
    }

    /** Última lectura, no un indicador de conexión permanente. */
    private fun panelImpresora(): LinearLayout = Ui.column(this).apply {
        background = Ui.rounded(Ui.INSET, dp(16).toFloat())
        setPadding(dp(10), dp(10), dp(10), dp(12))
        addView(Ui.text(this@InicioActivity, "IMPRESORA", 12f, Ui.LAV))
        nombreImpresora = Ui.text(this@InicioActivity, "", 11f, Ui.MUTED)
        addView(nombreImpresora, Ui.wrap(dp(4)))
        etiquetas = indicador(this, "ETIQUETAS RESTANTES")
        medida = indicador(this, "LARGO DE ETIQUETA")
        bateria = indicador(this, "BATERÍA")
        fechaLectura = Ui.text(this@InicioActivity, "", 9f, Ui.MUTED)
        addView(fechaLectura, Ui.wrap(dp(8)))
        actualizar = Ui.button(this@InicioActivity, "ACTUALIZAR ESTADO", primary = false, sizeSp = 11f)
        actualizar.setOnClickListener { solicitarEstado() }
        addView(actualizar, Ui.wrap(dp(8)))
        estadoConsulta = Ui.text(this@InicioActivity, "", 10f, Ui.WARN, lines = 3)
        addView(estadoConsulta, Ui.wrap(dp(5)))
        actualizarPanel()
    }

    private fun indicador(panel: LinearLayout, titulo: String): TextView {
        panel.addView(Ui.text(this, titulo, 9f, Ui.MUTED), Ui.wrap(dp(9)))
        return Ui.text(this, "—", 15f, Ui.TEXT, lines = 2).also { panel.addView(it, Ui.wrap(dp(2))) }
    }

    private fun actualizarPanel() {
        if (isDestroyed || !::actualizar.isInitialized) return
        val hayDatos = PrinterStatusStore.hasData(this)
        nombreImpresora.text = if (hayDatos) statusPrefs.getString("printer", "NIIMBOT").orEmpty()
            else "SIN DATOS"
        val restantes = PrinterStatusStore.remaining(this)
        val total = statusPrefs.getInt("total", 0)
        etiquetas.text = if (hayDatos && restantes >= 0 && total > 0) "$restantes / $total" else "—"
        etiquetas.setTextColor(if (hayDatos && PrinterStatusStore.rollIsLow(this)) Ui.WARN else Ui.TEXT)
        medida.text = when {
            !hayDatos -> "—"
            PrintSettings.labelMode(this) != PrintSettings.LABEL_AUTO ->
                "${PrintSettings.effectiveLabelMm(this)} MM (FIJA)"
            PrinterStatusStore.rollRecognized(this) -> "${statusPrefs.getInt("detected", 0)} MM"
            else -> "SIN DETECTAR"
        }
        bateria.text = if (hayDatos) PrinterStatusStore.batteryShort(this) else "—"
        fechaLectura.text = PrinterStatusStore.updatedText(this).ifBlank { "AÚN SIN LECTURA" }
        actualizar.isEnabled = !consultando
        actualizar.text = if (consultando) "CONSULTANDO…" else "ACTUALIZAR ESTADO"
        estadoConsulta.text = mensajeConsulta
        estadoConsulta.visibility = if (mensajeConsulta.isBlank()) View.GONE else View.VISIBLE
    }

    private fun solicitarEstado() {
        if (consultando) return
        if (!Directo.tienePermisos(this)) {
            requestPermissions(Directo.PERMISOS, REQUEST_ESTADO_BLUETOOTH)
        } else consultarEstado()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_ESTADO_BLUETOOTH) return
        if (Directo.tienePermisos(this)) consultarEstado()
        else {
            mensajeConsulta = "PERMITE DISPOSITIVOS CERCANOS PARA CONSULTAR."
            actualizarPanel()
        }
    }

    private fun consultarEstado() {
        if (consultando) return
        consultando = true
        mensajeConsulta = ""
        actualizarPanel()
        Directo.scope.launch {
            try {
                Directo.actualizarEstado(applicationContext) {
                    mensajeConsulta = it
                    actualizarPanel()
                }
                mensajeConsulta = ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Mantiene la lectura previa y su fecha; no simula una lectura nueva.
                mensajeConsulta = "NO SE PUDO CONECTAR. REVISA LA IMPRESORA Y BLUETOOTH."
            } finally {
                consultando = false
                actualizarPanel()
            }
        }
    }

    private fun matchWidth(top: Int) = android.widget.LinearLayout.LayoutParams(
        android.widget.LinearLayout.LayoutParams.MATCH_PARENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    @Suppress("unused")
    private fun hide(v: View) { v.visibility = View.GONE }
}
