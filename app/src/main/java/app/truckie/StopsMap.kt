package app.truckie

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.ContextCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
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
/** "You are here" truck (1.14b): solid orange truck, no pin or disc, so it never looks like a stop. */
private const val HERE_ORANGE = 0xFFFF6D00.toInt()

/**
 * v0.13.0: Map view. Every stop still to do on an OpenStreetMap map (free, no API key), numbered in
 * driving order, and zoomed so they all fit. Pinch and drag work as usual.
 * 1.17: tap a pin and its address is copied straight away, with a pop-up to Navigate or copy it again.
 */
@Composable
fun StopsMapPanel(
    stops: List<Stop>,
    /** Null when the map sits beside the list (1.22): then there is no ✕ and Back isn't taken. */
    onClose: (() -> Unit)?,
    navigate: (Stop) -> Unit = {},
    modifier: Modifier = Modifier,
    // 1.19: the shift readout (km, drive, stop time, finish time) in the bar's upper right.
    stats: (@Composable () -> Unit)? = null,
) {
    // 1.17.3: fills Truckie's whole window in place of the title bar and tabs. Its own navy top bar
    // (✕, title, legend) sits below the status bar and the map is clipped under it, so the ✕ is
    // never covered. Back closes it too.
    if (onClose != null) BackHandler(onBack = onClose)
    Box(modifier.clipToBounds()) {
        Surface(Modifier.fillMaxSize()) {
            val here = rememberHere()
            val context = LocalContext.current
            var picked by remember { mutableStateOf<Pair<Int, Stop>?>(null) }
            picked?.let { (number, stop) ->
                AlertDialog(
                    onDismissRequest = { picked = null },
                    title = { Text("$number. ${if (stop.type == StopType.PICKUP) "Pickup" else "Drop-off"}") },
                    text = { Text("${stop.address}\n\nAddress copied.") },
                    confirmButton = { Button(onClick = { picked = null; navigate(stop) }) { Text("Navigate") } },
                    dismissButton = { TextButton(onClick = { copyToClipboard(context, stop.address) }) { Text("Copy address") } },
                )
            }
            Column(Modifier.fillMaxSize()) {
              // Map top bar, styled like Truckie's own. The navy runs up under the status bar.
              Column(
                  Modifier.fillMaxWidth().background(Navy)
                      .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
              ) {
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                // 1.19: title and legend on the left, the shift readout stacked in the upper right.
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                  Column(Modifier.weight(1f)) {
                    // v0.14.0: a round ✕ in the upper left, then the title; the legend gets its own line so
                    // nothing is squashed or pushed off screen in a narrow split-screen half.
                    Row(
                        Modifier.fillMaxWidth().padding(start = if (onClose != null) 8.dp else 12.dp, end = 12.dp, top = 6.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (onClose != null) CloseX(onClose)
                        Text(
                            "Map · ${stops.size} to go", Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Color.White,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Legend(Color(PICKUP_YELLOW), "Pickup")
                        Legend(Color(DROPOFF_BLUE), "Drop-off")
                        Legend(Color(HERE_ORANGE), "You")
                    }
                  }
                  stats?.let { Box(Modifier.padding(top = 6.dp, end = 12.dp, bottom = 6.dp)) { it() } }
                }
                }
              }
                Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                    if (stops.isEmpty() && here == null) {
                        Text("No stops to show yet.", Modifier.align(Alignment.Center))
                    } else {
                        OsmMap(stops, here, onPin = { number, stop ->
                            copyToClipboard(context, stop.address)
                            picked = number to stop
                        })
                    }
                }
                // OpenStreetMap's licence asks for this credit on screen.
                Text("© OpenStreetMap contributors", Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = Color.Gray)
            }
        }
    }
}

/** Mid-sized round ✕: 40 dp circle (48 dp touch area), easy to hit without hogging the map. */
@Composable
private fun CloseX(onClose: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clickable(onClick = onClose)
            .semantics { contentDescription = "Close map" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(40.dp).background(Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("✕", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Navy)
        }
    }
}

/**
 * The phone's position while the map is open: last known fix straight away, then live GPS/network
 * updates every few seconds. Null without location permission or before any fix.
 */
@SuppressLint("MissingPermission") // Checked just below.
@Composable
private fun rememberHere(): GeoPoint? {
    val context = LocalContext.current
    var here by remember { mutableStateOf<GeoPoint?>(null) }
    DisposableEffect(Unit) {
        val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        var best: Location? = null
        val listener = LocationListener { loc ->
            // Prefer a newer fix; ignore a coarse network fix that is older than the one we have.
            val b = best
            if (b == null || loc.time >= b.time) {
                best = loc
                here = GeoPoint(loc.latitude, loc.longitude)
            }
        }
        if (allowed) {
            Places(context).here()?.let { here = GeoPoint(it.lat, it.lng) }
            for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                runCatching {
                    if (lm.isProviderEnabled(p)) lm.requestLocationUpdates(p, 3_000L, 5f, listener, Looper.getMainLooper())
                }
            }
        }
        onDispose { runCatching { lm.removeUpdates(listener) } }
    }
    return here
}

@Composable
private fun Legend(colour: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).background(colour, CircleShape).border(1.dp, Color.White, CircleShape))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun OsmMap(stops: List<Stop>, here: GeoPoint?, onPin: (Int, Stop) -> Unit) {
    val context = LocalContext.current
    val pinTapped by rememberUpdatedState(onPin)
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
    val truck = remember {
        Marker(map).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            icon = truckIcon(context)
            title = "You are here"
            setInfoWindow(null) // just a marker; tapping it shouldn't pop a bubble over the map
        }
    }
    // What the map was last zoomed for. It re-fits when the stops change or the first GPS fix turns up,
    // but not on every position update, so it never yanks the view away while you're panning.
    val fitted = remember { arrayOfNulls<Any>(2) }
    // 1.17.1: when Truckie's half changes size (divider dragged, phone folded or unfolded), re-fit
    // so the stops stay on screen. Only until you pan or zoom yourself; then it leaves the view alone.
    val touched = remember { booleanArrayOf(false) }
    DisposableEffect(map) {
        map.onResume()
        val resized = android.view.View.OnLayoutChangeListener { v, l, t, r, b, ol, ot, or, ob ->
            val changed = (r - l) != (or - ol) || (b - t) != (ob - ot)
            if (changed && !touched[0] && (ol != 0 || or != 0)) {
                val pts = (fitted[0] as? List<*>)?.filterIsInstance<Stop>()
                    ?.map { GeoPoint(it.location.lat, it.location.lng) }.orEmpty() +
                    listOfNotNull(fitted[1] as? GeoPoint)
                v.post { fitAll(map, pts) }
            }
        }
        map.addOnLayoutChangeListener(resized)
        map.setOnTouchListener { _, _ -> touched[0] = true; false }
        onDispose { map.removeOnLayoutChangeListener(resized); map.setOnTouchListener(null); map.onPause(); map.onDetach() }
    }
    AndroidView(
        factory = { map },
        modifier = Modifier.fillMaxSize().clipToBounds(),
        update = { view ->
            if (fitted[0] != stops) {
                view.overlays.removeAll { it is Marker }
                stops.forEachIndexed { i, stop ->
                    val pickup = stop.type == StopType.PICKUP
                    view.overlays += Marker(view).apply {
                        position = GeoPoint(stop.location.lat, stop.location.lng)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        icon = pinIcon(context, i + 1, if (pickup) PICKUP_YELLOW else DROPOFF_BLUE, pickup)
                        title = "${i + 1}. ${if (pickup) "PICKUP · " else ""}${stop.address}"
                        // 1.17: our own pop-up instead of osmdroid's bubble.
                        setOnMarkerClickListener { _, _ -> pinTapped(i + 1, stop); true }
                    }
                }
            }
            if (here != null) {
                truck.position = here
                // Drawn last, so the truck sits on top of any pin it's parked on.
                view.overlays.remove(truck)
                view.overlays += truck
            }
            view.invalidate()
            val hadFix = fitted[1] != null
            if (fitted[0] != stops || (here != null && !hadFix)) {
                fitAll(view, stops.map { GeoPoint(it.location.lat, it.location.lng) } + listOfNotNull(here))
                fitted[0] = stops
                if (here != null) fitted[1] = here
            }
        },
    )
}

/** Zooms so every stop (and the truck) is on screen, once the map knows its size. */
private fun fitAll(view: MapView, points: List<GeoPoint>) {
    if (points.isEmpty()) return
    fun fit() {
        if (points.size == 1) {
            view.controller.setZoom(15.0)
            view.controller.setCenter(points[0])
        } else {
            // A tiny box (stops next door to each other) would zoom in absurdly far; cap it.
            view.zoomToBoundingBox(BoundingBox.fromGeoPointsSafe(points), false, 120, 17.0, null)
        }
    }
    // Already laid out (e.g. the stops changed while the map was open): fit straight away.
    if (view.width > 0 && view.height > 0) fit() else view.addOnFirstLayoutListener { _, _, _, _, _ -> fit() }
}

/** OpenStreetMap's tile servers want a real app name, and the tile cache stays in Truckie's own cache folder. */
private fun setUpOsmdroid(context: Context) {
    val conf = Configuration.getInstance()
    conf.userAgentValue = "Truckie/${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID})"
    val base = File(context.cacheDir, "osmdroid")
    conf.osmdroidBasePath = base
    conf.osmdroidTileCache = File(base, "tiles")
}

/**
 * "You are here" (1.14b): a solid orange 2D side-view truck facing right, with a white edge so it
 * stands out on any map colour. No disc and no pin shape, so it can't pass for a stop.
 */
private fun truckIcon(context: Context): BitmapDrawable {
    val d = context.resources.displayMetrics.density
    val bmp = Bitmap.createBitmap((46 * d).toInt(), (30 * d).toInt(), Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    fun x(v: Float) = (v + 1f) * d
    fun y(v: Float) = (v + 1f) * d
    val box = android.graphics.RectF(x(2f), y(3f), x(27f), y(20f))
    val cab = Path().apply {
        moveTo(x(27f), y(20f)); lineTo(x(27f), y(8f)); lineTo(x(36f), y(8f))
        lineTo(x(41.5f), y(14f)); lineTo(x(42f), y(20f)); close()
    }
    val window = Path().apply {
        moveTo(x(30f), y(10f)); lineTo(x(35.3f), y(10f)); lineTo(x(38.6f), y(14f)); lineTo(x(30f), y(14f)); close()
    }
    val wheels = listOf(x(9f), x(35f))
    val wheelY = y(22f)
    val wheelR = 3.8f * d
    val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); style = Paint.Style.STROKE; strokeWidth = 4f * d; strokeJoin = Paint.Join.ROUND
    }
    val orange = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = HERE_ORANGE }
    val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    // White edge first, then the solid orange body on top; window and hubcaps in white.
    c.drawRoundRect(box, 2f * d, 2f * d, edge); c.drawPath(cab, edge)
    for (wx in wheels) c.drawCircle(wx, wheelY, wheelR, edge)
    c.drawRoundRect(box, 2f * d, 2f * d, orange); c.drawPath(cab, orange)
    c.drawRect(x(26.6f), y(3f), x(27.6f), y(20f), white) // thin gap between box and cab
    c.drawPath(window, white)
    for (wx in wheels) { c.drawCircle(wx, wheelY, wheelR, white); c.drawCircle(wx, wheelY, wheelR - 1.2f * d, orange); c.drawCircle(wx, wheelY, 1.3f * d, white) }
    return BitmapDrawable(context.resources, bmp)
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

/** 1.17: copies [address] and says so (the map's own copy of TruckieScreen's helper). */
private fun copyToClipboard(context: Context, address: String) {
    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Stop address", address))
    android.widget.Toast.makeText(context, "Address copied", android.widget.Toast.LENGTH_SHORT).show()
}
