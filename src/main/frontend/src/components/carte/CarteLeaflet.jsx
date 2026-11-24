import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import L from './leafletGlobal.js'
import { svgIcone, nomIconeType } from '../Icone.jsx'
import { libelleType } from '../../data/referentiels.js'
import { coordonnees, pointValide } from '../../data/coordonnees.js'
import useNotification from '../../context/NotificationContext.jsx'
import ControlesCarte from './ControlesCarte.jsx'
import { placerLibelles } from './placementLibelles.js'
import useLibelles from '../../hooks/useLibelles.js'
import './carte.css'

const CENTRE_RENNES = [48.1113, -1.6800]
// Valeur par défaut stable : une nouvelle fonction à chaque rendu reconstruirait tous les marqueurs
const AUCUNE_ETAPE = () => null

// CARTO exige désormais une clé d'API : on utilise les tuiles OpenStreetMap (usage léger, attribution obligatoire).
// Pour la production, prévoir un fournisseur dédié (IGN Géoplateforme « Plan IGN », MapTiler, etc.).
const FONDS = {
  plan: {
    url: 'https://tile.openstreetmap.org/{z}/{x}/{y}.png',
    options: { attribution: '© OpenStreetMap contributors', maxZoom: 19 },
  },
  // Orthophotos de l'IGN (Géoplateforme, accès libre sans clé)
  satellite: {
    url:
      'https://data.geopf.fr/wmts?SERVICE=WMTS&REQUEST=GetTile&VERSION=1.0.0&LAYER=ORTHOIMAGERY.ORTHOPHOTOS' +
      '&STYLE=normal&TILEMATRIXSET=PM&FORMAT=image/jpeg&TILEMATRIX={z}&TILEROW={y}&TILECOL={x}',
    options: { attribution: 'Orthophotos © IGN · © OpenStreetMap contributors', maxZoom: 19, maxNativeZoom: 19 },
  },
}

// Noms dessinés par l'application (texte HTML, net à tout zoom) : tous sur le satellite, qui n'en a aucun ;
// sur le plan, OpenStreetMap affiche déjà régions et villes : on n'ajoute que les départements.
const TYPES_LIBELLES = { satellite: null, plan: ['DEPARTEMENT'] }

function creerIconeLibelle({ libelle, dx, dy, largeur, hauteur, classe }) {
  return L.divIcon({
    className: 'atl-libelle-conteneur',
    html: `<span class="atl-libelle ${classe}" aria-hidden="true">${echapper(libelle.nom)}</span>`,
    iconSize: [largeur, hauteur],
    iconAnchor: [largeur / 2 - dx, hauteur / 2 - dy], // le centre du nom est décalé de (dx, dy) par rapport au point
  })
}

const CLE_FOND = 'artlas.fond'
function lireFond() {
  try { return localStorage.getItem(CLE_FOND) === 'satellite' ? 'satellite' : 'plan' } catch { return 'plan' }
}
function memoriserFond(fond) {
  try { localStorage.setItem(CLE_FOND, fond) } catch { /* stockage indisponible : tant pis */ }
}

function bboxDepuis(bounds) {
  return { latMin: bounds.getSouth(), latMax: bounds.getNorth(), lonMin: bounds.getWest(), lonMax: bounds.getEast() }
}

const echapper = (t) => String(t).replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c])

function creerIcone(lieu, actif, survole, etape) {
  const taille = actif ? 40 : 32
  const infobulle = survole ? `<span class="atl-marqueur__infobulle">${echapper(lieu.nom)}</span>` : ''
  const numero = etape ? `<span class="atl-marqueur__etape">${etape}</span>` : ''
  return L.divIcon({
    className: 'atl-marqueur-conteneur',
    html: `<span class="atl-marqueur${actif ? ' atl-marqueur--actif' : ''}" data-type="${lieu.type}">${svgIcone(nomIconeType(lieu.type), 16)}${numero}</span>${infobulle}`,
    iconSize: [taille, taille],
    iconAnchor: [taille / 2, taille / 2],
  })
}

// ---------- Désencombrement, comme les points d'intérêt de Google Maps ----------
// Deux règles, toutes deux relâchées en zoomant :
// 1. seuil d'importance : de loin, seuls les lieux majeurs (scores : voir backend Importance.java) ;
// 2. écart minimal à l'écran avec un marqueur plus important déjà placé.
const ZOOM_TOUT_AFFICHER = 17 // de très près, tout est affiché

// Scores : musée 50, théâtre 45, exposition 40, cinéma 35, monument 25, bibliothèque 15, autre 10 ;
// + 20 Musée de France, + 10 description, + 5 site web, + 5 photo
// Réglés en regardant Rennes et la Bretagne dans une fenêtre d'environ 770 × 730 px
function importanceMin(zoom) {
  if (zoom < 11) return 35 // musées, théâtres, expositions, cinémas (et monuments très documentés)
  if (zoom < 12) return 30 // + monuments avec description
  if (zoom < 14) return 25 // + tous les monuments
  if (zoom < 15) return 15 // + bibliothèques
  return 0 // + le reste
}

function ecartMinPx(zoom) {
  if (zoom < 11) return 110
  if (zoom < 13) return 76
  if (zoom < 15) return 48
  return 40
}

// Index spatial simple : cases de la taille de l'écart, on ne regarde que les 9 cases voisines
function creerIndex(ecart) {
  const cases = new Map()
  const cle = (i, j) => `${i}:${j}`
  return {
    ajouter(p) {
      const k = cle(Math.floor(p.x / ecart), Math.floor(p.y / ecart))
      if (!cases.has(k)) cases.set(k, [])
      cases.get(k).push(p)
    },
    chevauche(p) {
      const i = Math.floor(p.x / ecart)
      const j = Math.floor(p.y / ecart)
      for (let di = -1; di <= 1; di++) {
        for (let dj = -1; dj <= 1; dj++) {
          for (const q of cases.get(cle(i + di, j + dj)) ?? []) {
            if (Math.hypot(p.x - q.x, p.y - q.y) < ecart) return true
          }
        }
      }
      return false
    },
  }
}

/**
 * Carte plein écran : fonds plan / satellite, noms de régions / départements / villes, marqueurs désencombrés,
 * tracé du circuit, contrôles.
 * Elle signale la zone visible et le niveau de zoom via `surDeplacement(bbox, zoom)`.
 */
export default function CarteLeaflet({
  lieux, idSelectionne, idSurvole, numeroEtape = AUCUNE_ETAPE, trace = null,
  surDeplacement, surClicLieu, surSurvolLieu,
  regrouper = true, // désencombrement : masque les marqueurs qui en chevauchent un plus important
  filtreActif = false, // recherche filtrée : tous ses résultats restent visibles, sauf chevauchement (pas de seuil d'importance)
  controles = 'complets', // 'complets' (fond, autour de moi, zoom, assistant) ou 'zoom'
  cadrage = null, // [[lat, lon], …] : la carte s'ajuste pour montrer ces points
  margeGauche = 0, // largeur (px) cachée par un panneau à gauche, pour le cadrage
  partieBasCachee = 0, // part de la hauteur (0 à 1) cachée par un volet en bas (mobile), pour le cadrage
}) {
  const { notifier } = useNotification()
  const conteneur = useRef(null)
  const carte = useRef(null)
  const groupe = useRef(null)
  const groupeEtapes = useRef(null) // étapes du circuit : toujours affichées
  const coucheTrace = useRef(null)
  const coucheFond = useRef(null)
  const coucheLibelles = useRef(null) // noms de régions, départements, villes
  const libellesAffiches = useRef(new Map()) // clé du nom -> { marqueur, ancre } : un nom resté en place n'est pas recréé
  const libellesAPlacer = useRef([])
  const position = useRef(null)
  const precision = useRef(null)
  const [fond, setFond] = useState(lireFond)
  const [localisation, setLocalisation] = useState(false)
  const [vue, setVue] = useState(null) // { bbox, zoom } après chaque déplacement : sert à charger les noms
  const libelles = useLibelles(vue)
  const marqueurs = useRef(new Map()) // id du lieu -> { marqueur, lieu, etape }
  const misEnAvant = useRef({ selectionne: null, survole: null }) // état déjà appliqué aux icônes
  // Valeurs du dernier rendu validé, lues par les marqueurs : un survol ne doit pas reconstruire toute la carte.
  // Mises à jour en effet de mise en page : avant les effets ci-dessous, jamais pendant le rendu.
  const courant = useRef({})
  useLayoutEffect(() => {
    courant.current = { idSelectionne, idSurvole, surClicLieu, surSurvolLieu }
  })

  // Création unique de la carte
  useEffect(() => {
    const reduireMouvement = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    const c = L.map(conteneur.current, {
      center: CENTRE_RENNES,
      zoom: 15,
      minZoom: 5,
      maxZoom: 19,
      zoomControl: false,
      zoomAnimation: !reduireMouvement,
    })
    // Noms de lieux : au-dessus des tuiles (200), sous le tracé (400) et les marqueurs (600), sans capter les clics
    c.createPane('noms')
    c.getPane('noms').style.zIndex = 350
    c.getPane('noms').style.pointerEvents = 'none'
    coucheLibelles.current = L.layerGroup().addTo(c)
    coucheTrace.current = L.layerGroup().addTo(c) // sous les marqueurs
    groupe.current = L.featureGroup().addTo(c)
    groupeEtapes.current = L.featureGroup().addTo(c)
    carte.current = c

    const signaler = () => {
      const bbox = bboxDepuis(c.getBounds())
      surDeplacement?.(bbox, c.getZoom())
      setVue({ bbox, zoom: c.getZoom() })
    }
    c.on('moveend', signaler)
    c.on('zoomend', () => desencombrer.current()) // les distances à l'écran changent avec le zoom, pas avec un déplacement
    signaler()

    return () => {
      c.remove()
      carte.current = null
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  // Fond de carte : on retire une couche de tuiles et on ajoute l'autre
  useEffect(() => {
    const c = carte.current
    if (!c) return
    if (coucheFond.current) c.removeLayer(coucheFond.current)
    coucheFond.current = L.tileLayer(FONDS[fond].url, FONDS[fond].options).addTo(c)
    coucheFond.current.bringToBack()
    memoriserFond(fond)
  }, [fond])

  // Noms reçus ou fond changé : on garde les types utiles à ce fond, puis on replace tout
  useEffect(() => {
    const types = TYPES_LIBELLES[fond]
    libellesAPlacer.current = types ? libelles.filter((l) => types.includes(l.type)) : libelles
    desencombrer.current()
  }, [libelles, fond])

  // Noms placés après les marqueurs (qui restent prioritaires). Un nom déjà affiché au même endroit n'est pas
  // recréé : il ne rejoue pas son apparition en fondu à chaque survol ou déplacement.
  const placerNoms = (c, pointsMarqueurs) => {
    const places = placerLibelles(
      libellesAPlacer.current,
      (l) => c.latLngToLayerPoint([l.latitude, l.longitude]),
      pointsMarqueurs,
    )
    const affiches = libellesAffiches.current
    const vus = new Set()
    places.forEach((place) => {
      const { libelle } = place
      const cle = `${libelle.type}|${libelle.nom}|${libelle.latitude}|${libelle.longitude}`
      const ancre = `${place.dx}|${place.dy}|${place.classe}`
      vus.add(cle)
      const deja = affiches.get(cle)
      if (!deja) {
        const marqueur = L.marker([libelle.latitude, libelle.longitude], {
          icon: creerIconeLibelle(place), pane: 'noms', interactive: false, keyboard: false,
        })
        coucheLibelles.current.addLayer(marqueur)
        affiches.set(cle, { marqueur, ancre })
      } else if (deja.ancre !== ancre) {
        deja.marqueur.setIcon(creerIconeLibelle(place))
        deja.ancre = ancre
      }
    })
    affiches.forEach((e, cle) => {
      if (vus.has(cle)) return
      coucheLibelles.current.removeLayer(e.marqueur)
      affiches.delete(cle)
    })
  }

  // Affiche les marqueurs du plus important au moins important, en sautant ceux qui en chevauchent un déjà placé.
  // Le lieu sélectionné ou survolé (ex. depuis la liste) est toujours affiché ; les étapes du circuit aussi (groupe à part).
  // Dans une ref : appelé par l'événement zoomend, créé une seule fois.
  const desencombrer = useRef(() => {})
  desencombrer.current = () => {
    const c = carte.current
    if (!c || !groupe.current) return
    const { idSelectionne: selectionne, idSurvole: survole } = courant.current
    const zoom = c.getZoom()
    const toutAfficher = !regrouper || zoom >= ZOOM_TOUT_AFFICHER
    // Avec un filtre (ex. bibliothèques), le seuil masquerait des résultats de la liste qui ne gênent aucun marqueur
    const seuil = filtreActif ? 0 : importanceMin(zoom)
    const prioritaire = (m) => m.lieu.id === selectionne || m.lieu.id === survole
    const index = creerIndex(ecartMinPx(zoom))
    const affiches = [] // centres des marqueurs affichés : les noms les évitent
    const candidats = []
    marqueurs.current.forEach((m) => {
      if (m.etape && regrouper) {
        const p = c.latLngToLayerPoint(m.marqueur.getLatLng()) // place occupée par l'étape
        index.ajouter(p)
        affiches.push(p)
      } else {
        candidats.push(m)
      }
    })
    candidats.sort((a, b) =>
      (prioritaire(b) - prioritaire(a)) ||
      ((b.lieu.importance ?? 0) - (a.lieu.importance ?? 0)) ||
      (a.lieu.id < b.lieu.id ? -1 : 1)) // ordre stable : les mêmes lieux restent affichés d'un déplacement à l'autre
    candidats.forEach((m) => {
      const p = c.latLngToLayerPoint(m.marqueur.getLatLng())
      // un lieu sans score (données fictives anciennes) n'est pas écarté par le seuil
      const assezImportant = (m.lieu.importance ?? seuil) >= seuil
      const visible = toutAfficher || prioritaire(m) || (assezImportant && !index.chevauche(p))
      if (visible) {
        index.ajouter(p)
        affiches.push(p)
        if (!groupe.current.hasLayer(m.marqueur)) groupe.current.addLayer(m.marqueur)
      } else if (groupe.current.hasLayer(m.marqueur)) {
        groupe.current.removeLayer(m.marqueur)
      }
    })
    placerNoms(c, affiches)
  }

  // Marqueurs : reconstruits seulement quand les lieux ou les numéros d'étape changent
  useEffect(() => {
    if (!groupe.current) return
    groupe.current.clearLayers()
    groupeEtapes.current.clearLayers()
    marqueurs.current.clear()
    const { idSelectionne: selectionne, idSurvole: survole } = courant.current
    lieux.forEach((lieu) => {
      const point = coordonnees(lieu)
      if (!point) return // adresse inconnue : le lieu reste dans la liste, mais pas sur la carte
      const etape = numeroEtape(lieu.id)
      const actif = lieu.id === selectionne || lieu.id === survole
      const libelle = `${libelleType(lieu.type)}, ${lieu.nom}${etape ? `, étape ${etape}` : ''}`
      const marqueur = L.marker(point, {
        icon: creerIcone(lieu, actif, lieu.id === survole, etape),
        keyboard: true, // focusable, role=button
        zIndexOffset: actif ? 1000 : 0,
      })
        // L'option alt de Leaflet ne vaut que pour les icônes <img> : nos icônes sont des <div>.
        // L'élément est recréé chaque fois que le désencombrement réaffiche le marqueur, d'où l'événement add.
        .on('add', (e) => e.target.getElement()?.setAttribute('aria-label', libelle))
        .on('click', () => courant.current.surClicLieu?.(lieu.id))
        .on('mouseover', () => courant.current.surSurvolLieu?.(lieu.id))
        .on('mouseout', () => courant.current.surSurvolLieu?.(null))
      marqueurs.current.set(lieu.id, { marqueur, lieu, etape })
      if (etape && regrouper) groupeEtapes.current.addLayer(marqueur)
    })
    misEnAvant.current = { selectionne, survole }
    desencombrer.current() // ajoute au groupe les marqueurs qui ne se chevauchent pas
  }, [lieux, numeroEtape, regrouper])

  // Filtre posé ou retiré : le seuil d'importance change (les lieux, eux, peuvent arriver plus tard ou pas du tout)
  useEffect(() => {
    desencombrer.current()
  }, [filtreActif])

  // Survol et sélection : seuls les marqueurs concernés changent d'icône.
  // setIcon réutilise l'élément HTML du marqueur : le focus clavier n'est pas perdu.
  useEffect(() => {
    const avant = misEnAvant.current
    new Set([avant.selectionne, avant.survole, idSelectionne, idSurvole]).forEach((id) => {
      const m = id != null && marqueurs.current.get(id)
      if (!m) return
      const survole = id === idSurvole
      const actif = survole || id === idSelectionne
      m.marqueur.setIcon(creerIcone(m.lieu, actif, survole, m.etape))
      m.marqueur.setZIndexOffset(actif ? 1000 : 0)
    })
    misEnAvant.current = { selectionne: idSelectionne, survole: idSurvole }
    desencombrer.current() // un lieu masqué devient visible quand on le survole dans la liste ou qu'on l'ouvre
  }, [idSelectionne, idSurvole])

  // Tracé du circuit (coordonnées fournies par l'API)
  useEffect(() => {
    if (!coucheTrace.current) return
    coucheTrace.current.clearLayers()
    // Comme pour les marqueurs, une étape sans position est sautée (pas de trait vers le golfe de Guinée)
    const points = (trace ?? []).filter(([lat, lon]) => pointValide(lat, lon))
    if (points.length >= 2) {
      L.polyline(points, { className: 'atl-trace', weight: 3, dashArray: '1 8', lineCap: 'round', lineJoin: 'round', interactive: false })
        .addTo(coucheTrace.current)
    }
  }, [trace])

  // Cadrage sur un ensemble de points (ex. les étapes d'un circuit partagé)
  useEffect(() => {
    const c = carte.current
    if (!c || !cadrage?.length) return
    // Les marges, toutes ensemble, laissent toujours au moins 15 % de la carte visible dans chaque sens :
    // sinon Leaflet calcule un zoom infini (ou NaN) et cadre le circuit hors de l'écran (téléphone à l'horizontale).
    const taille = c.getSize()
    const haut = Math.min(64, taille.y * 0.1)
    const droite = Math.min(64, taille.x * 0.1)
    const bas = Math.min(64 + taille.y * partieBasCachee, taille.y * 0.85 - haut)
    const gauche = Math.min(margeGauche + 48, taille.x * 0.85 - droite)
    c.fitBounds(L.latLngBounds(cadrage), {
      paddingTopLeft: [gauche, haut],
      paddingBottomRight: [droite, bas],
      maxZoom: 17,
    })
  }, [cadrage, margeGauche, partieBasCachee])

  const autourDeMoi = () => {
    if (!navigator.geolocation) {
      notifier('Votre navigateur ne permet pas de vous localiser.')
      return
    }
    setLocalisation(true)
    navigator.geolocation.getCurrentPosition(
      ({ coords }) => {
        setLocalisation(false)
        const c = carte.current
        if (!c) return
        const ici = [coords.latitude, coords.longitude]
        if (position.current) c.removeLayer(position.current)
        if (precision.current) c.removeLayer(precision.current)
        // Cercle de précision (rayon en mètres, fourni par le navigateur) : montre que la position est approximative
        if (coords.accuracy > 25) {
          precision.current = L.circle(ici, { radius: coords.accuracy, className: 'atl-precision', weight: 1, interactive: false }).addTo(c)
        }
        // Marqueur HTML (taille fixe à l'écran) : un circleMarker SVG grossirait pendant le flyTo
        position.current = L.marker(ici, {
          icon: L.divIcon({ className: 'atl-position', html: '<span></span>', iconSize: [20, 20] }),
          interactive: false,
          keyboard: false,
          zIndexOffset: -500,
        }).addTo(c)
        c.flyTo(ici, Math.max(c.getZoom(), 15))
      },
      () => {
        setLocalisation(false)
        notifier('Nous n’arrivons pas à vous localiser. Vérifiez que la localisation est autorisée.')
      },
      { enableHighAccuracy: true, timeout: 10000 },
    )
  }

  return (
    <>
      <div ref={conteneur} className={'atl-carte atl-carte--' + fond} />
      <ControlesCarte
        simple={controles === 'zoom'}
        fond={fond}
        surChangerFond={setFond}
        surAutourDeMoi={autourDeMoi}
        localisation={localisation}
        surZoomer={() => carte.current?.zoomIn()}
        surDezoomer={() => carte.current?.zoomOut()}
      />
    </>
  )
}
