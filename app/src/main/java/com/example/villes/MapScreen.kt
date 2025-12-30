/**
 * Ce fichier définit l'écran de la carte, qui affiche le tracé GPX et les villes à proximité.
 */
package com.example.villes

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

/**
 * Affiche une carte osmdroid avec le tracé GPX et des marqueurs pour les villes à proximité.
 *
 * @param viewModel Le ViewModel qui fournit les données GPX et la liste des villes.
 */
@Composable
fun MapScreen(viewModel: VillesViewModel) {
    // Observe les données GPX et la liste des villes depuis le ViewModel.
    val gpx by viewModel.gpx.collectAsState()
    val cities by viewModel.nearbyCities.collectAsState()

    Box(modifier = Modifier.fillMaxSize()) {
        // AndroidView est utilisé pour intégrer une vue Android traditionnelle (MapView) dans Compose.
        AndroidView(
            // La factory crée l'instance de MapView.
            factory = { context ->
                MapView(context).apply {
                    // Définit la source des tuiles de la carte (par exemple, OpenStreetMap).
                    setTileSource(TileSourceFactory.MAPNIK)
                    // Active les contrôles multi-touch (zoom, rotation).
                    setMultiTouchControls(true)
                }
            },
            // Le bloc update est appelé lorsque l'état (gpx ou cities) change, pour mettre à jour la carte.
            update = { mapView ->
                // Efface tous les overlays précédents (tracés, marqueurs) pour redessiner.
                mapView.overlays.clear()

                // Dessine le tracé GPX s'il est disponible.
                gpx?.let { gpxData ->
                    // Extrait tous les points géographiques du GPX.
                    val geoPoints = gpxData.tracks.flatMap { track -> track.segments.flatMap { segment -> segment.points.map { point -> GeoPoint(point.lat, point.lon) } } }
                    if (geoPoints.isNotEmpty()) {
                        // Crée une polyligne pour représenter le tracé.
                        val polyline = Polyline()
                        polyline.setPoints(geoPoints)
                        polyline.color = Color.Red.hashCode() // Définit la couleur du tracé.
                        mapView.overlays.add(polyline) // Ajoute le tracé à la carte.

                        // Centre la carte sur le premier point du tracé et définit un niveau de zoom.
                        mapView.controller.setZoom(10.0)
                        mapView.controller.setCenter(geoPoints.first())
                    }
                }

                // Ajoute un marqueur pour chaque ville à proximité.
                cities.forEach { city ->
                    val marker = Marker(mapView)
                    marker.position = GeoPoint(city.latitude, city.longitude) // Positionne le marqueur.
                    marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM) // Ancre le marqueur.
                    marker.title = city.name // Définit le titre du marqueur (visible au clic).
                    mapView.overlays.add(marker) // Ajoute le marqueur à la carte.
                }
                // Redessine la carte pour afficher les changements.
                mapView.invalidate()
            }
        )
    }
}
