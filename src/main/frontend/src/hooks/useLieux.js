import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import * as LieuApi from '../services/LieuApi.js'
import { estValide } from '../data/FiltreRecherche.js'
import useDepartements from './useDepartements.js'
import useValeurDifferee from './useValeurDifferee.js'

export const FILTRE_VIDE = { texte: '', types: [], codeDepartement: '', label: '' }

// En dessous de ce zoom, la zone est trop large pour charger tous ses lieux (au zoom 10, ~2 000 lieux et 0,9 Mo) :
// on ne charge que les plus importants (LieuApi.selectionnerDansZone)
export const ZOOM_MIN = 12

// Pause de frappe avant d'envoyer la recherche texte (sinon une requête par lettre)
const DELAI_FRAPPE_MS = 300

// Une seule source de vérité : les marqueurs de la carte = la liste de résultats.
export default function useLieux() {
  const [filtre, setFiltre] = useState(FILTRE_VIDE)
  const [bbox, setBbox] = useState(null)
  const [zoom, setZoom] = useState(null)
  const tropLarge = zoom !== null && zoom < ZOOM_MIN
  const [resultats, setResultats] = useState([])
  const [chargement, setChargement] = useState(false)
  const [erreur, setErreur] = useState(null)
  const derniereRequete = useRef(0)
  const [essai, setEssai] = useState(0) // incrémenté par reessayer() pour relancer la requête
  const { departements } = useDepartements()
  const filtreValide = estValide(filtre, departements)

  // Filtre réellement envoyé : le texte attend la fin de la frappe, mais un effacement s'applique tout de suite
  const texte = useValeurDifferee(filtre.texte.trim(), DELAI_FRAPPE_MS)
  const { types, codeDepartement, label } = filtre
  const filtreRequete = useMemo(() => ({ texte, types, codeDepartement, label }), [texte, types, codeDepartement, label])
  // Un filtre restreint déjà les lieux : la carte ne les écarte plus pour leur importance (seulement s'ils se chevauchent)
  const filtreActif = Boolean(texte || types.length || codeDepartement || label)

  useEffect(() => {
    if (!bbox) return
    if (!filtreValide) {
      // Filtre invalide : il est signalé dans le panneau Filtres, sans appeler le serveur
      derniereRequete.current++
      setResultats([])
      setChargement(false)
      setErreur(null)
      return
    }
    const numero = ++derniereRequete.current
    setChargement(true)
    setErreur(null)
    // Dézoomé, la zone contient trop de lieux : le serveur ne renvoie que les plus importants (un par petite case)
    const requete = tropLarge
      ? LieuApi.selectionnerDansZone(bbox, zoom, filtreRequete)
      : LieuApi.rechercherDansZone(bbox, filtreRequete)
    requete
      .then((lieux) => numero === derniereRequete.current && setResultats(lieux))
      .catch((e) => numero === derniereRequete.current && setErreur(e))
      .finally(() => numero === derniereRequete.current && setChargement(false))
    // zoom ne compte qu'en vue dézoomée, où bbox change aussi à chaque zoom
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [bbox, tropLarge, filtreRequete, filtreValide, essai])

  const modifierFiltre = useCallback((champ, valeur) => setFiltre((f) => ({ ...f, [champ]: valeur })), [])
  const reinitialiser = useCallback(() => setFiltre(FILTRE_VIDE), [])
  const surDeplacementCarte = useCallback((b, z) => {
    setBbox(b)
    setZoom(z)
  }, [])
  const reessayer = useCallback(() => setEssai((n) => n + 1), [])

  return { filtre, filtreValide, filtreActif, departements, resultats, chargement, erreur, tropLarge, modifierFiltre, reinitialiser, surDeplacementCarte, reessayer }
}
