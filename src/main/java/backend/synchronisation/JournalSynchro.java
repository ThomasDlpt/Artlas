package backend.synchronisation;

import java.time.LocalDateTime;
import java.util.List;

import backend.lieu.Source;
import jakarta.persistence.*;

@Entity
public class JournalSynchro {
    @Id
    private String id;
    @Enumerated(EnumType.STRING)
    private Source source;
    private LocalDateTime dateSynchro;
    private int nbAjouts;
    @Column(nullable = false, columnDefinition = "integer default 0") // colonne ajoutée à une table déjà remplie
    private int nbMisesAJour;
    private int nbRejets;
    private int nbLignesLues;
    @Enumerated(EnumType.STRING)
    private StatutSynchro statut;
    @ElementCollection(fetch = FetchType.EAGER)
    @Column(length = SchemaJournalSynchro.LONGUEUR_ERREUR) // base existante : élargie au démarrage par SchemaJournalSynchro
    private List<String> erreurs;

    public JournalSynchro() {
    }

    public JournalSynchro(
        String id,
        Source source,
        LocalDateTime dateSynchro,
        int nbAjouts,
        int nbMisesAJour,
        int nbRejets,
        int nbLignesLues,
        StatutSynchro statut,
        List<String> erreurs
    ){
        this.id = id;
        this.source = source;
        this.dateSynchro = dateSynchro;
        this.nbAjouts = nbAjouts;
        this.nbMisesAJour = nbMisesAJour;
        this.nbRejets = nbRejets;
        this.nbLignesLues = nbLignesLues;
        this.statut = statut;
        this.erreurs = erreurs;
    }

    public String getId(){
        return id;
    }

    public Source getSource(){
        return source;
    }

    public LocalDateTime getDateSynchro(){
        return dateSynchro;
    }

    public int getNbAjouts(){
        return nbAjouts;
    }

    public int getNbMisesAJour(){
        return nbMisesAJour;
    }

    public int getNbRejets(){
        return nbRejets;
    }

    public int getNbLignesLues(){
        return nbLignesLues;
    }

    public StatutSynchro getStatut(){
        return statut;
    }

    public List<String> getErreurs(){
        return erreurs;
    }
}
