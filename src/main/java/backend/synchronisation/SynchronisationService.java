package backend.synchronisation;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import backend.accesdonnees.LieuRepository;
import backend.lieu.Lieu;
import backend.lieu.Source;
import backend.accesdonnees.JournalSynchroRepository;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;


@Service
@EnableScheduling
public class SynchronisationService {
    private final Importeur importeurDataTourisme;
    private final Importeur importeurBasilic;
    private JournalSynchroRepository repo;
    private final LieuRepository lieuRepo;
    private final DedoublonnageLieux dedoublonnage; // null : pas de dédoublonnage (tests)
    private final EnrichissementWikidata wikidata; // null : pas d'enrichissement (tests)

    public SynchronisationService(ImporteurDataTourisme importeurDataTourisme, ImporteurBasilic importeurBasilic, JournalSynchroRepository repo, LieuRepository lieuRepo, DedoublonnageLieux dedoublonnage, EnrichissementWikidata wikidata) {
        this.importeurDataTourisme = importeurDataTourisme;
        this.importeurBasilic = importeurBasilic;
        this.repo = repo;
        this.lieuRepo = lieuRepo;
        this.dedoublonnage = dedoublonnage;
        this.wikidata = wikidata;
    }

    @Scheduled(fixedRate = 86_400_000)
    public List<JournalSynchro> synchroniser(){
        return synchroniser(false);
    }

    /**
     * forcer : synchronisation manuelle de l'administrateur, même si la dernière réussie a moins d'un mois.
     * synchronized : la synchro planifiée et une synchro manuelle ne tournent jamais en même temps (doublons).
     */
    public synchronized List<JournalSynchro> synchroniser(boolean forcer){
        List<JournalSynchro> res = new ArrayList<>();
        try {
            JournalSynchro jDataTourisme = synchroniserSource(importeurDataTourisme, forcer);
            if (jDataTourisme != null) {
                res.add(jDataTourisme);
            }
        } catch (Exception e) {
            System.out.println(e.getMessage());
        }
        try {


            JournalSynchro jBasilic = synchroniserSource(importeurBasilic, forcer);
            if (jBasilic != null) {
                res.add(jBasilic);
            }
        }catch (Exception e){
            e.printStackTrace();
        }
        // Après les imports (sous le même verrou) : un lieu tout juste importé ou renommé doit être pris en compte
        try {
            if (dedoublonnage != null && (!res.isEmpty() || dedoublonnage.jamaisFait())) {
                System.out.println("Dédoublonnage : " + dedoublonnage.dedoublonner() + " lieux DataTourisme reliés à un lieu Basilic");
            }
        } catch (Exception e) {
            System.out.println("Dédoublonnage impossible :");
            e.printStackTrace();
        }
        // Après les imports, sous le même verrou : un import Basilic en cours écraserait sinon les photos ajoutées
        try {
            if (wikidata != null && (!res.isEmpty() || wikidata.jamaisFait())) {
                System.out.println("Wikidata : " + wikidata.enrichir() + " lieux complétés (site web ou photo)");
            }
        } catch (Exception e) {
            // le prochain passage réessaiera : sans photo, jamaisFait() reste vrai
            System.out.println("Enrichissement Wikidata impossible :");
            e.printStackTrace();
        }
        return res;
    }

    
    public JournalSynchro synchroniserSource(Importeur importeur) {
        return synchroniserSource(importeur, false);
    }

    public JournalSynchro synchroniserSource(Importeur importeur, boolean forcer) {
        Source source = importeur.getSource();
        JournalSynchro dernier = repo.trouverDernier(source);
        LocalDateTime now = LocalDateTime.now();

        // On bloque seulement si une synchro réussie (non ECHEC) a moins d'1 mois
        if (!forcer && dernier != null && dernier.getStatut() != StatutSynchro.ECHEC
                && now.isBefore(dernier.getDateSynchro().plusMonths(1))) {
            return null;
        }

        int nbAjouts = 0;
        int nbMisesAJour = 0;
        ResultatImport resImport = importeur.importer();
        if (resImport == null) {
            // Importeur sans résultat : on journalise un échec plutôt que de planter la synchro
            resImport = new ResultatImport(source, 0, List.of("L'importeur n'a renvoyé aucun résultat"), List.of());
        }
        List<String> erreurs = new ArrayList<>(resImport.getErrors());
        for(Lieu l : resImport.getLieux()){
            try {
                Lieu existant = trouverExistant(lieuRepo, l);
                if (existant != null) {
                    if (fusionner(existant, l)) {
                        nbMisesAJour++;
                    }
                }
                else if(lieuRepo.enregistrerLieu(l)){
                        nbAjouts++;
                }
            }    
            catch (Exception e) {
                String msg = e.getMessage();
                if (msg != null && msg.length() > 200) msg = msg.substring(0, 200);
                erreurs.add(l.getId() + " : " + msg);
            }
        }
        int nbLignesLues = resImport.getNbLignesLues();
        int nbRejets = erreurs.size();


        StatutSynchro statut;
        if (nbRejets == 0) {
            statut = StatutSynchro.SUCCES;
        } else if (nbAjouts != 0 || nbMisesAJour != 0) {
            statut = StatutSynchro.PARTIEL;
        } else {
            statut = StatutSynchro.ECHEC;
        }

        JournalSynchro res = new JournalSynchro(
                "SYNC_" + source + ": " + now.toString(), source, now, nbAjouts, nbMisesAJour, nbRejets, nbLignesLues, statut, erreurs
        );
        repo.enregistrer(res);
        return res;
    
    }

    // faux si le lieu garde la correction de l'administrateur (source inchangée)
    private boolean fusionner(Lieu existant, Lieu nouveau){
        if (existant.appliquerSource(nouveau)) {
            lieuRepo.save(existant);
            return true;
        }
        return false;
    }


    private Lieu trouverExistant(LieuRepository repoSource, Lieu l){
        if (l.getId() == null) {
            return null;
        }   
        return repoSource.trouverParId(l.getId());
    }
}
