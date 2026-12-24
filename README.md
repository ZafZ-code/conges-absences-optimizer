# Gestion et Optimisation des Absences et des Congés

Application web complète permettant à une entreprise de gérer les absences et les congés de ses employés, de détecter les conflits métier et d'optimiser automatiquement les demandes concurrentes en période de forte demande.

---

## Fonctionnalités principales

### Socle fonctionnel
- **Authentification & Contrôle d'accès par rôle** :
  - **Employé** : dépôt et annulation de demandes, calcul en direct des jours ouvrés, consultation de son solde et du calendrier d'équipe.
  - **Manager** : validation/refus des demandes de son équipe, alerte et confirmation explicite en cas de passage sous l'effectif minimal, consultation des justificatifs de l'équipe, lancement et validation de l'optimisation.
  - **Ressource Humaine (RH)** : gestion CRUD des employés, des équipes et des jours fériés tunisiens (fixes et fêtes religieuses), validation des demandes des managers, accès complet aux motifs confidentiels et aux statistiques globales.
- **Règles de gestion & Détection des conflits** :
  - Calcul des **jours ouvrés** (lundi au vendredi, hors jours fériés tunisiens saisis par les RH).
  - Décompte du solde uniquement pour les **congés payés**.
  - **Délai de prévenance de 7 jours** pour les congés payés ; déclaration sans délai (y compris après coup) pour maladie, naissance et décès.
  - **Justificatif obligatoire** avec référence pour maladie, naissance et décès (référence consultable uniquement par le manager de l'équipe et les RH ; motif masqué sous `"Absent"` pour les collègues).
  - Détection automatique des **chevauchements**, **soldes insuffisants**, et **non-respect de l'effectif minimal**.
  - Un manager ne peut pas valider sa propre demande (traitée par les RH).
- **Optimisation automatique des demandes concurrentes** :
  - Score de priorité : $\text{score} = 5 \times \text{rotation} + \min(\text{ancienneté}, 10)$.
  - Chaîne d'optimisation : **Algorithme glouton** $\rightarrow$ **Recherche locale** $\rightarrow$ **Recherche tabou**.
  - Comparaison côte à côte avec un traitement par **ordre d'arrivée (FIFO)**.
- **Calendrier interactif & Tableaux de bord** :
  - Vue mensuelle avec jours fériés signalés et statuts des absences.
  - Statistiques : taux d'absentéisme, jours d'absence par équipe et par type, taux d'acceptation, soldes restants et conflits détectés.
- **Notifications par e-mail** (Jakarta Mail SMTP, asynchrone).

### Fonctionnalités optionnelles implémentées
- **Notifications en temps réel** dans l'application via *Server-Sent Events* (SSE) sans rechargement de page.
- **Proposition de dates alternatives** lorsqu'une demande fait passer l'équipe sous son effectif minimal.
- **Export du calendrier au format `.ics`** (les motifs confidentiels de maladie, naissance et décès n'y figurent jamais).
- **Journal des actions (Audit Log)** consultable par les RH avec filtre par employé.
- **Durée consécutive maximale de 15 jours ouvrés** pour un congé payé.

---

## Architecture & Technologies

| Couche | Technologies |
| :--- | :--- |
| **Back-end** | Java 17 (`com.sun.net.httpserver.HttpServer`, JDBC, `PBKDF2WithHmacSHA256`) |
| **Base de données** | MySQL 8.0 (`mysql-connector-j-8.4.0.jar`) |
| **Front-end** | HTML5, CSS3, JavaScript (Vanilla ES6+, Fetch API, SSE) |
| **E-mail** | Jakarta Mail 2.0.5 (`jakarta.mail`, `angus-activation`) |

### Structure du projet
```text
conges-absences-optimizer/
├── backend/
│   ├── model/      # Entités métier, règles de gestion, algorithmes d'optimisation
│   ├── dao/        # Persistance JDBC MySQL (Employé, Équipe, Demande, JourFérié, etc.)
│   ├── server/     # Serveur HTTP, API REST, sessions, hub SSE, service applicatif
│   ├── util/       # Hachage PBKDF2 (PasswordUtils) et sérialisation JSON (JsonUtils)
│   └── test/       # Suite de tests automatisés des 7 scénarios (TestScenarios.java)
├── database/
│   └── schema.sql  # Script de création des tables MySQL
├── frontend/
│   ├── index.html  # Interface multi-rôles (Employé, Manager, RH)
│   ├── styles.css  # Feuille de style responsive
│   └── app.js      # Logique client, calendrier interactif, graphiques et SSE
├── lib/            # Dépendances JAR (MySQL Connector/J, Jakarta Mail)
└── screenshots/    # Diagramme de classes
```

---

## Installation et Lancement

### 1. Prérequis
- **JDK 17+** (`javac` et `java`)
- **MySQL 8.0** démarré sur `localhost:3306`

### 2. Configuration de la base de données
Créez un fichier `db.properties` à la racine du projet (ignoré par Git) :
```properties
db.host=localhost
db.port=3306
db.name=conges_absences
db.user=root
db.password=votre_mot_de_passe_mysql
```
*(Ou utilisez les variables d'environnement `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD`.)*

> La base `conges_absences`, les tables et les comptes de démonstration sont créés automatiquement au premier démarrage.

**SMTP (optionnel pour l'envoi réel d'e-mails)** : définir `AdresseServeur`, `AdresseApp`, `MotDePasse`, `Port`.

### 3. Compilation
```powershell
javac -encoding UTF-8 -cp "lib/*" -d out (Get-ChildItem backend -Recurse -Filter *.java | ForEach-Object { $_.FullName })
```

### 4. Exécuter les tests des 7 scénarios
```powershell
java -cp "out;lib/*" test.TestScenarios
```

### 5. Lancer l'application web
```powershell
java -cp "out;lib/*" server.ApiServer
```
Ouvrez ensuite **http://localhost:8080** dans votre navigateur.

---

## Comptes de démonstration (Mot de passe : `123456`)

| Nom | Email | Rôle | Équipe |
| :--- | :--- | :--- | :--- |
| Omar Ben Ali | `omar.rh@entreprise.tn` | Ressource Humaine | - |
| Nadia Trabelsi | `nadia.manager@entreprise.tn` | Manager | Support |
| Léa Mansouri | `lea@entreprise.tn` | Employé | Support |
| Karim Gharbi | `karim@entreprise.tn` | Employé | Support |
| Sonia Khelifi | `sonia@entreprise.tn` | Employé | Support |
| Paul Moreau | `paul@entreprise.tn` | Employé | Support |

---

## Équipe du projet
- **Abderahmen Abdelmoula** (`ZafZ-code`)
- **Edam Abid** (`edamabid`)
- **Omar Drira** (`OmarDrira12`)
- **Ahmed Ammar** (`ahmedammar922`)
- **Ahmed Ammar** (`ahmed-ammar-dev`)
- **Anas Mhiri** (`Anas12Mhiri`)
