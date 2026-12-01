package backend.consultation;

import backend.accesdonnees.LieuRepository;
import backend.recherche.Bbox;
import backend.recherche.FiltreRecherche;
import backend.lieu.Lieu;

import java.util.List;

import org.springframework.stereotype.Service;

@Service
public class LieuService  {
    private final LieuRepository repo;

    public LieuService(LieuRepository repo){
        if(repo ==null){
            throw new IllegalArgumentException("repository null");
        }
        this.repo = repo;
    }

    public Lieu selectionner (String idLieu){
        if( idLieu == null || idLieu.isEmpty() ){
            throw new IllegalArgumentException("id est null ou vide");
        }
        return  repo.trouverParId(idLieu);


    }

    /** Lieux d'une autre source qui décrivent le même endroit que ce lieu (vide si aucun). */
    public List<Lieu> doublons(String idLieu){
        List<Lieu> res = repo.findByDoublonDe(idLieu);
        return res == null ? List.of() : res;
    }

    public List<Lieu>  rechercherDansZone(Bbox zone, FiltreRecherche filtre){
        if(zone == null){
            throw new IllegalArgumentException("zone null");
        }
        return repo.trouverDansZone(zone,filtre);


    }
}
