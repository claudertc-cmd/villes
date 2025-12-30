/**
 * Ce fichier définit les modèles de données pour représenter la structure d'un fichier GPX.
 */
package com.example.villes

/**
 * Représente la structure racine d'un fichier GPX, qui contient une liste de tracés.
 *
 * @property tracks La liste des tracés (Track) dans le fichier GPX.
 */
data class Gpx(val tracks: List<Track>)

/**
 * Représente un tracé (track) dans un fichier GPX, qui est composé d'une liste de segments.
 *
 * @property segments La liste des segments (TrackSegment) de ce tracé.
 */
data class Track(val segments: List<TrackSegment>)

/**
 * Représente un segment de tracé (track segment), qui est une séquence continue de points.
 *
 * @property points La liste des points (TrackPoint) de ce segment.
 */
data class TrackSegment(val points: List<TrackPoint>)

/**
 * Représente un point géographique unique (track point) dans un tracé.
 *
 * @property lat La latitude du point.
 * @property lon La longitude du point.
 */
data class TrackPoint(val lat: Double, val lon: Double)
