import { useEffect, useRef, useState } from 'react'
import * as LibelleApi from '../services/LibelleApi.js'

/**
 * Noms à afficher sur la carte pour la vue courante ({ bbox, zoom }).
 * Seule la réponse à la dernière vue compte ; en cas d'erreur la carte reste simplement sans noms.
 */
export default function useLibelles(vue) {
  const [libelles, setLibelles] = useState([])
  const derniere = useRef(0)

  useEffect(() => {
    if (!vue) return
    const numero = ++derniere.current
    LibelleApi.lister(vue.bbox, vue.zoom)
      .then((l) => numero === derniere.current && setLibelles(l))
      .catch(() => numero === derniere.current && setLibelles([]))
  }, [vue])

  return libelles
}
