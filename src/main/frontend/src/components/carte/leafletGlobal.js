// Leaflet exposé aussi dans la variable globale `L`, pour les extensions Leaflet qui la cherchent.
// (Il servait à leaflet.markercluster, retiré : la carte désencombre elle-même ses marqueurs.)
import L from 'leaflet'

window.L = L
export default L
