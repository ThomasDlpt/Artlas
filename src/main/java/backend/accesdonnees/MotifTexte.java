package backend.accesdonnees;

/**
 * Recherche « le nom contient ce texte, sans tenir compte de la casse » en SQL.
 * lower() et ilike de PostgreSQL ne changent la casse que des lettres ASCII quand la base est créée avec
 * LC_CTYPE=C (courant sous Docker ou en CI) : « église » ne trouverait plus « Église ». La casse est donc
 * traitée ici, en Java, indépendamment de la configuration de la base.
 */
public final class MotifTexte {

    private MotifTexte() {
    }

    /**
     * Expression régulière PostgreSQL (opérateur ~) : chaque lettre devient la classe [minuscule MAJUSCULE],
     * les autres caractères sont pris littéralement (% et _ compris, contrairement à like).
     */
    public static String regexContient(String texte) {
        StringBuilder regex = new StringBuilder();
        texte.codePoints().forEach(c -> {
            int min = Character.toLowerCase(c);
            int maj = Character.toUpperCase(c);
            if (min != maj) {
                regex.append('[').appendCodePoint(min).appendCodePoint(maj).append(']');
            } else if (Character.isLetterOrDigit(c) || Character.isWhitespace(c)) {
                regex.appendCodePoint(c);
            } else {
                regex.append('\\').appendCodePoint(c); // \ suivi d'un caractère non alphanumérique : ce caractère tel quel
            }
        });
        return regex.toString();
    }
}
