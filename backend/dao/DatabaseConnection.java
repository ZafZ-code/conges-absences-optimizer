package dao;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;
import java.util.Properties;

public class DatabaseConnection {

    private static final Path FICHIER_CONFIGURATION = Paths.get("db.properties");

    private static Properties configuration;

    private DatabaseConnection() {
    }

    public static Connection getConnection() throws SQLException {
        return ouvrir(nomDeLaBase());
    }

    public static void initializeSchema(Path schemaPath) throws IOException, SQLException {
        String script = Files.readString(schemaPath).replaceAll("--.*", "");
        creerBase();
        try (Connection conn = getConnection();
             Statement st = conn.createStatement()) {
            for (String instruction : script.split(";")) {
                String sql = instruction.strip();
                if (!sql.isEmpty() && !concerneLaBase(sql)) {
                    st.executeUpdate(sql);
                }
            }
        }
    }

    private static void creerBase() throws SQLException {
        try (Connection conn = ouvrir("");
             Statement st = conn.createStatement()) {
            st.executeUpdate("CREATE DATABASE IF NOT EXISTS `" + nomDeLaBase()
                    + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
        }
    }

    private static boolean concerneLaBase(String sql) {
        String debut = sql.toUpperCase(Locale.ROOT);
        return debut.startsWith("CREATE DATABASE") || debut.startsWith("USE ");
    }

    private static Connection ouvrir(String base) throws SQLException {
        String url = "jdbc:mysql://" + parametre("db.host", "localhost") + ":" + parametre("db.port", "3306")
                + "/" + base + "?allowPublicKeyRetrieval=true";
        return DriverManager.getConnection(url, parametre("db.user", "root"), parametre("db.password", ""));
    }

    private static String nomDeLaBase() throws SQLException {
        return parametre("db.name", "conges_absences");
    }

    private static String parametre(String cle, String valeurParDefaut) throws SQLException {
        String variable = cle.toUpperCase(Locale.ROOT).replace('.', '_');
        String valeur = System.getProperty(cle, System.getenv(variable));
        if (valeur != null && !valeur.isBlank()) {
            return valeur;
        }
        return lireConfiguration().getProperty(cle, valeurParDefaut);
    }

    private static synchronized Properties lireConfiguration() throws SQLException {
        if (configuration == null) {
            Properties lue = new Properties();
            if (Files.exists(FICHIER_CONFIGURATION)) {
                try (Reader lecteur = Files.newBufferedReader(FICHIER_CONFIGURATION)) {
                    lue.load(lecteur);
                } catch (IOException e) {
                    throw new SQLException("Impossible de lire " + FICHIER_CONFIGURATION.toAbsolutePath(), e);
                }
            }
            configuration = lue;
        }
        return configuration;
    }
}
