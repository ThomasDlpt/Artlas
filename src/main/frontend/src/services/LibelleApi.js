import { get } from './ApiClient.js'

// Noms de la carte (régions, départements, communes) choisis par le serveur selon la zone et le zoom.
const MOCK = import.meta.env.VITE_USE_MOCK !== 'false'

// Simulation : quelques noms autour de Rennes, avec les mêmes règles de zoom que LibelleService
const FICTIFS = [
  { type: 'REGION', nom: 'Bretagne', latitude: 48.24, longitude: -2.83, poids: 5000 },
  { type: 'DEPARTEMENT', nom: 'Ille-et-Vilaine', latitude: 48.18, longitude: -1.67, poids: 1200 },
  { type: 'COMMUNE', nom: 'Rennes', latitude: 48.111, longitude: -1.68, poids: 210 },
  { type: 'COMMUNE', nom: 'Cesson-Sévigné', latitude: 48.121, longitude: -1.603, poids: 8 },
  { type: 'COMMUNE', nom: 'Saint-Jacques-de-la-Lande', latitude: 48.09, longitude: -1.72, poids: 7 },
]
const SEUILS_COMMUNE = { 7: 150, 8: 60, 9: 25, 10: 10, 11: 4 }

/** [{ type: 'REGION' | 'DEPARTEMENT' | 'COMMUNE', nom, latitude, longitude, poids }] */
export async function lister(bbox, zoom) {
  if (MOCK) {
    return FICTIFS.filter((l) => {
      if (l.type === 'REGION') return zoom <= 7
      if (l.type === 'DEPARTEMENT') return zoom >= 8 && zoom <= 9
      return zoom <= 16 && l.poids >= (zoom <= 6 ? 400 : SEUILS_COMMUNE[zoom] ?? 1)
    })
  }
  return get('/libelles', { ...bbox, zoom })
}
