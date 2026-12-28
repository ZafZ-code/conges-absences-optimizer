package model;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public abstract class Utilisateur {
    private int id;
    private String nom;
    private String prenom;
    private String email;
    private String motDePasseHash;

    public Utilisateur(int id, String nom, String prenom, String email, String motDePasseHash){
        setId(id);
        setNom(nom);
        setPrenom(prenom);
        setEmail(email);
        setMotDePasseHash(motDePasseHash);
    }

    public Utilisateur(String nom, String prenom, String email, String motDePasseHash){
        this(0, nom, prenom, email, motDePasseHash);
    }
    // The Getters and Setters 

    //GETTERS
    public int getId(){
        return id;
    }

    public String getPrenom(){
        return prenom;
    }
    public String getNom(){
        return nom;
    }
    public String getEmail(){
        return email;
    }
    public String getMotDePasseHash(){
        return motDePasseHash;
    }
    //SETTERS
    public final void setId(int id_modif){
        if (id_modif < 0) {
            throw new IllegalArgumentException("Identifiant invalide");
        }
        this.id = id_modif;
    }
    public final void setNom(String Nom_modif) throws IllegalArgumentException{
        if( Nom_modif == null || Nom_modif.isBlank() ){
            throw new IllegalArgumentException("Nom invalide");
        }
        this.nom = Nom_modif;
    }
    public final void setPrenom(String Prenom_modif){
        if(Prenom_modif == null || Prenom_modif.isBlank()){
            throw new IllegalArgumentException("Prenom invalide");
        }
        this.prenom = Prenom_modif;
    }
    public final void setEmail(String Email_modif){
        if(Email_modif == null || !Email_modif.contains("@") ){
            throw new IllegalArgumentException("Email invalide");
        }
        this.email = Email_modif;

    }
    public final void setMotDePasseHash(String MDP_modif){
        if(MDP_modif == null || MDP_modif.isBlank()){
            throw new IllegalArgumentException("Pas de mot de passe a initialiser ou changer");
        }
        this.motDePasseHash = MDP_modif;
    }

    // La Méthode abstraite
    public abstract Role getRole();

    // Méthode modiferProfil permet à l'utilisateur de changer son nom son prenom et son email
    public void modifierProfil(String nom, String prenom, String email) {
    
        String ancienNom = this.nom;
        String ancienPrenom = this.prenom;
        String ancienEmail = this.email;

        try {
            setNom(nom);
            setPrenom(prenom);
            setEmail(email);
        } 
        catch (IllegalArgumentException e) {
            this.nom = ancienNom;
            this.prenom = ancienPrenom;
            this.email = ancienEmail;
            throw e;
        }

    }    

    /**
     * Vérifie les identifiants déjà hachés auprès de MySQL.
     * La connexion est fournie par l'appelant et reste sa propriété.
     */
    public boolean seConnecter(Connection connection) throws SQLException {
        if (connection == null) {
            throw new IllegalArgumentException("La connexion à la base de données est obligatoire");
        }
        String sql = "SELECT id, nom, prenom, email, mot_de_passe_hash "
                   + "FROM utilisateur WHERE email = ? AND mot_de_passe_hash = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, email);
            statement.setString(2, motDePasseHash);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return false;
                }
                setId(result.getInt("id"));
                setNom(result.getString("nom"));
                setPrenom(result.getString("prenom"));
                setEmail(result.getString("email"));
                setMotDePasseHash(result.getString("mot_de_passe_hash"));
                return true;
            }
        }
    }

    /** Vérifie des identifiants sans exiger qu'un objet utilisateur soit déjà chargé. */
    public static boolean seConnecter(Connection connection, String email, String motDePasseHash)
            throws SQLException {
        if (connection == null) {
            throw new IllegalArgumentException("La connexion à la base de données est obligatoire");
        }
        if (email == null || email.isBlank() || motDePasseHash == null || motDePasseHash.isBlank()) {
            return false;
        }
        String sql = "SELECT 1 FROM utilisateur WHERE email = ? AND mot_de_passe_hash = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, email);
            statement.setString(2, motDePasseHash);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    /** Crée le compte de base; les données propres au rôle restent dans les classes spécialisées. */
    public void creerCompte(Connection connection) throws SQLException {
        if (connection == null) {
            throw new IllegalArgumentException("La connexion à la base de données est obligatoire");
        }
        if (id > 0) {
            throw new IllegalStateException("Ce compte possède déjà un identifiant");
        }
        String sql = "INSERT INTO utilisateur (nom, prenom, email, mot_de_passe_hash, role) "
                   + "VALUES (?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, nom);
            statement.setString(2, prenom);
            statement.setString(3, email);
            statement.setString(4, motDePasseHash);
            statement.setString(5, getRole().name());
            if (statement.executeUpdate() != 1) {
                throw new SQLException("La création du compte a échoué");
            }
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    setId(keys.getInt(1));
                } else {
                    throw new SQLException("La base n'a pas retourné l'identifiant du compte créé");
                }
            }
        }
    }

    /** Enregistre aussi les changements du profil dans la base. */
    public void modifierProfil(Connection connection, String nom, String prenom, String email) throws SQLException {
        if (connection == null) {
            throw new IllegalArgumentException("La connexion à la base de données est obligatoire");
        }
        if (id <= 0) {
            throw new IllegalStateException("Impossible de modifier un compte sans identifiant valide");
        }
        String ancienNom = this.nom;
        String ancienPrenom = this.prenom;
        String ancienEmail = this.email;
        modifierProfil(nom, prenom, email);
        String sql = "UPDATE utilisateur SET nom = ?, prenom = ?, email = ? WHERE id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, this.nom);
            statement.setString(2, this.prenom);
            statement.setString(3, this.email);
            statement.setInt(4, id);
            if (statement.executeUpdate() != 1) {
                this.nom = ancienNom;
                this.prenom = ancienPrenom;
                this.email = ancienEmail;
                throw new SQLException("Le compte à modifier est introuvable");
            }
        } catch (SQLException e) {
            this.nom = ancienNom;
            this.prenom = ancienPrenom;
            this.email = ancienEmail;
            throw e;
        }
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (!(obj instanceof Utilisateur)) return false;
        Utilisateur other = (Utilisateur) obj;
        return id > 0 && id == other.id;
    }

    @Override
    public int hashCode() {
        return id > 0 ? Integer.hashCode(id) : super.hashCode();
    }
}
