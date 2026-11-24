package backend.synchronisation;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.DependsOn;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;

/**
 * Élargit la colonne des messages d'erreur du journal de synchronisation dans une base déjà créée.
 * ddl-auto=update ajoute les colonnes manquantes mais ne change jamais la longueur d'une colonne existante :
 * sans ceci, la colonne reste en varchar(255) malgré @Column(length = LONGUEUR_ERREUR) et un message plus long
 * empêche d'enregistrer le journal.
 * S'exécute après la mise à jour du schéma par Hibernate et avant la première synchronisation (planifiée au démarrage
 * du contexte, une fois tous les beans initialisés).
 */
@Component
@DependsOn("entityManagerFactory")
class SchemaJournalSynchro {
    static final int LONGUEUR_ERREUR = 1000;
    private static final Logger LOG = LoggerFactory.getLogger(SchemaJournalSynchro.class);

    private final JdbcTemplate jdbc;

    SchemaJournalSynchro(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @PostConstruct
    void elargirColonneErreurs() {
        try {
            // information_schema : PostgreSQL range les noms en minuscules, H2 en majuscules
            List<Long> longueurs = jdbc.queryForList(
                    "select character_maximum_length from information_schema.columns"
                            + " where lower(table_name) = 'journal_synchro_erreurs' and lower(column_name) = 'erreurs'",
                    Long.class);
            if (longueurs.isEmpty() || longueurs.get(0) == null || longueurs.get(0) >= LONGUEUR_ERREUR) {
                return; // table absente, colonne sans limite (text) ou déjà assez large
            }
            // syntaxe comprise par PostgreSQL et par H2
            jdbc.execute("alter table journal_synchro_erreurs alter column erreurs set data type varchar(" + LONGUEUR_ERREUR + ")");
            LOG.info("journal_synchro_erreurs.erreurs élargie de {} à {} caractères", longueurs.get(0), LONGUEUR_ERREUR);
        } catch (DataAccessException e) {
            LOG.warn("Impossible d'élargir journal_synchro_erreurs.erreurs : un message d'erreur de plus de 255 caractères"
                    + " empêchera d'enregistrer le journal de synchronisation", e);
        }
    }
}
