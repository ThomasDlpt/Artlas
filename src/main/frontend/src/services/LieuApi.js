import { get } from './ApiClient.js'
import { LIEUX_FICTIFS } from '../data/lieuxFictifs.js'

// Tant que le backend n'expose pas d'API REST, on travaille sur des données fictives.
// Passer VITE_USE_MOCK=false (fichier .env.local) pour appeler le vrai backend.
const MOCK = import.meta.env.VITE_USE_MOCK !== 'false'

function correspond(lieu, filtre) {
  if (lieu.masque) return false // masqué par un administrateur
  if (!filtre) return true
  const { texte, types = [], codeDepartement, label } = filtre
  if (types.length && !types.includes(lieu.type)) return false
  if (codeDepartement && lieu.adresse.commune.departement.code !== codeDepartement) return false
  if (label && !lieu.labels.includes(label)) return false
  if (texte && !lieu.nom.toLowerCase().includes(texte.toLowerCase())) return false
  return true
}

const attendre = (ms) => new Promise((r) => setTimeout(r, ms))

// Simulation : en vrai, ce sont les départements des lieux importés de Basilic (champs N_Département / Département).
const DEPARTEMENTS_FICTIFS = [
  { code: '22', nom: 'Côtes-d’Armor' },
  { code: '29', nom: 'Finistère' },
  { code: '35', nom: 'Ille-et-Vilaine' },
  { code: '44', nom: 'Loire-Atlantique' },
  { code: '49', nom: 'Maine-et-Loire' },
  { code: '50', nom: 'Manche' },
  { code: '53', nom: 'Mayenne' },
  { code: '56', nom: 'Morbihan' },
  { code: '72', nom: 'Sarthe' },
  { code: '85', nom: 'Vendée' },
]

/** Départements connus de la base, triés par code : [{ code, nom }]. */
export async function listerDepartements() {
  if (MOCK) {
    await attendre(100)
    return DEPARTEMENTS_FICTIFS
  }
  return get('/departements')
}

export async function rechercher(filtre) {
  if (MOCK) {
    await attendre(150)
    return LIEUX_FICTIFS.filter((l) => correspond(l, filtre))
  }
  return get('/lieux', filtre)
}

export async function rechercherDansZone(bbox, filtre) {
  if (MOCK) {
    await attendre(150)
    return LIEUX_FICTIFS.filter((l) => {
      const { latitude: lat, longitude: lon } = l.adresse
      return lat >= bbox.latMin && lat <= bbox.latMax && lon >= bbox.lonMin && lon <= bbox.lonMax && correspond(l, filtre)
    }).map((l) => ({ ...l, importance: importanceFictive(l) }))
  }
  return get('/lieux/zone', { ...bbox, ...filtre })
}

// ---------- Simulation de la sélection du serveur (SelectionLieuxService, Importance) ----------
const TAILLE_CASE_PX = 48
const POIDS_TYPE = { MUSEE: 50, THEATRE: 45, LIEU_EXPOSITION: 40, CINEMA: 35, MONUMENT: 25, BIBLIOTHEQUE: 15, AUTRE: 10 }
const importanceFictive = (l) =>
  (POIDS_TYPE[l.type] ?? 10) + (l.labels?.includes('Musée de France') ? 20 : 0) +
  (l.description ? 10 : 0) + (l.siteWeb ? 5 : 0) + (l.photo ? 5 : 0)

// Le plus important de chaque case d'environ 48 px à l'écran
function selectionFictive(lieux, bbox, zoom) {
  const pasLon = (TAILLE_CASE_PX * 360) / (256 * 2 ** zoom)
  const pasLat = pasLon * Math.cos((((bbox.latMin + bbox.latMax) / 2) * Math.PI) / 180)
  const cases = new Map()
  lieux.forEach((lieu) => {
    const l = { ...lieu, importance: importanceFictive(lieu) }
    const cle = `${Math.floor(l.adresse.latitude / pasLat)}:${Math.floor(l.adresse.longitude / pasLon)}`
    const deja = cases.get(cle)
    if (!deja || l.importance > deja.importance) cases.set(cle, l)
  })
  return [...cases.values()]
}

/** Carte dézoomée : le lieu le plus important de chaque petite case de la zone. */
export async function selectionnerDansZone(bbox, zoom, filtre) {
  if (MOCK) {
    await attendre(150)
    const dansZone = LIEUX_FICTIFS.filter((l) => {
      const { latitude: lat, longitude: lon } = l.adresse
      return lat >= bbox.latMin && lat <= bbox.latMax && lon >= bbox.lonMin && lon <= bbox.lonMax && correspond(l, filtre)
    })
    return selectionFictive(dansZone, bbox, zoom)
  }
  return get('/lieux/selection', { ...bbox, zoom, ...filtre })
}

export async function selectionner(idLieu) {
  if (MOCK) {
    await attendre(100)
    return LIEUX_FICTIFS.find((l) => l.id === idLieu && !l.masque) ?? null
  }
  try {
    return await get(`/lieux/${encodeURIComponent(idLieu)}`)
  } catch (e) {
    if (e?.statut === 404) return null // lieu inconnu ou masqué : même réponse qu'en simulation
    throw e
  }
}
