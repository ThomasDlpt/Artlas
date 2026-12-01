package backend.api;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import backend.geographie.Adresse;
import backend.geographie.Commune;
import backend.geographie.Departement;
import backend.geographie.Region;
import backend.lieu.Importance;
import backend.lieu.Lieu;
import backend.lieu.LieuDataTourisme;
import backend.lieu.Source;
import backend.lieu.TypeLieu;

/**
 * Lieu tel que le frontend le reçoit (structure du § 7 de docs/design/README.md).
 * La source n'est pas stockée dans Lieu : elle se déduit de la sous-classe (une table par source).
 */
public record LieuDto(
        String id,
        String nom,
        String description,
        TypeLieu type,
        String siteWeb,
        String photo,
        List<String> labels,
        LocalDate dateMiseAJour,
        AdresseDto adresse,
        List<SourceDto> source,
        int importance, // la carte garde le plus important quand des marqueurs se chevauchent (voir Importance)
        boolean masque) { // seule l'administration voit des lieux masqués

    public record AdresseDto(String rue, String codePostal, double latitude, double longitude, CommuneDto commune) {
        static AdresseDto de(Adresse a) {
            return a == null ? null
                    : new AdresseDto(a.getRue(), a.getCodePostal(), a.getLatitude(), a.getLongitude(), CommuneDto.de(a.getCommune()));
        }
    }

    public record CommuneDto(String codeInsee, String nom, DepartementDto departement) {
        static CommuneDto de(Commune c) {
            return c == null ? null : new CommuneDto(c.getCodeInsee(), c.getNom(), DepartementDto.de(c.getDepartement()));
        }
    }

    public record DepartementDto(String code, String nom, RegionDto region) {
        static DepartementDto de(Departement d) {
            return d == null ? null : new DepartementDto(d.getCode(), d.getNom(), RegionDto.de(d.getRegion()));
        }
    }

    public record RegionDto(String code, String nom) {
        static RegionDto de(Region r) {
            return r == null ? null : new RegionDto(r.getCode(), r.getNom());
        }
    }

    public record SourceDto(Source source, String idExterne, LocalDate dateImport) {
    }

    public static LieuDto de(Lieu lieu) {
        return de(lieu, List.of());
    }

    /**
     * Fiche d'un lieu complétée par ses doublons d'une autre source : leur description et leur site comblent les champs vides
     * (sauf si l'administrateur a corrigé le lieu : il a pu les vider exprès), et chaque source est citée.
     */
    public static LieuDto de(Lieu lieu, List<Lieu> doublons) {
        String description = lieu.getDescription();
        String siteWeb = lieu.getSiteWeb();
        List<SourceDto> sources = new ArrayList<>(List.of(source(lieu)));
        for (Lieu d : doublons) {
            if (!lieu.estCorrige()) {
                if (description == null) description = d.getDescription();
                if (siteWeb == null) siteWeb = d.getSiteWeb();
            }
            sources.add(source(d));
        }
        return new LieuDto(
                lieu.getId(),
                lieu.getNom(),
                description,
                lieu.getType(),
                siteWeb,
                lieu.getPhoto(),
                List.copyOf(lieu.getLabels()),
                lieu.getDateMiseAJour(),
                AdresseDto.de(lieu.getAdresse()),
                List.copyOf(sources),
                Importance.de(lieu),
                lieu.estMasque());
    }

    private static SourceDto source(Lieu lieu) {
        Source source = lieu instanceof LieuDataTourisme ? Source.DATATOURISME : Source.BASILIC;
        return new SourceDto(source, lieu.getId(), lieu.getDateMiseAJour());
    }
}
