package backend.geographie;

/**
 * Nom affiché sur la carte (région, département ou commune), comme les noms de lieux de Google Maps.
 * poids : nombre de lieux culturels rattachés ; sert à choisir quels noms montrer quand ils se chevauchent.
 */
public record Libelle(TypeLibelle type, String nom, double latitude, double longitude, long poids) {

    public enum TypeLibelle {
        REGION, DEPARTEMENT, COMMUNE
    }
}
