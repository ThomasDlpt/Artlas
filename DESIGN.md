# Document d'Architecture Logicielle - Artlas

Ce document décrit l'architecture logicielle du projet **Artlas**, incluant ses modèles statiques (organisation en packages, classes principales, responsabilités et instances) ainsi que ses modèles dynamiques (cas d'utilisation, cas nominaux et scénario exceptionnels).

---

## 1. Vue d'ensemble de l'architecture

L'application repose sur une architecture multicouche modulaire :
* **Couche Présentation (Interface web)** : Application React (Leaflet, fonds OpenStreetMap et satellite) permettant la recherche, le filtrage, la consultation de fiches descriptives et la création de circuits, ainsi qu'une interface d'administration (`/admin`).
* **Couche API REST** : Contrôleurs Spring (`LieuController`, `CircuitController`, `DepartementController`, `LibelleController`, `AdminController`) qui exposent les services en JSON sous `/api`.
* **Couche Métier (Services)** : Orchestration de la logique applicative via `LieuService` et `SelectionLieuxService` (consultation et recherche), `CircuitService` (circuits), `AdministrationLieuxService` (correction et masquage) et `SynchronisationService` (importation des données ouvertes, dédoublonnage entre sources, enrichissement par Wikidata).
* **Couche Domaine (Modèle)** : Représentation des entités métier (`Lieu`, `Circuit`, `EtapeCircuit`, `Adresse`, `Commune`, `Departement`, `Region`, `JournalSynchro`).
* **Couche Accès aux données (Repositories)** : Persistance dans PostgreSQL (`LieuRepository`, `SelectionLieuxRepository`, `CircuitRepository`, `CommuneRepository`, `DepartementRepository`, `JournalSynchroRepository`, `LibelleRepository`).

---

## 2. Spécification des cas d'utilisation

### 2.1 Périmètre de la V1
Dans la première version, trois acteurs interagissent avec le système :
* **Utilisateur** : peut visualiser la carte (zoomer/dézoomer), consulter la fiche descriptive d'un lieu, rechercher un lieu (avec possibilité de filtrer les résultats), et créer un circuit (ajouter une étape, modifier/réordonner les étapes, sauvegarder le circuit).
* **Administrateur** : peut gérer les sources de données, corriger ou masquer un lieu, et lancer une synchronisation manuelle.
* **API (Sources externes)** : fournit les fichiers de données et intervient lors de la synchronisation mensuelle automatisée.

![Diagramme de cas d'utilisation V1](docs/diagramme_cas_Util_V1.png)

### 2.2 Évolutions prévues en V2
La version V2 étend les fonctionnalités avec :
* La gestion de compte (`Créer un compte`, `Supprimer son compte`) pour l'**Utilisateur**.
* L'intégration d'un acteur secondaire **Chatbot** permettant à l'utilisateur de dialoguer avec un assistant pour obtenir des suggestions de lieux et des propositions de circuits.

![Diagramme de cas d'utilisation V2](docs/diagramme_cas_Util_V2.png)

---

## 3. Modèles statiques

### 3.1 Organisation des packages et responsabilités des classes

Le modèle statique est structuré en **9 packages** fonctionnels. Pour rester lisible, il est présenté en trois diagrammes : le modèle du domaine, la synchronisation des sources, puis l'API REST, les services et l'accès aux données. Leurs sources PlantUML sont dans `docs/plantuml/`.

![Diagramme de classes : modèle du domaine](docs/diagramme_classes.png)

![Diagramme de classes : synchronisation des sources](docs/diagramme_classes_synchronisation.png)

![Diagramme de classes : API REST, services et accès aux données](docs/diagramme_classes_services.png)

#### Package `lieu`
* **`Lieu`** (abstraite) : Entité centrale représentant un point d'intérêt culturel (`id`, `nom`, `description`, `type`, `siteWeb`, `photo`, `labels`, `dateMiseAJour`, `adresse`). Elle calcule sa distance vers un autre lieu (`distanceVers`), applique les données reçues de sa source lors d'une synchronisation (`appliquerSource`, `mettreAJour`) et accepte les corrections (`corriger`) et le masquage (`masquer`) de l'administrateur. Elle mémorise aussi si elle a été corrigée (`corrige`), l'empreinte des dernières données de la source (`empreinteSource`) et, pour un doublon, l'identifiant du lieu qu'elle double (`doublonDe`).
* **`LieuBasilic`**, **`LieuDataTourisme`** : Une sous-classe (et une table) par source. La source d'un lieu se déduit de sa sous-classe et son identifiant est celui de la source (code Mérimée ou Muséofile pour Basilic, URI pour DataTourisme).
* **`TypeLieu` (Enum)** : Typologie de l'établissement (`MUSEE`, `MONUMENT`, `LIEU_EXPOSITION`, `THEATRE`, `CINEMA`, `BIBLIOTHEQUE`, `AUTRE`).
* **`Source` (Enum)** : Origine de la donnée ouverte (`BASILIC`, `DATATOURISME`).
* **`Importance`** : Score d'un lieu (type, label « Musée de France », présence d'une description, d'un site et d'une photo) qui décide quels lieux afficher quand la carte est dézoomée ou que des marqueurs se chevauchent (`de`, et `sql` pour le même calcul en base).

#### Package `geographie`
* **`Adresse`** : Coordonnées postales et géographiques d'un lieu (`rue`, `codePostal`, `latitude`, `longitude`) rattachées à une commune.
* **`Commune`**, **`Departement`**, **`Region`** : Hiérarchie administrative française (identifiée par `codeInsee` ou `code` et `nom`) permettant le rattachement territorial des lieux et des circuits.
* **`Libelle`**, **`TypeLibelle` (Enum)** : Nom de région, de département ou de ville à afficher sur la carte, avec sa position et son poids.

#### Package `circuits`
* **`Circuit`** : Représente un itinéraire culturel composé d'au moins deux étapes (`id`, `nom`, `description`, `codePartage`, `distanceKm`, `dureeMinutes`, `communeDepart`). Il expose les opérations d'ajout (`ajouterEtape`), de suppression (`retirerEtape`), de réorganisation (`reordonner`) et de mise à jour des métriques (`recalculer`), vérifie sa validité (`estValide`) et retire les lieux masqués à l'affichage d'un circuit partagé (`retirerLieuxMasques`).
* **`EtapeCircuit`** : Maillon d'un circuit associant un `Lieu` à un ordre de passage (`numOrdre`) et une durée de visite estimée (`dureeVisiteMin`).
* **`CircuitService`** : Calcule un circuit sans l'enregistrer (`calculer`), l'enregistre avec un code de partage (`sauvegarder`) et retrouve un circuit partagé (`chargerParCode`). Un lieu inconnu ou masqué est refusé.

#### Package `consultation`
* **`LieuService`** : Sélection d'une fiche détaillée (`selectionner`), recherche dans la zone visible de la carte (`rechercherDansZone`) et lieux d'une autre source qui doublent un lieu (`doublons`).
* **`SelectionLieuxService`** : Carte dézoomée : ne renvoie que le lieu le plus important de chaque petite case de la zone (`selectionnerDansZone`).
* **`DepartementService`** (`lister`) et **`LibelleService`** (`selectionner` : noms à afficher selon la zone et le zoom).

#### Package `recherche`
* **`FiltreRecherche`** : Objet regroupant les critères de filtrage saisis par l'utilisateur (`types`, `codeDepartement`, `label`, `texte`). Sa validation (département existant) est faite par l'interface web avant tout appel au serveur.
* **`Bbox`** (*Bounding Box*) : Cadre géographique rectangulaire (`latMin`, `latMax`, `lonMin`, `lonMax`) permettant de vérifier si un point est inclus dans la zone visible de la carte (`contient`).

#### Package `synchronisation`
* **`SynchronisationService`** : Orchestre l'importation des données depuis les différentes sources (`synchroniser`, `synchroniserSource`) : chaque jour, une source est réimportée si sa dernière synchronisation réussie a plus d'un mois (l'administrateur peut la forcer). Un lieu déjà connu reçoit les données de la source (`Lieu.appliquerSource`) ; une correction de l'administrateur est conservée tant que la source renvoie les mêmes données. Après les imports, il lance le dédoublonnage puis l'enrichissement.
* **`Importeur` (Interface)**, **`ImporteurBasilic`**, **`ImporteurDataTourisme`** : Implémentent le patron *Strategy* pour extraire et convertir les flux bruts (API data.gouv.fr et DataTourisme) en objets métier standardisés.
* **`DedoublonnageLieux`** : Relie un lieu DataTourisme au monument Basilic qui décrit le même endroit (`dedoublonner`) : même commune et noms proches. La distance n'est pas utilisée, car les coordonnées des deux sources diffèrent souvent de plusieurs centaines de mètres. Le doublon n'est plus affiché ; la fiche Basilic reprend sa description et son site et cite les deux sources.
* **`EnrichissementWikidata`** : Complète le site web et la photo (Wikimedia Commons) des lieux Basilic qui n'en ont pas, en retrouvant leur code Mérimée ou Muséofile dans Wikidata (`enrichir`). Il ne remplace jamais une valeur existante ni une correction de l'administrateur.
* **`ResultatImport`**, **`JournalSynchro`**, **`StatutSynchro` (Enum)** : Assurent la traçabilité des opérations d'importation (nombre d'ajouts, mises à jour, rejets, lignes lues, liste d'erreurs et statut final `SUCCES`, `PARTIEL` ou `ECHEC`).

#### Package `administration`
* **`SessionsAdmin`** : Connexion par mot de passe unique (`connecter`, `verifier`, `deconnecter`) : jetons aléatoires gardés en mémoire, expirés après 30 minutes sans requête ; après 5 échecs en une minute, les tentatives sont refusées pendant une minute.
* **`AdministrationLieuxService`** : Recherche d'un lieu par nom, masqués compris (`rechercher`), correction (`corriger`) et masquage (`changerVisibilite`). Le serveur revérifie les champs saisis (nom obligatoire, liens `http(s)` uniquement, code postal, commune du même département).

#### Package `accesdonnees`
* **`LieuRepository`** : Recherche par identifiant (`trouverParId`), par zone (`trouverDansZone`, sans les lieux masqués ni les doublons), des doublons d'un lieu (`findByDoublonDe`) et par nom pour l'administration (`idsParNom`).
* **`SelectionLieuxRepository`** : Requête SQL qui choisit le lieu le plus important de chaque case de la carte dézoomée (`selectionnerParCase`).
* **`CircuitRepository`**, **`CommuneRepository`**, **`DepartementRepository`**, **`JournalSynchroRepository`**, **`LibelleRepository`** : Persistance et requêtes par code de partage, code INSEE, code de département ou dernière synchronisation d'une source.

#### Package `api`
* **Contrôleurs REST** (`LieuController`, `CircuitController`, `DepartementController`, `LibelleController`, `AdminController`) et **DTO** (`LieuDto`, `CircuitDto`, `DepartementDto`) : forme JSON attendue par l'interface web.
* **`ConfigurationWeb`** : Exige un jeton d'administration sur `/api/admin/**` (sauf la connexion) et accepte les identifiants DataTourisme (des URL) dans les chemins.

---

### 3.2 Exemple d'instanciation (Diagramme d'objets)

Le diagramme d'objets ci-dessous illustre un état concret du système pour un circuit rennais (`circuitRennes`, `id = "C001"`) comprenant deux étapes :
1. Le **Parlement de Bretagne** (`numOrdre = 1`, type `MONUMENT`).
2. Le **Musée des Beaux-Arts de Rennes** (`numOrdre = 2`, type `MUSEE`).
   Tous deux sont localisés dans la commune de **Rennes** (`35238`), en **Ille-et-Vilaine** (`35`), région **Bretagne** (`53`).

![Diagramme d'objets](docs/diagramme-objets.png)

---

## 4. Modèles dynamiques (Diagrammes de séquence)

### 4.1 Recherche et filtrage de lieux

```
Voici un exemple de diagramme de séquence avec les cas nominaux ainsi qu'un scénario exceptionnel.
```
#### Scénario nominal : Recherche avec des filtres valides
1. L'utilisateur saisit ses critères (texte, types, département, label) ou déplace la carte.
2. L'interface web vérifie le filtre avec `estValide(filtre, departements)` (`data/FiltreRecherche.js`), puis appelle `GET /api/lieux/zone` avec la zone visible et les critères.
3. `LieuController` construit un objet `FiltreRecherche` à partir des paramètres et appelle `LieuService.rechercherDansZone(zone, filtre)`.
4. `LieuService` délègue la requête à `LieuRepository.trouverDansZone(zone, filtre)`, qui interroge la base de données.
5. **Alternative (`alt`)** :
    * Si la liste retournée n'est pas vide, l'interface place un marqueur par lieu sur la carte et affiche les résultats.
    * Si la liste est vide, l'interface affiche le message *"Aucun lieu ne correspond à votre recherche"*.

Quand la carte est dézoomée (zoom < 12), la zone contient trop de lieux. L'interface appelle alors `GET /api/lieux/selection`, et `SelectionLieuxService.selectionnerDansZone(zone, filtre, zoom)` ne renvoie que le lieu le plus important de chaque petite case. `/zone` refuse (400) une zone de plus de 2° de côté.

![Recherche nominale](docs/Diagrammes séquence/diag_sequence_filtre_Ok-Rechercher_des_lieux_avec_des_filtres.png)

#### Scénario exceptionnel 1 : Filtres erronés
Si le département saisi ne correspond à aucun département connu, `estValide()` retourne `false` côté interface. Le serveur n'est pas appelé : le message *"Ce département n'existe pas."* s'affiche sous le champ avec des départements proches, le bouton « Voir les lieux » est désactivé et la liste de résultats, vidée, indique *"Le département saisi n'existe pas"*.

![Recherche avec filtres erronés](docs/Diagrammes séquence/diag_sequence_filtre_erreur-Recherche_de_lieux_avec_des_filtres_erronés.png)

#### Scénario exceptionnel 2 : Base de données inaccessible
Si le filtre est valide mais que la connexion à la base de données échoue lors de l'appel à `LieuRepository`, l'exception remonte à travers `LieuService` et `LieuController`, et le serveur répond par une erreur HTTP 500. L'interface reçoit une `ErreurApi` (statut 0 si le serveur ne répond pas du tout) et affiche *"Service indisponible, réessayez plus tard"* avec un bouton pour relancer la recherche.

![Recherche avec BDD inaccessible](docs/Diagrammes séquence/diag_sequence_Filtre_BDD_inaccessible-Recherche_de_lieux___base_de_données_inaccessible.png)

---

```
L’ensemble des diagrammes se trouve dans le répertoire docs (Diagramme de séquence/Diagramme d'état/Diagramme de classe/Diagramme d'objet/cas d'utilisation).
```


