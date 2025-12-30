/**
 * Ce fichier contient le ViewModel pour l'application Villes.
 * Il gère la logique métier, l'état de l'interface utilisateur et les interactions de données.
 */
package com.example.villes

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.nio.charset.StandardCharsets
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.system.measureTimeMillis

/**
 * ViewModel pour les écrans de l'application Villes.
 * Ce ViewModel gère la logique de chargement et d'analyse des fichiers GPX,
 * le chargement des villes, et la recherche des villes à proximité du tracé GPX.
 */
class VillesViewModel(application: Application) : AndroidViewModel(application) {

    // Flux d'état pour les données GPX analysées.
    private val _gpx = MutableStateFlow<Gpx?>(null)
    val gpx = _gpx.asStateFlow()

    // Flux d'état pour le nom du fichier GPX sélectionné.
    private val _gpxFileName = MutableStateFlow<String?>(null)
    val gpxFileName = _gpxFileName.asStateFlow()

    // Flux d'état pour la longueur calculée du tracé GPX.
    private val _trackLength = MutableStateFlow(0.0)
    val trackLength = _trackLength.asStateFlow()

    // Flux d'état pour la liste des villes trouvées à proximité.
    private val _nearbyCities = MutableStateFlow<List<City>>(emptyList())
    val nearbyCities = _nearbyCities.asStateFlow()

    // Flux d'état pour les messages d'erreur.
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    // Flux d'état pour indiquer si un calcul est en cours.
    private val _isCalculating = MutableStateFlow(false)
    val isCalculating = _isCalculating.asStateFlow()

    // Flux d'état pour le rayon de recherche actuel.
    private val _searchRadius = MutableStateFlow(1f)
    val searchRadius = _searchRadius.asStateFlow()

    // Flux d'état pour la position du curseur.
    private val _sliderPosition = MutableStateFlow(1f)
    val sliderPosition = _sliderPosition.asStateFlow()

    // Flux d'état pour le temps de traitement de la recherche.
    private val _processingTime = MutableStateFlow(0L)
    val processingTime = _processingTime.asStateFlow()

    // Tâche Coroutine pour la recherche, permettant l'annulation.
    private var searchJob: Job? = null

    // Chargement paresseux de la liste des villes à partir d'un fichier CSV dans les assets.
    private val cities: List<City> by lazy {
        try {
            loadCities(application.applicationContext)
        } catch (e: Exception) {
            _error.value = "Erreur lors du chargement des villes: ${e.message}"
            emptyList()
        }
    }

    /**
     * Gère la sélection d'un fichier GPX par l'utilisateur.
     * @param uri L'URI du fichier GPX sélectionné.
     * @param context Le contexte de l'application.
     */
    fun onGpxFileSelected(uri: Uri, context: Context) {
        // Récupère le nom du fichier à partir de l'URI.
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            cursor.moveToFirst()
            _gpxFileName.value = cursor.getString(nameIndex)
        }

        // Lance une coroutine pour analyser le fichier GPX et lancer la recherche.
        viewModelScope.launch {
            // Affiche l'indicateur de chargement et réinitialise les états.
            _isCalculating.value = true
            _error.value = null
            _gpx.value = null
            _nearbyCities.value = emptyList()

            try {
                val inputStream: InputStream? = context.contentResolver.openInputStream(uri)
                // Exécute l'analyse et le calcul de la longueur en arrière-plan.
                val gpxResult = withContext(Dispatchers.IO) {
                    inputStream?.use { stream ->
                        val parsedGpx = parseGpx(stream)
                        val trackLength = calculateTrackLength(parsedGpx)
                        Pair(parsedGpx, trackLength)
                    }
                }

                if (gpxResult != null) {
                    _gpx.value = gpxResult.first
                    _trackLength.value = gpxResult.second
                    // La recherche qui suit masquera l'indicateur de chargement une fois terminée.
                    onSliderPositionChanged(1f)
                } else {
                    _error.value = "Erreur: Impossible d'ouvrir le fichier"
                    _isCalculating.value = false
                }
            } catch (e: Exception) {
                _error.value = "Erreur lors de l'analyse du fichier: ${e.message}"
                _gpx.value = null
                _isCalculating.value = false
            }
        }
    }

    /**
     * Met à jour la position du curseur et déclenche une recherche.
     * @param position La nouvelle position du curseur.
     */
    fun onSliderPositionChanged(position: Float) {
        _sliderPosition.value = position
        val radius = mapSliderToValue(position)
        onSearchRadiusChanged(radius)
    }

    /**
     * Mappe la position du curseur à une valeur de rayon de recherche.
     */
    private fun mapSliderToValue(sliderPos: Float): Float {
        return if (sliderPos <= 10) {
            sliderPos.roundToInt().toFloat()
        } else {
            10 + ((sliderPos - 10).roundToInt() * 5)
        }.toFloat()
    }

    /**
     * Gère le changement du rayon de recherche.
     * Annule toute recherche précédente et en lance une nouvelle après un court délai (debounce).
     * @param radius Le nouveau rayon de recherche en kilomètres.
     */
    private fun onSearchRadiusChanged(radius: Float) {
        _searchRadius.value = radius
        searchJob?.cancel() // Annule la recherche en cours s'il y en a une.
        searchJob = viewModelScope.launch {
            delay(300) // Attend 300ms pour éviter les calculs trop fréquents lors du glissement du curseur.

            val gpxData = _gpx.value
            if (gpxData != null) {
                _isCalculating.value = true
                val result: List<City>
                val time = measureTimeMillis {
                    // Exécute la logique de recherche sur le thread IO pour ne pas bloquer l'UI.
                    result = withContext(Dispatchers.IO) {
                        findNearbyCitiesLogic(gpxData, cities, radius.toDouble())
                    }
                }
                _nearbyCities.value = result
                _processingTime.value = time
                _isCalculating.value = false // Masque l'indicateur une fois la recherche terminée.
            } else {
                // Si gpx est null, on s'assure que le chargement s'arrête pour éviter un état de chargement infini.
                _isCalculating.value = false
            }
        }
    }

    /**
     * Calcule la longueur totale d'un tracé GPX en utilisant la formule de Haversine.
     * @param gpx Les données GPX.
     * @return La longueur totale du tracé en kilomètres.
     */
    private fun calculateTrackLength(gpx: Gpx): Double {
        return gpx.tracks.sumOf { track ->
            track.segments.sumOf { segment ->
                if (segment.points.size < 2) 0.0 else
                    segment.points.zipWithNext { a, b ->
                        haversine(a.lat, a.lon, b.lat, b.lon)
                    }.sum()
            }
        }
    }

    /**
     * Analyse un flux d'entrée XML (fichier GPX) pour en extraire les points de trace.
     * @param inputStream Le flux d'entrée du fichier GPX.
     * @return Un objet Gpx contenant les données du tracé.
     */
    private fun parseGpx(inputStream: InputStream): Gpx {
        val parser: XmlPullParser = android.util.Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(inputStream, "UTF-8")

        val trackPoints = mutableListOf<TrackPoint>()

        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) {
                continue
            }

            if (parser.name == "trkpt") {
                val lat = parser.getAttributeValue(null, "lat").toDoubleOrNull()
                val lon = parser.getAttributeValue(null, "lon").toDoubleOrNull()
                if (lat != null && lon != null) {
                    trackPoints.add(TrackPoint(lat, lon))
                }
            }
        }
        val segment = TrackSegment(trackPoints)
        val track = Track(listOf(segment))
        return Gpx(listOf(track))
    }

    /**
     * Charge la liste des villes à partir d'un fichier CSV dans les assets.
     * @param context Le contexte de l'application.
     * @return Une liste d'objets City.
     */
    private fun loadCities(context: Context): List<City> {
        return context.assets.open("cities.csv").bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
            lines.drop(1) // Ignore la ligne d'en-tête.
                .mapNotNull { line ->
                    try {
                        val parts = line.split(';')
                        if (parts.size >= 4) {
                            val name = parts[0].trim()
                            val lat = parts[2].trim().toDouble()
                            val lon = parts[3].trim().toDouble()
                            City(name, lat, lon)
                        } else {
                            null
                        }
                    } catch (e: Exception) {
                        null
                    }
                }.toList()
        }
    }

    /**
     * Logique principale pour trouver les villes à proximité d'un tracé GPX.
     * La méthode utilise une recherche en deux passes (approximative puis affinée) pour garantir
     * à la fois la performance et la précision du tri.
     * La liste finale est triée par ordre d'apparition sur le tracé, puis par distance au tracé.
     *
     * @param gpx Les données GPX.
     * @param cities La liste de toutes les villes.
     * @param radius Le rayon de recherche en kilomètres.
     * @return Une liste de villes triées logiquement.
     */
    private fun findNearbyCitiesLogic(gpx: Gpx, cities: List<City>, radius: Double): List<City> {
        data class CityProximityInfo(val city: City, val firstPointIndex: Int, val distance: Double)

        val allPoints = gpx.tracks.flatMap { it.segments.flatMap { it.points } }
        if (allPoints.isEmpty()) return emptyList()

        // Étape 1: Échantillonnage pour une recherche rapide.
        val sampleStep = max(1, allPoints.size / 1000)
        val sampledPointsWithIndex = allPoints.mapIndexedNotNull { index, point ->
            if (index % sampleStep == 0) point to index else null
        }.ifEmpty { 
            if (allPoints.isNotEmpty()) listOf(allPoints.first() to 0) else emptyList()
        }

        // Crée une boîte englobante pour un premier filtrage grossier.
        var minLat = allPoints[0].lat
        var maxLat = allPoints[0].lat
        var minLon = allPoints[0].lon
        var maxLon = allPoints[0].lon
        for (i in 1 until allPoints.size) {
            minLat = min(minLat, allPoints[i].lat)
            maxLat = max(maxLat, allPoints[i].lat)
            minLon = min(minLon, allPoints[i].lon)
            maxLon = max(maxLon, allPoints[i].lon)
        }

        val latOffset = radius / 111.0
        val lonOffset = radius / (111.0 * cos(Math.toRadians((minLat + maxLat) / 2.0)))

        val candidateCities = cities.filter {
            it.latitude in (minLat - latOffset)..(maxLat + latOffset) && it.longitude in (minLon - lonOffset)..(maxLon + lonOffset)
        }

        val nearbyCitiesInfo = mutableListOf<CityProximityInfo>()

        for (city in candidateCities) {
            var firstFoundSampledIndex = -1

            // Étape 2: Trouve le PREMIER point échantillonné proche de la ville.
            for (i in sampledPointsWithIndex.indices) {
                val (point, _) = sampledPointsWithIndex[i]
                if (haversine(point.lat, point.lon, city.latitude, city.longitude) < radius) {
                    firstFoundSampledIndex = i
                    break
                }
            }
            
            if (firstFoundSampledIndex != -1) {
                val firstFoundSampledOriginalIndex = sampledPointsWithIndex[firstFoundSampledIndex].second

                // Étape 3: Définit une fenêtre de recherche affinée, en arrière du premier point trouvé.
                val windowStartIndex = if (firstFoundSampledIndex > 0) {
                    sampledPointsWithIndex[firstFoundSampledIndex - 1].second
                } else {
                    0
                }
                val windowEndIndex = firstFoundSampledOriginalIndex

                // Étape 4: Recherche le PREMIER point réel dans cette fenêtre.
                for (i in windowStartIndex..windowEndIndex) {
                    val point = allPoints[i]
                    val distance = haversine(point.lat, point.lon, city.latitude, city.longitude)
                    if (distance < radius) {
                        // Point de premier contact trouvé. On l'ajoute et on arrête la recherche pour cette ville.
                        nearbyCitiesInfo.add(CityProximityInfo(city, i, distance))
                        break 
                    }
                }
            }
        }

        // Étape 5: Trie les résultats en se basant sur l'index réel du point de premier contact.
        return nearbyCitiesInfo
            .sortedWith(compareBy({ it.firstPointIndex }, { it.distance }))
            .map { it.city }
    }


    /**
     * Calcule la distance en kilomètres entre deux points géographiques en utilisant la formule de Haversine.
     * @param lat1 Latitude du premier point.
     * @param lon1 Longitude du premier point.
     * @param lat2 Latitude du deuxième point.
     * @param lon2 Longitude du deuxième point.
     * @return La distance en kilomètres.
     */
    private fun haversine(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371 // Rayon de la Terre en kilomètres.
        val latDistance = Math.toRadians(lat2 - lat1)
        val lonDistance = Math.toRadians(lon2 - lon1)
        val a = sin(latDistance / 2) * sin(latDistance / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(lonDistance / 2) * sin(lonDistance / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return r * c
    }
}
