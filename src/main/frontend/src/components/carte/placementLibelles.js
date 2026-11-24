/**
 * Placement des noms de la carte (régions, départements, communes), comme Google Maps :
 * du plus important au moins important, chaque nom essaie quelques positions autour de son point
 * et prend la première qui ne chevauche ni un marqueur ni un nom déjà placé ; sinon il n'est pas affiché.
 *
 * Les tailles ci-dessous doivent rester celles de carte.css (.atl-libelle--…) : elles servent à mesurer le texte.
 */

export const STYLES = {
  region: { taille: 15, graisse: 600, majuscules: true, espacement: 0.16, classe: 'atl-libelle--region' },
  departement: { taille: 12, graisse: 600, majuscules: true, espacement: 0.12, classe: 'atl-libelle--departement' },
  grande: { taille: 17, graisse: 700, majuscules: false, espacement: 0, classe: 'atl-libelle--grande' },
  moyenne: { taille: 14, graisse: 600, majuscules: false, espacement: 0, classe: 'atl-libelle--moyenne' },
  commune: { taille: 13, graisse: 600, majuscules: false, espacement: 0, classe: 'atl-libelle--commune' },
}

// Poids = nombre de lieux culturels de la commune (Paris ~3 700, Rennes 210, Vannes 83, Bruz 10)
const POIDS_GRANDE_VILLE = 150
const POIDS_VILLE_MOYENNE = 40

const MARGE_PX = 3 // espace minimal entre deux noms
const DEMI_MARQUEUR_PX = 18 // un marqueur fait 32 px (40 px s'il est actif)
// Écart entre un point et le bord d'un nom placé à côté : de quoi passer à côté d'un marqueur posé sur ce point
// (les villes ont souvent un musée en leur centre)
const DECALAGE_PX = DEMI_MARQUEUR_PX + MARGE_PX + 2

export function style(libelle) {
  if (libelle.type === 'REGION') return STYLES.region
  if (libelle.type === 'DEPARTEMENT') return STYLES.departement
  if (libelle.poids >= POIDS_GRANDE_VILLE) return STYLES.grande
  if (libelle.poids >= POIDS_VILLE_MOYENNE) return STYLES.moyenne
  return STYLES.commune
}

// Grandes villes d'abord (Paris passe avant « Île-de-France »), puis régions, départements et autres communes
function rang(libelle) {
  if (libelle.type === 'COMMUNE' && libelle.poids >= POIDS_GRANDE_VILLE) return 0
  if (libelle.type === 'REGION') return 1
  if (libelle.type === 'DEPARTEMENT') return 2
  return 3
}

let contexte = null
let famille = null
/** Largeur et hauteur (px) du nom tel que carte.css l'affiche. */
export function mesurer(texte, s) {
  if (!contexte) {
    contexte = document.createElement('canvas').getContext('2d')
    famille = getComputedStyle(document.documentElement).getPropertyValue('--font-sans').trim() || 'sans-serif'
  }
  const t = s.majuscules ? texte.toLocaleUpperCase('fr-FR') : texte
  contexte.font = `${s.graisse} ${s.taille}px ${famille}`
  const largeur = contexte.measureText(t).width + s.espacement * s.taille * t.length
  return { largeur: Math.ceil(largeur) + 4, hauteur: Math.ceil(s.taille * 1.3) }
}

// Décalages possibles du centre du nom par rapport à son point
function positions(libelle, l, h) {
  const centre = [0, 0]
  const dessous = [0, h / 2 + DECALAGE_PX]
  const dessus = [0, -(h / 2 + DECALAGE_PX)]
  // régions et départements : centrés, ou juste au-dessus / au-dessous si un marqueur est au milieu
  if (libelle.type !== 'COMMUNE') return [centre, dessous, dessus]
  return [centre, dessous, dessus, [l / 2 + DECALAGE_PX, 0], [-(l / 2 + DECALAGE_PX), 0]]
}

const chevauchent = (a, b) => a.x1 < b.x2 && a.x2 > b.x1 && a.y1 < b.y2 && a.y2 > b.y1

/**
 * @param libelles [{ type, nom, latitude, longitude, poids }]
 * @param projeter (libelle) => { x, y } en pixels
 * @param marqueurs [{ x, y }] centres des marqueurs affichés (ils restent prioritaires)
 * @returns [{ libelle, dx, dy, largeur, hauteur, classe }] : décalage du centre du nom par rapport à son point
 */
export function placerLibelles(libelles, projeter, marqueurs) {
  const occupe = marqueurs.map(({ x, y }) => ({
    x1: x - DEMI_MARQUEUR_PX, x2: x + DEMI_MARQUEUR_PX, y1: y - DEMI_MARQUEUR_PX, y2: y + DEMI_MARQUEUR_PX,
  }))
  const tries = [...libelles].sort((a, b) => rang(a) - rang(b) || b.poids - a.poids || a.nom.localeCompare(b.nom))
  const places = []
  for (const libelle of tries) {
    const s = style(libelle)
    const { largeur, hauteur } = mesurer(libelle.nom, s)
    const p = projeter(libelle)
    for (const [dx, dy] of positions(libelle, largeur, hauteur)) {
      const boite = {
        x1: p.x + dx - largeur / 2 - MARGE_PX, x2: p.x + dx + largeur / 2 + MARGE_PX,
        y1: p.y + dy - hauteur / 2 - MARGE_PX, y2: p.y + dy + hauteur / 2 + MARGE_PX,
      }
      if (!occupe.some((o) => chevauchent(o, boite))) {
        occupe.push(boite)
        places.push({ libelle, dx: Math.round(dx), dy: Math.round(dy), largeur, hauteur, classe: s.classe })
        break
      }
    }
  }
  return places
}
