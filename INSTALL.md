# Guide d'installation — Artlas

---

## 1. Prérequis

* **Git**
* **Java JDK** 17 ou plus
* **Apache Maven** (le projet n'a pas de wrapper `mvnw`)
* **Node.js** 18 ou plus
* **Docker Desktop** (pour la base PostgreSQL)

---

## 2. Récupérer le code

```bash
git clone https://github.com/ThomasDlpt/Artlas.git
cd Artlas
git checkout V1
```

---

## 3. Configuration secrète

Ces deux fichiers ne sont pas versionnés : chacun crée les siens. Ne partagez jamais la clé API sur Git ni sur un canal public.

`.env` (à la racine) :
```
DB_PASSWORD=choisir_un_mot_de_passe
```

`src/main/resources/application-secret.properties` :
```properties
# doit être identique à DB_PASSWORD du fichier .env
spring.datasource.password=...
datatourisme.api-key=...
# mot de passe de la page /admin ; sans lui, l'administration reste fermée
artlas.admin.mot-de-passe=...
```

> **Mot de passe de la base :** `DB_PASSWORD` (`.env`) et `spring.datasource.password` doivent être identiques, sinon le backend plante au démarrage.
> PostgreSQL ne retient le mot de passe qu'à la première création de la base : changer `DB_PASSWORD` ensuite n'a aucun effet. Il faut alors soit remettre l'ancien mot de passe, soit recréer la base avec `docker compose down -v` (⚠ efface toutes les données) puis `docker compose up -d`.

---

## 4. Lancer l'application

1. Démarrer la base PostgreSQL :
   ```bash  
   docker compose up -d
   ```

2. Démarrer le backend (terminal 1), sur http://localhost:8080 :
   ```bash
   mvn spring-boot:run
   ```
   La synchronisation des données se lance au démarrage : au premier lancement, la carte peut rester vide quelques minutes.

3. Démarrer le frontend (terminal 2) :
   ```bash
   cd src/main/frontend
   npm install
   npm run dev
   ```

4. Ouvrir http://localhost:5173

---

## 5. Adresses utiles

| Service | Adresse |
|---|---|
| Application | http://localhost:5173 |
| Administration | http://localhost:5173/admin |
| API backend | http://localhost:8080/api |
| Adminer (base de données) | http://localhost:8081 |
