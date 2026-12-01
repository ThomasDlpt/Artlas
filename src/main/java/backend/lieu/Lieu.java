package backend.lieu;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import backend.geographie.Adresse;
import jakarta.persistence.*;

@Entity
@Inheritance(strategy = InheritanceType.TABLE_PER_CLASS)
public abstract class Lieu {
    @Id
    private String id;
    private String nom;
    @Column(columnDefinition = "TEXT")
    private String description;
    @Enumerated(EnumType.STRING)// [0..1]
    private TypeLieu type;
    @Column(columnDefinition = "TEXT")
    private String siteWeb; // [0..1]
    @Column(columnDefinition = "TEXT")
    private String photo;
    @ElementCollection(fetch = FetchType.EAGER)// [0..1]
    // sans index sur lieu_id, chaque lecture d'un lieu parcourt toute la table (synchro Basilic : des heures)
    @CollectionTable(name = "lieu_labels", indexes = @Index(name = "idx_lieu_labels_lieu_id", columnList = "lieu_id"))
    @Column(length = 1000)
    private List<String> labels;
    private LocalDate dateMiseAJour;
    @Embedded
    private Adresse adresse;
    // columnDefinition avec valeur par défaut : ddl-auto=update ajoute la colonne à des tables déjà remplies
    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean masque; // masqué par l'administrateur : absent de la carte, des résultats et des circuits partagés
    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean corrige; // corrigé par l'administrateur : la synchro ne l'écrase que si la source change
    private Integer empreinteSource; // empreinte des dernières données reçues de la source (null : lieu importé avant son ajout)
    private String doublonDe; // id du lieu Basilic qui décrit le même monument (DedoublonnageLieux) : ce lieu n'est plus affiché



    public Lieu(){
        this.labels = new ArrayList<>();

    }

    public Lieu(
        String id,
        String nom,
        String description,
        TypeLieu type,
        String siteWeb,
        String photo,
        List<String> labels,
        LocalDate dateMiseAJour,
        Adresse adresse
    ){
        this.id = id;
        this.nom = normaliser(nom);
        this.description = normaliser(description);
        this.type = type;
        this.siteWeb = normaliser(siteWeb);
        this.photo = normaliser(photo);
        this.labels = new ArrayList<>();
        if(labels != null){
            for(String label : labels){
                if(estRenseigne(label) && !this.labels.contains(label)){
                    this.labels.add(label);
                }
            }
        }
        this.dateMiseAJour = dateMiseAJour;
        this.adresse = adresse;
        this.empreinteSource = empreinte();
    }



    public String getId(){
        return id;
    }

    public String getNom(){
        return nom;
    }

    public String getDescription(){
        return description;
    }

    public TypeLieu getType(){
        return type;
    }

    public String getSiteWeb(){
        return siteWeb;
    }

    public String getPhoto(){
        return photo;
    }

    // liste en lecture seule : les labels ne se modifient que via le constructeur ou mettreAJour
    public List<String> getLabels(){
        return Collections.unmodifiableList(labels);
    }

    public LocalDate getDateMiseAJour(){
        return dateMiseAJour;
    }

    public Adresse getAdresse(){
        return adresse;
    }

    public boolean estMasque(){
        return masque;
    }

    public void masquer(boolean masque){
        this.masque = masque;
    }

    public boolean estCorrige(){
        return corrige;
    }

    public String getDoublonDe(){
        return doublonDe;
    }

    // liste en lecture seule : les sources ne s'ajoutent que via ajouterSource


    // distance en km entre les deux lieux (formule de haversine)
    public double distanceVers(Lieu autre){
        if(autre == null || autre.getAdresse()==null || this.adresse == null){
            throw new IllegalArgumentException("un des 2 lieu est vide ");
        }
        //Récupération donnée
        double lat1 = this.adresse.getLatitude();
        double long1 = this.adresse.getLongitude();
        double lat2 = autre.getAdresse().getLatitude();
        double long2 = autre.getAdresse().getLongitude();

        // Constante rayon de la terre
        double R = 6371.0;

        //Ecart et radian
        double dLat = Math.toRadians(lat2-lat1);
        double dLon = Math.toRadians(long2-long1);

        //Formule de haversine
        double a = (Math.sin(dLat/2)*Math.sin(dLat/2)) + Math.cos(Math.toRadians(lat1))*Math.cos(Math.toRadians(lat2))*(Math.sin(dLon/2)*Math.sin(dLon/2));

        double c = 2*Math.atan2(Math.sqrt(a),Math.sqrt(1-a));
        return R*c;
    }


    // remplace les champs par ceux de donnees quand ils sont renseignés
    public void mettreAJour(Lieu donnees){
        if(donnees== null){
            return;
        }
        // les chaînes vides ont déjà été converties en null par le constructeur
        if(donnees.nom != null){this.nom = donnees.nom;}
        if(donnees.description !=null){this.description=donnees.description;}
        if(donnees.type !=null){this.type=donnees.type;}
        if(donnees.siteWeb !=null){this.siteWeb=donnees.siteWeb;}
        if(donnees.photo !=null){this.photo=donnees.photo;}
        if(donnees.adresse !=null){this.adresse=donnees.adresse;}

        for(String label :donnees.getLabels()){
            if(!this.labels.contains(label)){
               this.labels.add(label);
            }
        }

        this.dateMiseAJour =LocalDate.now();

    }

    /**
     * Applique les données de la source lors d'une synchronisation. Un lieu corrigé par l'administrateur
     * garde sa correction tant que la source renvoie les mêmes données ; dès qu'elles changent, la source reprend la main.
     * shortcut: un lieu importé avant l'ajout de l'empreinte (empreinteSource null) perd sa correction à sa prochaine synchro.
     * @return faux si rien n'a été appliqué (correction conservée)
     */
    public boolean appliquerSource(Lieu donnees){
        if(donnees == null){
            return false;
        }
        int empreinte = donnees.empreinte();
        if(corrige && Integer.valueOf(empreinte).equals(empreinteSource)){
            return false;
        }
        mettreAJour(donnees);
        this.corrige = false;
        this.empreinteSource = empreinte;
        return true;
    }

    /** Correction de l'administrateur : remplace les champs (null efface), les labels ne changent pas. */
    public void corriger(String nom, String description, TypeLieu type, String siteWeb, String photo, Adresse adresse){
        if(!estRenseigne(nom)){
            throw new IllegalArgumentException("le nom ne peut pas être vide");
        }
        this.nom = nom.trim();
        this.description = normaliser(description);
        this.type = type;
        this.siteWeb = normaliser(siteWeb);
        this.photo = normaliser(photo);
        this.adresse = adresse;
        this.corrige = true;
        this.dateMiseAJour = LocalDate.now();
    }

    // Stable d'une exécution à l'autre : enum par son nom (son hashCode change à chaque lancement), commune par son code.
    // Appelée seulement sur un lieu neuf (labels en ArrayList) : le hashCode d'une collection Hibernate n'est pas stable
    private int empreinte(){
        Integer adr = adresse == null ? null : Objects.hash(adresse.getRue(), adresse.getCodePostal(),
                adresse.getCommune() == null ? null : adresse.getCommune().getCodeInsee(), adresse.getLatitude(), adresse.getLongitude());
        return Objects.hash(nom, description, type == null ? null : type.name(), siteWeb, photo, labels, adr);
    }

    // vrai si la chaîne n'est ni null, ni vide, ni composée uniquement d'espaces
    private static boolean estRenseigne(String valeur){
        return valeur != null && !valeur.trim().isEmpty();
    }

    // renvoie null si la chaîne est vide ou ne contient que des espaces
    private static String normaliser(String valeur){
        return estRenseigne(valeur) ? valeur : null;
    }
}
