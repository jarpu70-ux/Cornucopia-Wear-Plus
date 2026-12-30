package mx.jorge.cornucopia.reloj

import android.content.Context
import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture

/** Mantiene el componente existente para actualizar la tarjeta ya instalada. */
class UltimaTile : TileService() {

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        CallbackToFutureAdapter.getFuture<TileBuilders.Tile> { completer ->
            completer.set(Mosaico.tile(this))
            "mosaico"
        }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> =
        CallbackToFutureAdapter.getFuture<ResourceBuilders.Resources> { completer ->
            completer.set(Mosaico.resources(this))
            "recursos"
        }
}

object Mosaico {
    private const val VERSION = "secciones-1"

    // Usar las claves de Secciones, no duplicar fórmulas ni códigos de productos.
    internal data class Acceso(
        val id: String, val label: String, val activity: String,
        val extra: Pair<String, String>? = null, val primary: Boolean = false,
    )

    internal fun accesos(context: Context): List<Acceso> = buildList {
        for (s in Secciones.TODAS) {
            add(Acceso("seccion-" + s.key, s.key, InicioActivity::class.java.name,
                InicioActivity.EXTRA_ABRIR_SECCION to s.key, primary = true))
        }
        add(Acceso("catalogo", "CATÁLOGO", CatalogoActivity::class.java.name))
        add(Acceso("inicio", "INICIO", InicioActivity::class.java.name))
        if (Ultima.load(context)?.hay == true) {
            add(Acceso("repetir", "REPETIR", ImprimirActivity::class.java.name,
                ImprimirActivity.EXTRA_ACTION to ImprimirActivity.ACTION_REPEAT))
        }
    }

    fun tile(context: Context): TileBuilders.Tile = TileBuilders.Tile.Builder()
        .setResourcesVersion(VERSION)
        .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(root(context)))
        .build()

    fun layout(context: Context): LayoutElementBuilders.Layout =
        LayoutElementBuilders.Layout.Builder().setRoot(root(context)).build()

    // La tarjeta de secciones no necesita cargar la imagen de la última etiqueta.
    @Suppress("UNUSED_PARAMETER")
    fun resources(context: Context): ResourceBuilders.Resources =
        ResourceBuilders.Resources.Builder().setVersion(VERSION).build()

    fun root(context: Context): LayoutElementBuilders.LayoutElement {
        val column = LayoutElementBuilders.Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(text("CORNUCOPIA", 13f, Ui.LAV, bold = true))
            .addContent(spacer(4f))
        for ((i, items) in accesos(context).chunked(2).withIndex()) {
            if (i > 0) column.addContent(spacer(4f))
            val row = LayoutElementBuilders.Row.Builder()
                .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            for ((j, acceso) in items.withIndex()) {
                if (j > 0) row.addContent(LayoutElementBuilders.Spacer.Builder().setWidth(dp(6f)).build())
                val footer = i >= 3
                row.addContent(button(context, acceso.id, acceso.label, acceso.primary,
                    acceso.activity, acceso.extra, if (footer) 56f else 68f,
                    if (footer) 28f else 34f, if (footer || !acceso.primary) 10f else 14f))
            }
            column.addContent(row.build())
        }
        return LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(column.build())
            .build()
    }

    private fun spacer(heightDp: Float): LayoutElementBuilders.LayoutElement =
        LayoutElementBuilders.Spacer.Builder().setHeight(dp(heightDp)).build()

    private fun text(value: String, sizeSp: Float, color: Int, bold: Boolean): LayoutElementBuilders.LayoutElement =
        LayoutElementBuilders.Text.Builder()
            .setText(value)
            .setMaxLines(1)
            .setFontStyle(LayoutElementBuilders.FontStyle.Builder()
                .setSize(sp(sizeSp))
                .setColor(argb(color))
                .setWeight(if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL)
                .build())
            .build()

    private fun button(
        context: Context, id: String, label: String, primary: Boolean, activity: String,
        extra: Pair<String, String>?, width: Float, height: Float, sizeSp: Float,
    ): LayoutElementBuilders.LayoutElement {
        val target = ActionBuilders.AndroidActivity.Builder()
            .setPackageName(context.packageName)
            .setClassName(activity)
        if (extra != null) target.addKeyToExtraMapping(extra.first,
            ActionBuilders.AndroidStringExtra.Builder().setValue(extra.second).build())
        return LayoutElementBuilders.Box.Builder()
            .setWidth(dp(width))
            .setHeight(dp(height))
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(ModifiersBuilders.Modifiers.Builder()
                .setBackground(ModifiersBuilders.Background.Builder()
                    .setColor(argb(if (primary) Ui.INDIGO else Ui.SECONDARY))
                    .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(height / 2f)).build())
                    .build())
                .setClickable(ModifiersBuilders.Clickable.Builder()
                    .setId(id)
                    .setOnClick(ActionBuilders.LaunchAction.Builder().setAndroidActivity(target.build()).build())
                    .build())
                .build())
            .addContent(text(label, sizeSp, if (primary) 0xFFFFFFFF.toInt() else Ui.TEXT, bold = true))
            .build()
    }
}
