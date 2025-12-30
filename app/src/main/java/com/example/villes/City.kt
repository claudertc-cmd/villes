/**
 * Ce fichier définit le modèle de données pour une ville.
 */
package com.example.villes

/**
 * Représente une ville avec son nom et ses coordonnées géographiques.
 *
 * @property name Le nom de la ville.
 * @property latitude La latitude de la ville.
 * @property longitude La longitude de la ville.
 */
data class City(val name: String, val latitude: Double, val longitude: Double)
