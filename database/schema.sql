CREATE DATABASE IF NOT EXISTS conges_absences CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE conges_absences;

CREATE TABLE IF NOT EXISTS equipe (
    id INT AUTO_INCREMENT PRIMARY KEY,
    nom VARCHAR(100) NOT NULL UNIQUE,
    effectif_minimal INT NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS utilisateur (
    id INT AUTO_INCREMENT PRIMARY KEY,
    nom VARCHAR(100) NOT NULL,
    prenom VARCHAR(100) NOT NULL,
    email VARCHAR(150) NOT NULL UNIQUE,
    mot_de_passe_hash VARCHAR(255) NOT NULL,
    role ENUM('EMPLOYE', 'MANAGER', 'RESSOURCE_HUMAINE') NOT NULL
);

CREATE TABLE IF NOT EXISTS employe (
    utilisateur_id INT PRIMARY KEY,
    matricule VARCHAR(50) NOT NULL UNIQUE,
    anciennete INT NOT NULL DEFAULT 0,
    solde_conge INT NOT NULL DEFAULT 0,
    equipe_id INT NULL,
    FOREIGN KEY (utilisateur_id) REFERENCES utilisateur(id) ON DELETE CASCADE,
    FOREIGN KEY (equipe_id) REFERENCES equipe(id) ON DELETE SET NULL
);

CREATE TABLE IF NOT EXISTS jour_ferie (
    id INT AUTO_INCREMENT PRIMARY KEY,
    date DATE NOT NULL UNIQUE,
    libelle VARCHAR(150) NOT NULL
);

CREATE TABLE IF NOT EXISTS justificatif (
    id INT AUTO_INCREMENT PRIMARY KEY,
    reference VARCHAR(255) NOT NULL,
    date_fourniture DATE NOT NULL
);

CREATE TABLE IF NOT EXISTS demande_absence (
    id INT AUTO_INCREMENT PRIMARY KEY,
    employe_id INT NOT NULL,
    type ENUM('CONGE_PAYE', 'CONGE_SANS_SOLDE', 'MALADIE', 'NAISSANCE', 'DECES') NOT NULL,
    date_debut DATE NOT NULL,
    date_fin DATE NOT NULL,
    statut ENUM('EN_ATTENTE', 'APPROUVEE', 'REFUSEE', 'ANNULEE') NOT NULL DEFAULT 'EN_ATTENTE',
    nombre_jours INT NOT NULL DEFAULT 0,
    jours_decomptes INT NOT NULL DEFAULT 0,
    date_creation DATE NOT NULL,
    score_priorite DOUBLE NOT NULL DEFAULT 0,
    justificatif_id INT NULL,
    FOREIGN KEY (employe_id) REFERENCES utilisateur(id) ON DELETE CASCADE,
    FOREIGN KEY (justificatif_id) REFERENCES justificatif(id) ON DELETE SET NULL
);

CREATE TABLE IF NOT EXISTS notification (
    id INT AUTO_INCREMENT PRIMARY KEY,
    destinataire_id INT NOT NULL,
    message TEXT NOT NULL,
    date_envoi DATETIME NOT NULL,
    type ENUM('NOUVELLE_DEMANDE', 'DEMANDE_ACCEPTEE', 'DEMANDE_REFUSEE', 'DEMANDE_ANNULEE', 'ALERTE_EFFECTIF', 'VALIDATION_RH', 'OPTIMISATION_TERMINEE') NOT NULL,
    lu BOOLEAN NOT NULL DEFAULT FALSE,
    FOREIGN KEY (destinataire_id) REFERENCES utilisateur(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS historique (
    id INT AUTO_INCREMENT PRIMARY KEY,
    utilisateur_id INT NULL,
    action VARCHAR(100) NOT NULL,
    date_action DATETIME NOT NULL,
    description TEXT NOT NULL,
    FOREIGN KEY (utilisateur_id) REFERENCES utilisateur(id) ON DELETE SET NULL
);

CREATE TABLE IF NOT EXISTS planification (
    id INT AUTO_INCREMENT PRIMARY KEY,
    date_debut DATE NOT NULL,
    date_fin DATE NOT NULL,
    valeur_totale DOUBLE NOT NULL DEFAULT 0,
    date_generation DATETIME NOT NULL,
    equipe_id INT NOT NULL,
    FOREIGN KEY (equipe_id) REFERENCES equipe(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS planification_demande (
    planification_id INT NOT NULL,
    demande_id INT NOT NULL,
    retenue BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (planification_id, demande_id),
    FOREIGN KEY (planification_id) REFERENCES planification(id) ON DELETE CASCADE,
    FOREIGN KEY (demande_id) REFERENCES demande_absence(id) ON DELETE CASCADE
);
