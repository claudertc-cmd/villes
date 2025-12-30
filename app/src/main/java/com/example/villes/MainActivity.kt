/**
 * Ce fichier contient l'activité principale de l'application, qui sert de point d'entrée,
 * ainsi que la configuration de la navigation et l'interface utilisateur de l'écran principal.
 */
package com.example.villes

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.villes.ui.theme.VillesTheme
import org.osmdroid.config.Configuration
import java.net.URLEncoder
import kotlin.math.roundToInt

/**
 * L'activité principale de l'application.
 * Elle est responsable de la configuration initiale et de l'affichage de l'interface utilisateur.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Charge la configuration d'osmdroid pour l'affichage des cartes.
        Configuration.getInstance().load(this, getSharedPreferences("osmdroid", MODE_PRIVATE))
        // Active l'affichage bord à bord pour une expérience utilisateur plus immersive.
        enableEdgeToEdge()
        // Définit le contenu de l'activité avec Jetpack Compose.
        setContent {
            VillesTheme {
                AppNavigation()
            }
        }
    }
}

/**
 * Gère la navigation entre les différents écrans de l'application.
 */
@Composable
fun AppNavigation() {
    // Crée un contrôleur de navigation pour gérer les déplacements entre les écrans.
    val navController = rememberNavController()
    // Obtient une instance du VillesViewModel, qui est partagée entre les écrans.
    val villesViewModel: VillesViewModel = viewModel()

    // Définit le graphe de navigation avec un écran de démarrage "main".
    NavHost(navController = navController, startDestination = "main") {
        // Définit la destination "main", qui affiche le MainScreen.
        composable("main") {
            MainScreen(
                navController = navController,
                viewModel = villesViewModel
            )
        }
        // Définit la destination "map", qui affiche le MapScreen.
        composable("map") { MapScreen(viewModel = villesViewModel) }
    }
}

/**
 * L'écran principal de l'application.
 * Permet à l'utilisateur de sélectionner un fichier GPX et affiche les informations associées.
 *
 * @param navController Le contrôleur de navigation pour se déplacer vers d'autres écrans.
 * @param viewModel Le ViewModel contenant la logique métier et les données.
 * @param modifier Le modificateur pour personnaliser l'agencement.
 */
@Composable
fun MainScreen(
    navController: NavController,
    viewModel: VillesViewModel,
    modifier: Modifier = Modifier
) {
    // Récupère les états depuis le ViewModel et les observe pour les mises à jour de l'interface utilisateur.
    val gpx by viewModel.gpx.collectAsState()
    val gpxFileName by viewModel.gpxFileName.collectAsState()
    val trackLength by viewModel.trackLength.collectAsState()
    val nearbyCities by viewModel.nearbyCities.collectAsState()
    val error by viewModel.error.collectAsState()
    val sliderPosition by viewModel.sliderPosition.collectAsState()
    val isCalculating by viewModel.isCalculating.collectAsState()
    val processingTime by viewModel.processingTime.collectAsState()
    val context = LocalContext.current

    // Prépare un lanceur pour l'activité de sélection de document (fichier GPX).
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        // Lorsque l'utilisateur sélectionne un fichier, son URI est transmise au ViewModel.
        uri?.let { viewModel.onGpxFileSelected(it, context) }
    }

    /**
     * Mappe la position du curseur (slider) à une valeur de rayon de recherche.
     * La relation n'est pas linéaire : de 1 à 10km avec un pas de 1, puis de 10 à 30km avec un pas de 5.
     * @param sliderPos La position actuelle du curseur (de 1f à 14f).
     * @return Le rayon de recherche en kilomètres.
     */
    fun mapSliderToValue(sliderPos: Float): Float {
        return if (sliderPos <= 10) {
            sliderPos.roundToInt().toFloat()
        } else {
            10 + ((sliderPos - 10).roundToInt() * 5)
        }.toFloat()
    }

    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Bouton pour lancer la sélection de fichier GPX.
            Button(onClick = { launcher.launch(arrayOf("application/gpx+xml", "application/xml", "text/xml")) }) {
                Text("Sélectionner un fichier GPX")
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Affiche les informations sur le tracé dès que le fichier GPX est chargé.
            if (gpx != null) {
                gpxFileName?.let {
                    Text(text = "Fichier: $it", fontStyle = FontStyle.Italic)
                }
                Text(text = "Longueur du parcours: ${trackLength.roundToInt()} km")

                Spacer(modifier = Modifier.height(16.dp))

                val currentSearchRadius = mapSliderToValue(sliderPosition).roundToInt()
                Text("Distance de recherche: $currentSearchRadius km")
                Slider(
                    value = sliderPosition,
                    onValueChange = { viewModel.onSliderPositionChanged(it) },
                    valueRange = 1f..14f,
                    steps = 12
                )

                Spacer(modifier = Modifier.height(16.dp))
            }

            // Affiche l'état (erreur, chargement, résultats ou état initial).
            when {
                error != null -> {
                    Text(text = error!!)
                }
                isCalculating -> {
                    CircularProgressIndicator()
                }
                gpx == null -> {
                    Text("Veuillez sélectionner un fichier GPX.")
                }
                else -> {
                    // Affiche les résultats une fois le calcul terminé.
                    Button(onClick = { navController.navigate("map") }) {
                        Text("Afficher la carte")
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Row {
                        Text("${nearbyCities.size} localités trouvées")
                        Spacer(modifier = Modifier.weight(1f))
                        Text("(${processingTime}ms)")
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(nearbyCities) { city ->
                            val encodedCityName = URLEncoder.encode(city.name, "UTF-8")
                            val url = "https://fr.wikipedia.org/wiki/$encodedCityName"
                            Text(
                                text = city.name,
                                modifier = Modifier
                                    .padding(vertical = 4.dp)
                                    .clickable {
                                        val intent = Intent(Intent.ACTION_VIEW).apply {
                                            data = Uri.parse(url)
                                        }
                                        context.startActivity(intent)
                                    },
                                color = MaterialTheme.colorScheme.primary,
                                textDecoration = TextDecoration.Underline
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Prévisualisation de l'écran principal dans l'éditeur de Jetpack Compose.
 * Note : La prévisualisation complète avec un NavController n'est pas activée ici.
 */
@Preview(showBackground = true)
@Composable
fun MainScreenPreview() {
    VillesTheme {
        // MainScreen() // This preview won't work with NavController
    }
}
