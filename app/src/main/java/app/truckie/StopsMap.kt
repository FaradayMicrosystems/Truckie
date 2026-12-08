package app.truckie

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.truckie.core.Stop
import app.truckie.core.StopType
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.io.File

/** Pin colours: yellow for pickups, blue for drop-offs (Aurora, v0.13.0). */
private const val PICKUP_YELLOW = 0xFFFFC107.toInt()
private const val DROPOFF_BLUE = 0xFF1565C0.toInt()

/**
 * v0.13.0: Map view. Every stop still to do on an OpenStreetMap map (free, no API key), numbered in
 * driving order, and zoomed so they all fit. Tap a pin for its address. Pinch and drag work as usual.
 */
@Composable
fun StopsMapDialog(stops: List<Stop>, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Map · ${stops.size} to go", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Legend(Color(PICKUP_YELLOW), "Pickup")
                    Legend(Color(DROPOFF_BLUE), "Drop-off")
                    Button(onClick = onClose) { Text("Close") }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (stops.isEmpty()) {
                        Text("No stops to show yet.", Modifier.align(Alignment.Center))
                    } else {
                        OsmMap(stops)
                    }
                }
                // OpenStreetMap's licence asks for this credit on screen.
                Text("© OpenStreetMap contributors", Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = Color.Gray)
            }
        }
    }
}

@Composable
private fun Legend(colour: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).background(colour, CircleShape))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun OsmMap(stops: List<Stop>) {
    val context = LocalContext.current
    val map = remember {
        setUpOsmdroid(context)
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            isTilesScaledToDpi = true
            minZoomLevel = 3.0
            maxZoomLevel = 19.0
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.SHOW_AND_FADEOUT)
        }
    }
    DisposableEffect(map) {
        map.onResume()
        onDispose { map.onPause(); map.onDetach() }
    }
    AndroidView(
        factory = { map },
        modifier = Modifier.fillMaxSize(),
        update = { view ->
            view.overlays.removeAll { it is Marker }
            stops.forEachIndexed { i, stop ->
                val pickup = stop.type == StopType.PICKUP
                view.overlays += Marker(view).apply {
                    position = GeoPoint(stop.location.lat, stop.location.lng)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    icon = pinIcon(context, i + 1, if (pickup) PICKUP_YELLOW else DROPOFF_BLUE, pickup)
                    title = "${i + 1}. ${if (pickup) "PICKUP · " else ""}${stop.address}"
                }
            }
            view.invalidate()
            fitAll(view, stops)
        },
    )
}

/** Zooms so every stop is on screen, once the map knows its size. */
private fun fitAll(view: MapView, stops: List<Stop>) {
    val points = stops.map { GeoPoint(it.location.lat, it.location.lng) }
    view.addOnFirstLayoutListener { _, _, _, _, _ ->
        if (points.size == 1) {
            view.controller.setZoom(15.0)
            view.controller.setCenter(points[0])
        } else {
            val box = BoundingBox.fromGeoPointsSafe(points)
            // A tiny box (stops next door to each other) would zoom in absurdly far; cap it.
            view.zoomToBoundingBox(box, false, 120, 17.0, null)
        }
    }
    // Already laid out (e.g. the stops changed while the map was open): fit straight away.
    if (view.width > 0 && view.height > 0) {
        if (points.size == 1) {
            view.controller.setZoom(15.0); view.controller.setCenter(points[0])
        } else {
            view.zoomToBoundingBox(BoundingBox.fromGeoPointsSafe(points), false, 120, 17.0, null)
        }
    }
}

/** OpenStreetMap's tile servers want a real app name, and the tile cache stays in Truckie's own cache folder. */
private fun setUpOsmdroid(context: Context) {
    val conf = Configuration.getInstance()
    conf.userAgentValue = "Truckie/${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID})"
    val base = File(context.cacheDir, "osmdroid")
    conf.osmdroidBasePath = base
    conf.osmdroidTileCache = File(base, "tiles")
}

/** A teardrop pin with the stop number on it. */
private fun pinIcon(context: Context, number: Int, colour: Int, darkText: Boolean): BitmapDrawable {
    val d = context.resources.displayMetrics.density
    val w = (34 * d).toInt()
    val h = (46 * d).toInt()
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val r = w / 2f
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour }
    val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); style = Paint.Style.STROKE; strokeWidth = 2 * d }
    val path = Path().apply {
        moveTo(r, h.toFloat())
        lineTo(r - r * 0.62f, r + r * 0.72f)
        lineTo(r + r * 0.62f, r + r * 0.72f)
        close()
    }
    c.drawPath(path, fill)
    c.drawCircle(r, r, r - d, fill)
    c.drawCircle(r, r, r - 2 * d, edge)
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (darkText) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        textSize = (if (number < 100) 15 else 12) * d
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    c.drawText("$number", r, r - (text.descent() + text.ascent()) / 2, text)
    return BitmapDrawable(context.resources, bmp)
}
