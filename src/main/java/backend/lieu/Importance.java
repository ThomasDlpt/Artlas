package backend.lieu;

import java.util.EnumMap;
import java.util.Map;

/**
 * Importance d'un lieu pour la carte : quand des marqueurs se chevauchent, le plus important reste affiché
 * (comme les points d'intérêt de Google Maps). Plus le score est haut, plus le lieu apparaît tôt en dézoomant.
 *
 * Le même score existe en Java (de) et en SQL (sql) : les deux sont construits à partir des mêmes poids ci-dessous.
 */
public final class Importance {
    private static final Map<TypeLieu, Integer> POIDS_TYPE = new EnumMap<>(Map.of(
            TypeLieu.MUSEE, 50,
            TypeLieu.THEATRE, 45,
            TypeLieu.LIEU_EXPOSITION, 40,
            TypeLieu.CINEMA, 35,
            TypeLieu.MONUMENT, 25,
            TypeLieu.BIBLIOTHEQUE, 15,
            TypeLieu.AUTRE, 10));
    private static final int POIDS_TYPE_INCONNU = 10;

    /** Seul label vraiment discriminant (les autres sont soit omniprésents, comme « Monument historique », soit des types techniques). */
    static final String LABEL_REMARQUABLE = "Musée de France";
    static final int BONUS_LABEL = 20;
    static final int BONUS_DESCRIPTION = 10;
    static final int BONUS_SITE_WEB = 5;
    static final int BONUS_PHOTO = 5;

    private Importance() {
    }

    public static int de(Lieu lieu) {
        int score = lieu.getType() == null ? POIDS_TYPE_INCONNU : POIDS_TYPE.getOrDefault(lieu.getType(), POIDS_TYPE_INCONNU);
        if (lieu.getLabels().contains(LABEL_REMARQUABLE)) score += BONUS_LABEL;
        if (lieu.getDescription() != null) score += BONUS_DESCRIPTION;
        if (lieu.getSiteWeb() != null) score += BONUS_SITE_WEB;
        if (lieu.getPhoto() != null) score += BONUS_PHOTO;
        return score;
    }

    /** Même score en SQL, pour une ligne de lieu d'alias {@code alias} (colonnes type, id, description, site_web, photo). */
    public static String sql(String alias) {
        StringBuilder type = new StringBuilder("case ").append(alias).append(".type");
        POIDS_TYPE.forEach((t, poids) -> type.append(" when '").append(t.name()).append("' then ").append(poids));
        type.append(" else ").append(POIDS_TYPE_INCONNU).append(" end");
        return "(" + type
                + " + case when exists (select 1 from lieu_labels ll where ll.lieu_id = " + alias + ".id and ll.labels = '"
                + LABEL_REMARQUABLE.replace("'", "''") + "') then " + BONUS_LABEL + " else 0 end"
                + " + case when " + alias + ".description is not null then " + BONUS_DESCRIPTION + " else 0 end"
                + " + case when " + alias + ".site_web is not null then " + BONUS_SITE_WEB + " else 0 end"
                + " + case when " + alias + ".photo is not null then " + BONUS_PHOTO + " else 0 end)";
    }
}
