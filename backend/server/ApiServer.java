package server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dao.DatabaseConnection;
import model.*;
import util.JsonUtils;
import util.PasswordUtils;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.Executors;

/**
 * Serveur HTTP principal (API REST JSON + SSE + fichiers statiques front-end).
 */
public class ApiServer {
    private static final Path FRONTEND_DIR = Paths.get("frontend").toAbsolutePath();
    private static final Path SCHEMA_PATH = Paths.get("database", "schema.sql").toAbsolutePath();

    private final SessionManager sessions = new SessionManager();
    private final SseNotificationHub sseHub = new SseNotificationHub();
    private final AppService service = new AppService(sseHub);

    public static void main(String[] args) throws Exception {
        int port = 8080;
        String envPort = System.getenv("PORT");
        if (envPort != null && !envPort.isBlank()) {
            port = Integer.parseInt(envPort);
        }
        new ApiServer().start(port);
    }

    public void start(int port) throws Exception {
        try {
            service.initDatabaseIfNeeded(SCHEMA_PATH);
            System.out.println("Base de données MySQL initialisée et prête.");
        } catch (Exception e) {
            System.err.println("Attention : impossible d'initialiser MySQL au démarrage (" + e.getMessage() + ")");
        }

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.setExecutor(Executors.newCachedThreadPool());

        server.createContext("/api/", this::handleApi);
        server.createContext("/", this::handleStatic);

        server.start();
        System.out.println("Serveur démarré sur http://localhost:" + port);
    }

    private void handleStatic(HttpExchange ex) throws IOException {
        if ("OPTIONS".equalsIgnoreCase(ex.getRequestMethod())) {
            sendCors(ex, 204, new byte[0], "text/plain");
            return;
        }
        String path = ex.getRequestURI().getPath();
        if ("/".equals(path)) {
            path = "/index.html";
        }
        Path target = FRONTEND_DIR.resolve(path.substring(1)).normalize();
        if (!target.startsWith(FRONTEND_DIR) || !Files.exists(target) || Files.isDirectory(target)) {
            target = FRONTEND_DIR.resolve("index.html");
            if (!Files.exists(target)) {
                sendText(ex, 404, "Not Found");
                return;
            }
        }
        String mime = guessMime(target.getFileName().toString());
        byte[] bytes = Files.readAllBytes(target);
        sendCors(ex, 200, bytes, mime);
    }

    private void handleApi(HttpExchange ex) throws IOException {
        if ("OPTIONS".equalsIgnoreCase(ex.getRequestMethod())) {
            sendCors(ex, 204, new byte[0], "application/json");
            return;
        }
        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod().toUpperCase(Locale.ROOT);
        Map<String, String> query = parseQuery(ex.getRequestURI().getRawQuery());

        try {
            if ("/api/auth/login".equals(path) && "POST".equals(method)) {
                handleLogin(ex);
                return;
            }
            if ("/api/health".equals(path) && "GET".equals(method)) {
                sendJson(ex, 200, Map.of("status", "ok"));
                return;
            }

            Utilisateur user = authenticateRequest(ex, query);
            if (user == null) {
                sendJson(ex, 401, Map.of("error", "Authentification requise"));
                return;
            }

            if ("/api/auth/logout".equals(path) && "POST".equals(method)) {
                String token = extractToken(ex, query);
                sessions.invalidate(token);
                sendJson(ex, 200, Map.of("ok", true));
            } else if ("/api/auth/me".equals(path) && "GET".equals(method)) {
                try (Connection conn = DatabaseConnection.getConnection()) {
                    AppService.Contexte ctx = service.chargerContexte(conn);
                    Utilisateur fresh = ctx.utilisateurs.get(user.getId());
                    sendJson(ex, 200, service.toUserDto(fresh, service.findEquipeOfUser(ctx, fresh)));
                }
            } else if ("/api/notifications/stream".equals(path) && "GET".equals(method)) {
                sseHub.subscribe(user.getId(), ex);
            } else if ("/api/notifications".equals(path) && "GET".equals(method)) {
                handleGetNotifications(ex, user);
            } else if ("/api/notifications/lire-tout".equals(path) && "POST".equals(method)) {
                try (Connection conn = DatabaseConnection.getConnection()) {
                    service.getNotificationDAO().markAllAsRead(conn, user.getId());
                }
                sendJson(ex, 200, Map.of("ok", true));
            } else if (path.matches("/api/notifications/\\d+/lire") && "POST".equals(method)) {
                int id = extractId(path, 3);
                try (Connection conn = DatabaseConnection.getConnection()) {
                    service.getNotificationDAO().markAsRead(conn, id, user.getId());
                }
                sendJson(ex, 200, Map.of("ok", true));
            } else if ("/api/equipes".equals(path) && "GET".equals(method)) {
                handleGetEquipes(ex);
            } else if ("/api/equipes".equals(path) && "POST".equals(method)) {
                requireRole(user, Role.RESSOURCE_HUMAINE);
                handleCreateEquipe(ex, user);
            } else if (path.matches("/api/equipes/\\d+") && "PUT".equals(method)) {
                requireRole(user, Role.RESSOURCE_HUMAINE);
                handleUpdateEquipe(ex, user, extractId(path, 3));
            } else if (path.matches("/api/equipes/\\d+") && "DELETE".equals(method)) {
                requireRole(user, Role.RESSOURCE_HUMAINE);
                handleDeleteEquipe(ex, user, extractId(path, 3));
            } else if ("/api/employes".equals(path) && "GET".equals(method)) {
                requireRole(user, Role.RESSOURCE_HUMAINE, Role.MANAGER);
                handleGetEmployes(ex, user);
            } else if ("/api/employes".equals(path) && "POST".equals(method)) {
                requireRole(user, Role.RESSOURCE_HUMAINE);
                handleCreateEmploye(ex, user);
            } else if (path.matches("/api/employes/\\d+") && "PUT".equals(method)) {
                requireRole(user, Role.RESSOURCE_HUMAINE);
                handleUpdateEmploye(ex, user, extractId(path, 3));
            } else if (path.matches("/api/employes/\\d+") && "DELETE".equals(method)) {
                requireRole(user, Role.RESSOURCE_HUMAINE);
                handleDeleteEmploye(ex, user, extractId(path, 3));
            } else if ("/api/jours-feries".equals(path) && "GET".equals(method)) {
                handleGetJoursFeries(ex);
            } else if ("/api/jours-feries".equals(path) && "POST".equals(method)) {
                requireRole(user, Role.RESSOURCE_HUMAINE);
                handleCreateJourFerie(ex, user);
            } else if (path.matches("/api/jours-feries/\\d+") && "PUT".equals(method)) {
                requireRole(user, Role.RESSOURCE_HUMAINE);
                handleUpdateJourFerie(ex, user, extractId(path, 3));
            } else if (path.matches("/api/jours-feries/\\d+") && "DELETE".equals(method)) {
                requireRole(user, Role.RESSOURCE_HUMAINE);
                handleDeleteJourFerie(ex, user, extractId(path, 3));
            } else if ("/api/demandes".equals(path) && "GET".equals(method)) {
                handleGetDemandes(ex, user);
            } else if ("/api/demandes".equals(path) && "POST".equals(method)) {
                handleCreateDemande(ex, user);
            } else if ("/api/demandes/calculer-duree".equals(path) && "POST".equals(method)) {
                handleCalculerDuree(ex, user);
            } else if (path.matches("/api/demandes/\\d+/annuler") && "POST".equals(method)) {
                sendJson(ex, 200, service.annulerDemande(user.getId(), extractId(path, 3)));
            } else if (path.matches("/api/demandes/\\d+/approuver") && "POST".equals(method)) {
                requireRole(user, Role.MANAGER, Role.RESSOURCE_HUMAINE);
                Map<String, Object> body = readJsonBody(ex);
                boolean confirm = Boolean.TRUE.equals(JsonUtils.getBoolean(body, "confirmEffectif"));
                Map<String, Object> res = service.approuverDemande(user.getId(), extractId(path, 3), confirm);
                int code = Boolean.TRUE.equals(res.get("effectifAlert")) ? 409 : 200;
                sendJson(ex, code, res);
            } else if (path.matches("/api/demandes/\\d+/refuser") && "POST".equals(method)) {
                requireRole(user, Role.MANAGER, Role.RESSOURCE_HUMAINE);
                sendJson(ex, 200, service.refuserDemande(user.getId(), extractId(path, 3)));
            } else if (path.matches("/api/demandes/\\d+/justificatif") && "GET".equals(method)) {
                handleGetJustificatif(ex, user, extractId(path, 3));
            } else if ("/api/optimisation/generer".equals(path) && "POST".equals(method)) {
                requireRole(user, Role.MANAGER);
                Map<String, Object> body = readJsonBody(ex);
                LocalDate debut = LocalDate.parse(JsonUtils.getString(body, "dateDebut"));
                LocalDate fin = LocalDate.parse(JsonUtils.getString(body, "dateFin"));
                sendJson(ex, 200, service.genererOptimisation(user.getId(), debut, fin));
            } else if ("/api/optimisation/valider".equals(path) && "POST".equals(method)) {
                requireRole(user, Role.MANAGER);
                Map<String, Object> body = readJsonBody(ex);
                LocalDate debut = LocalDate.parse(JsonUtils.getString(body, "dateDebut"));
                LocalDate fin = LocalDate.parse(JsonUtils.getString(body, "dateFin"));
                sendJson(ex, 200, service.validerOptimisation(user.getId(), debut, fin));
            } else if ("/api/calendrier".equals(path) && "GET".equals(method)) {
                handleGetCalendrier(ex, user);
            } else if ("/api/export/ics".equals(path) && "GET".equals(method)) {
                String ics = service.exportIcs(user.getId());
                ex.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"absences-equipe.ics\"");
                sendCors(ex, 200, ics.getBytes(StandardCharsets.UTF_8), "text/calendar; charset=UTF-8");
            } else if ("/api/statistiques".equals(path) && "GET".equals(method)) {
                requireRole(user, Role.MANAGER, Role.RESSOURCE_HUMAINE);
                int annee = query.containsKey("annee") ? Integer.parseInt(query.get("annee")) : LocalDate.now().getYear();
                int mois = query.containsKey("mois") ? Integer.parseInt(query.get("mois")) : LocalDate.now().getMonthValue();
                sendJson(ex, 200, service.calculerStatistiques(user.getId(), annee, mois));
            } else if ("/api/historique".equals(path) && "GET".equals(method)) {
                requireRole(user, Role.RESSOURCE_HUMAINE);
                Integer empId = query.containsKey("employeId") && !query.get("employeId").isBlank()
                        ? Integer.parseInt(query.get("employeId")) : null;
                handleGetHistorique(ex, empId);
            } else {
                sendJson(ex, 404, Map.of("error", "Route introuvable : " + path));
            }
        } catch (SecurityException se) {
            sendJson(ex, 403, Map.of("error", se.getMessage()));
        } catch (IllegalArgumentException | IllegalStateException ie) {
            sendJson(ex, 400, Map.of("error", ie.getMessage()));
        } catch (Exception e) {
            e.printStackTrace();
            sendJson(ex, 500, Map.of("error", "Erreur serveur : " + e.getMessage()));
        }
    }

    private void handleLogin(HttpExchange ex) throws Exception {
        Map<String, Object> body = readJsonBody(ex);
        String email = JsonUtils.getString(body, "email");
        String password = JsonUtils.getString(body, "password");
        Utilisateur u = service.authenticate(email, password);
        if (u == null) {
            sendJson(ex, 401, Map.of("error", "Email ou mot de passe incorrect"));
            return;
        }
        String token = sessions.createSession(u.getId());
        try (Connection conn = DatabaseConnection.getConnection()) {
            AppService.Contexte ctx = service.chargerContexte(conn);
            sendJson(ex, 200, Map.of(
                    "token", token,
                    "user", service.toUserDto(u, service.findEquipeOfUser(ctx, u))
            ));
        }
    }

    private void handleGetNotifications(HttpExchange ex, Utilisateur user) throws Exception {
        try (Connection conn = DatabaseConnection.getConnection()) {
            AppService.Contexte ctx = service.chargerContexte(conn);
            List<Notification> list = service.getNotificationDAO().findByDestinataire(conn, user.getId(), ctx.utilisateurs);
            List<Map<String, Object>> out = new ArrayList<>();
            for (Notification n : list) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", n.getId());
                m.put("message", n.getMessage());
                m.put("dateEnvoi", n.getDateEnvoi().getTime());
                m.put("type", n.getType().name());
                m.put("lu", n.isLu());
                out.add(m);
            }
            sendJson(ex, 200, out);
        }
    }

    private void handleGetEquipes(HttpExchange ex) throws Exception {
        try (Connection conn = DatabaseConnection.getConnection()) {
            AppService.Contexte ctx = service.chargerContexte(conn);
            List<Map<String, Object>> out = new ArrayList<>();
            for (Equipe eq : ctx.equipes.values()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", eq.getId());
                m.put("nom", eq.getNom());
                m.put("effectifMinimal", eq.getEffectifMinimal());
                m.put("nbMembres", eq.getListEmp().size());
                out.add(m);
            }
            sendJson(ex, 200, out);
        }
    }

    private void handleCreateEquipe(HttpExchange ex, Utilisateur actor) throws Exception {
        Map<String, Object> body = readJsonBody(ex);
        String nom = JsonUtils.getString(body, "nom");
        Integer eff = JsonUtils.getInt(body, "effectifMinimal");
        if (nom == null || nom.isBlank() || eff == null || eff < 0) {
            throw new IllegalArgumentException("Nom et effectif minimal valide obligatoires");
        }
        try (Connection conn = DatabaseConnection.getConnection()) {
            Equipe eq = service.getEquipeDAO().insert(conn, new Equipe(0, nom.trim(), eff));
            service.getHistoriqueDAO().insert(conn, "CREATION_EQUIPE",
                    "Création de l'équipe " + eq.getNom() + " (effectif minimal " + eq.getEffectifMinimal() + ")", actor);
            sendJson(ex, 201, Map.of("id", eq.getId(), "nom", eq.getNom(), "effectifMinimal", eq.getEffectifMinimal()));
        }
    }

    private void handleUpdateEquipe(HttpExchange ex, Utilisateur actor, int id) throws Exception {
        Map<String, Object> body = readJsonBody(ex);
        String nom = JsonUtils.getString(body, "nom");
        Integer eff = JsonUtils.getInt(body, "effectifMinimal");
        if (nom == null || nom.isBlank() || eff == null || eff < 0) {
            throw new IllegalArgumentException("Nom et effectif minimal valide obligatoires");
        }
        try (Connection conn = DatabaseConnection.getConnection()) {
            Equipe eq = new Equipe(id, nom.trim(), eff);
            service.getEquipeDAO().update(conn, eq);
            service.getHistoriqueDAO().insert(conn, "MODIFICATION_EQUIPE",
                    "Modification de l'équipe #" + id + " (" + nom + ", effectif minimal " + eff + ")", actor);
            sendJson(ex, 200, Map.of("id", id, "nom", nom.trim(), "effectifMinimal", eff));
        }
    }

    private void handleDeleteEquipe(HttpExchange ex, Utilisateur actor, int id) throws Exception {
        try (Connection conn = DatabaseConnection.getConnection()) {
            service.getEquipeDAO().delete(conn, id);
            service.getHistoriqueDAO().insert(conn, "SUPPRESSION_EQUIPE", "Suppression de l'équipe #" + id, actor);
            sendJson(ex, 200, Map.of("ok", true));
        }
    }

    private void handleGetEmployes(HttpExchange ex, Utilisateur actor) throws Exception {
        try (Connection conn = DatabaseConnection.getConnection()) {
            AppService.Contexte ctx = service.chargerContexte(conn);
            Equipe actorEq = service.findEquipeOfUser(ctx, actor);
            List<Map<String, Object>> out = new ArrayList<>();
            for (Utilisateur u : ctx.utilisateurs.values()) {
                Equipe eq = service.findEquipeOfUser(ctx, u);
                if (actor.getRole() == Role.MANAGER) {
                    if (actorEq == null || eq == null || eq.getId() != actorEq.getId()) {
                        continue;
                    }
                }
                out.add(service.toUserDto(u, eq));
            }
            sendJson(ex, 200, out);
        }
    }

    private void handleCreateEmploye(HttpExchange ex, Utilisateur actor) throws Exception {
        Map<String, Object> body = readJsonBody(ex);
        String nom = JsonUtils.getString(body, "nom");
        String prenom = JsonUtils.getString(body, "prenom");
        String email = JsonUtils.getString(body, "email");
        String password = JsonUtils.getString(body, "password");
        String roleStr = JsonUtils.getString(body, "role");
        Role role = roleStr == null ? Role.EMPLOYE : Role.valueOf(roleStr);
        String hash = PasswordUtils.hashPassword(password == null || password.isBlank() ? "123456" : password);

        try (Connection conn = DatabaseConnection.getConnection()) {
            Utilisateur created;
            Integer equipeId = JsonUtils.getInt(body, "equipeId");
            if (role == Role.RESSOURCE_HUMAINE) {
                created = new RessourceHumaine(nom, prenom, email, hash);
            } else {
                String matricule = JsonUtils.getString(body, "matricule");
                int anciennete = Optional.ofNullable(JsonUtils.getInt(body, "anciennete")).orElse(0);
                int solde = Optional.ofNullable(JsonUtils.getInt(body, "soldeConge")).orElse(0);
                if (role == Role.MANAGER) {
                    Equipe eq = equipeId != null ? service.getEquipeDAO().findById(conn, equipeId) : null;
                    created = new Manager(nom, prenom, email, hash, matricule, anciennete, solde, eq);
                } else {
                    created = new Employe(nom, prenom, email, hash, matricule, anciennete, solde);
                }
            }
            service.getUtilisateurDAO().insert(conn, created, equipeId);
            service.getHistoriqueDAO().insert(conn, "CREATION_UTILISATEUR",
                    "Création du compte " + created.getPrenom() + " " + created.getNom() + " (" + role + ")", actor);
            AppService.Contexte ctx = service.chargerContexte(conn);
            sendJson(ex, 201, service.toUserDto(created, service.findEquipeOfUser(ctx, created)));
        }
    }

    private void handleUpdateEmploye(HttpExchange ex, Utilisateur actor, int id) throws Exception {
        Map<String, Object> body = readJsonBody(ex);
        String nom = JsonUtils.getString(body, "nom");
        String prenom = JsonUtils.getString(body, "prenom");
        String email = JsonUtils.getString(body, "email");
        String matricule = JsonUtils.getString(body, "matricule");
        int anciennete = Optional.ofNullable(JsonUtils.getInt(body, "anciennete")).orElse(0);
        int solde = Optional.ofNullable(JsonUtils.getInt(body, "soldeConge")).orElse(0);
        Role role = Role.valueOf(Optional.ofNullable(JsonUtils.getString(body, "role")).orElse("EMPLOYE"));
        Integer equipeId = JsonUtils.getInt(body, "equipeId");

        try (Connection conn = DatabaseConnection.getConnection()) {
            service.getUtilisateurDAO().updateEmploye(conn, id, nom, prenom, email,
                    matricule, anciennete, solde, role, equipeId);
            service.getHistoriqueDAO().insert(conn, "MODIFICATION_UTILISATEUR",
                    "Modification de l'utilisateur #" + id + " (solde=" + solde + ")", actor);
            sendJson(ex, 200, Map.of("ok", true));
        }
    }

    private void handleDeleteEmploye(HttpExchange ex, Utilisateur actor, int id) throws Exception {
        try (Connection conn = DatabaseConnection.getConnection()) {
            service.getUtilisateurDAO().delete(conn, id);
            service.getHistoriqueDAO().insert(conn, "SUPPRESSION_UTILISATEUR",
                    "Suppression de l'utilisateur #" + id, actor);
            sendJson(ex, 200, Map.of("ok", true));
        }
    }

    private void handleGetJoursFeries(HttpExchange ex) throws Exception {
        try (Connection conn = DatabaseConnection.getConnection()) {
            List<Map<String, Object>> out = new ArrayList<>();
            for (JourFerie jf : service.getJourFerieDAO().findAll(conn)) {
                out.add(Map.of("id", jf.getId(), "date", jf.getDate().toString(), "libelle", jf.getLibelle()));
            }
            sendJson(ex, 200, out);
        }
    }

    private void handleCreateJourFerie(HttpExchange ex, Utilisateur actor) throws Exception {
        Map<String, Object> body = readJsonBody(ex);
        LocalDate date = LocalDate.parse(JsonUtils.getString(body, "date"));
        String libelle = JsonUtils.getString(body, "libelle");
        try (Connection conn = DatabaseConnection.getConnection()) {
            JourFerie jf = service.getJourFerieDAO().insert(conn, new JourFerie(0, date, libelle));
            service.getHistoriqueDAO().insert(conn, "CREATION_JOUR_FERIE",
                    "Ajout du jour férié " + date + " (" + libelle + ")", actor);
            sendJson(ex, 201, Map.of("id", jf.getId(), "date", jf.getDate().toString(), "libelle", jf.getLibelle()));
        }
    }

    private void handleUpdateJourFerie(HttpExchange ex, Utilisateur actor, int id) throws Exception {
        Map<String, Object> body = readJsonBody(ex);
        LocalDate date = LocalDate.parse(JsonUtils.getString(body, "date"));
        String libelle = JsonUtils.getString(body, "libelle");
        try (Connection conn = DatabaseConnection.getConnection()) {
            JourFerie jf = new JourFerie(id, date, libelle);
            service.getJourFerieDAO().update(conn, jf);
            service.getHistoriqueDAO().insert(conn, "MODIFICATION_JOUR_FERIE",
                    "Modification du jour férié #" + id + " (" + date + " - " + libelle + ")", actor);
            sendJson(ex, 200, Map.of("id", id, "date", date.toString(), "libelle", libelle));
        }
    }

    private void handleDeleteJourFerie(HttpExchange ex, Utilisateur actor, int id) throws Exception {
        try (Connection conn = DatabaseConnection.getConnection()) {
            service.getJourFerieDAO().delete(conn, id);
            service.getHistoriqueDAO().insert(conn, "SUPPRESSION_JOUR_FERIE",
                    "Suppression du jour férié #" + id, actor);
            sendJson(ex, 200, Map.of("ok", true));
        }
    }

    private void handleGetDemandes(HttpExchange ex, Utilisateur actor) throws Exception {
        try (Connection conn = DatabaseConnection.getConnection()) {
            AppService.Contexte ctx = service.chargerContexte(conn);
            Equipe actorEq = service.findEquipeOfUser(ctx, actor);
            List<Map<String, Object>> out = new ArrayList<>();
            for (DemandeAbsence d : ctx.demandes) {
                Equipe dEq = service.findEquipeOfUser(ctx, d.getEmploye());
                if (actor.getRole() == Role.EMPLOYE && d.getEmploye().getId() != actor.getId()) {
                    continue;
                }
                if (actor.getRole() == Role.MANAGER && (actorEq == null || dEq == null || dEq.getId() != actorEq.getId())) {
                    continue;
                }
                out.add(service.toDemandeDto(d, actor, dEq));
            }
            Collections.reverse(out);
            sendJson(ex, 200, out);
        }
    }

    private void handleCreateDemande(HttpExchange ex, Utilisateur actor) throws Exception {
        Map<String, Object> body = readJsonBody(ex);
        TypeAbsence type = TypeAbsence.valueOf(JsonUtils.getString(body, "type"));
        LocalDate debut = LocalDate.parse(JsonUtils.getString(body, "dateDebut"));
        LocalDate fin = LocalDate.parse(JsonUtils.getString(body, "dateFin"));
        boolean justifFourni = Boolean.TRUE.equals(JsonUtils.getBoolean(body, "justificatifFourni"));
        String refJustif = JsonUtils.getString(body, "justificatifReference");
        boolean passee = Boolean.TRUE.equals(JsonUtils.getBoolean(body, "passee"));
        int targetUserId = actor.getId();
        Integer empIdParam = JsonUtils.getInt(body, "employeId");
        if (empIdParam != null && actor.getRole() == Role.RESSOURCE_HUMAINE) {
            targetUserId = empIdParam;
        }
        sendJson(ex, 201, service.creerDemande(targetUserId, type, debut, fin, justifFourni, refJustif, passee));
    }

    private void handleCalculerDuree(HttpExchange ex, Utilisateur actor) throws Exception {
        Map<String, Object> body = readJsonBody(ex);
        TypeAbsence type = TypeAbsence.valueOf(JsonUtils.getString(body, "type"));
        LocalDate debut = LocalDate.parse(JsonUtils.getString(body, "dateDebut"));
        LocalDate fin = LocalDate.parse(JsonUtils.getString(body, "dateFin"));
        boolean justifFourni = Boolean.TRUE.equals(JsonUtils.getBoolean(body, "justificatifFourni"));
        String refJustif = JsonUtils.getString(body, "justificatifReference");

        try (Connection conn = DatabaseConnection.getConnection()) {
            AppService.Contexte ctx = service.chargerContexte(conn);
            Utilisateur u = ctx.utilisateurs.get(actor.getId());
            if (!(u instanceof Employe emp)) {
                throw new IllegalArgumentException("Seul un employé ou manager a un solde de congés");
            }
            DemandeAbsence[] holder = new DemandeAbsence[1];
            List<String> conflits = service.previewConflits(emp, type, debut, fin, justifFourni, refJustif,
                    ctx.datesFeriees, holder);
            Map<String, Object> res = new LinkedHashMap<>();
            res.put("nombreJours", holder[0].getNombreJours());
            res.put("conflits", conflits);
            Equipe eq = service.findEquipeOfUser(ctx, emp);
            if (eq != null && !type.estDeclaration()) {
                List<String> joursSousEff = new ArrayList<>();
                for (LocalDate j : holder[0].getJoursOuvres()) {
                    if (!eq.verifierEffectifMinimal(j)) {
                        joursSousEff.add(j.toString());
                    }
                }
                res.put("joursSousEffectif", joursSousEff);
                if (!joursSousEff.isEmpty()) {
                    LocalDate[] alt = holder[0].proposerDatesAlternatives(eq, ctx.datesFeriees);
                    if (alt != null) {
                        res.put("datesAlternatives", Map.of("dateDebut", alt[0].toString(), "dateFin", alt[1].toString()));
                    }
                }
            }
            sendJson(ex, 200, res);
        }
    }

    private void handleGetJustificatif(HttpExchange ex, Utilisateur actor, int demandeId) throws Exception {
        try (Connection conn = DatabaseConnection.getConnection()) {
            AppService.Contexte ctx = service.chargerContexte(conn);
            DemandeAbsence d = ctx.demandesById.get(demandeId);
            if (d == null) {
                throw new IllegalArgumentException("Demande introuvable");
            }
            Utilisateur fresh = ctx.utilisateurs.get(actor.getId());
            String info;
            if (fresh instanceof RessourceHumaine rh) {
                info = d.consulterJustificatif(rh);
            } else if (fresh instanceof Manager mgr) {
                info = d.consulterJustificatif(mgr);
            } else {
                throw new SecurityException("Seuls le manager de l'équipe et les RH peuvent consulter le justificatif");
            }
            sendJson(ex, 200, Map.of("justificatif", info, "reference", d.getJustificatif().getReference()));
        }
    }

    private void handleGetCalendrier(HttpExchange ex, Utilisateur actor) throws Exception {
        try (Connection conn = DatabaseConnection.getConnection()) {
            AppService.Contexte ctx = service.chargerContexte(conn);
            Equipe actorEq = service.findEquipeOfUser(ctx, actor);
            List<Map<String, Object>> absences = new ArrayList<>();
            for (DemandeAbsence d : ctx.demandes) {
                if (d.getStatut() == StatutDemande.ANNULEE || d.getStatut() == StatutDemande.REFUSEE) {
                    continue;
                }
                Equipe dEq = service.findEquipeOfUser(ctx, d.getEmploye());
                if (actor.getRole() != Role.RESSOURCE_HUMAINE && actorEq != null
                        && (dEq == null || dEq.getId() != actorEq.getId())) {
                    continue;
                }
                absences.add(service.toDemandeDto(d, actor, dEq));
            }
            List<Map<String, Object>> feries = new ArrayList<>();
            for (JourFerie jf : ctx.joursFeries) {
                feries.add(Map.of("id", jf.getId(), "date", jf.getDate().toString(), "libelle", jf.getLibelle()));
            }
            sendJson(ex, 200, Map.of("absences", absences, "joursFeries", feries));
        }
    }

    private void handleGetHistorique(HttpExchange ex, Integer employeId) throws Exception {
        try (Connection conn = DatabaseConnection.getConnection()) {
            AppService.Contexte ctx = service.chargerContexte(conn);
            List<Historique> list = service.getHistoriqueDAO().findAll(conn, employeId, ctx.utilisateurs);
            List<Map<String, Object>> out = new ArrayList<>();
            for (Historique h : list) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", h.getId());
                m.put("action", h.getAction());
                m.put("dateAction", h.getDateAction().getTime());
                m.put("description", h.getDescription());
                m.put("utilisateur", h.getUtilisateur() != null
                        ? h.getUtilisateur().getPrenom() + " " + h.getUtilisateur().getNom()
                        : "Système");
                out.add(m);
            }
            sendJson(ex, 200, out);
        }
    }

    private Utilisateur authenticateRequest(HttpExchange ex, Map<String, String> query) throws Exception {
        String token = extractToken(ex, query);
        Integer userId = sessions.getUserId(token);
        if (userId == null) return null;
        return service.findUserById(userId);
    }

    private String extractToken(HttpExchange ex, Map<String, String> query) {
        String auth = ex.getRequestHeaders().getFirst("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) {
            return auth.substring(7).trim();
        }
        return query.get("token");
    }

    private void requireRole(Utilisateur user, Role... roles) {
        for (Role r : roles) {
            if (user.getRole() == r) return;
        }
        throw new SecurityException("Accès interdit pour le rôle " + user.getRole());
    }

    private Map<String, Object> readJsonBody(HttpExchange ex) throws IOException {
        try (InputStream is = ex.getRequestBody()) {
            String raw = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            if (raw.isBlank()) return new LinkedHashMap<>();
            return JsonUtils.parseObject(raw);
        }
    }

    private void sendJson(HttpExchange ex, int status, Object data) throws IOException {
        byte[] bytes = JsonUtils.toJson(data).getBytes(StandardCharsets.UTF_8);
        sendCors(ex, status, bytes, "application/json; charset=UTF-8");
    }

    private void sendText(HttpExchange ex, int status, String text) throws IOException {
        sendCors(ex, status, text.getBytes(StandardCharsets.UTF_8), "text/plain; charset=UTF-8");
    }

    private void sendCors(HttpExchange ex, int status, byte[] body, String contentType) throws IOException {
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        ex.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type, Authorization");
        ex.getResponseHeaders().set("Content-Type", contentType);
        ex.sendResponseHeaders(status, status == 204 ? -1 : body.length);
        if (status != 204) {
            try (OutputStream os = ex.getResponseBody()) {
                os.write(body);
            }
        }
    }

    private int extractId(String path, int segmentIndex) {
        String[] parts = path.split("/");
        return Integer.parseInt(parts[segmentIndex]);
    }

    private Map<String, String> parseQuery(String raw) {
        Map<String, String> map = new HashMap<>();
        if (raw == null || raw.isBlank()) return map;
        for (String pair : raw.split("&")) {
            int idx = pair.indexOf('=');
            if (idx > 0) {
                map.put(pair.substring(0, idx), pair.substring(idx + 1));
            }
        }
        return map;
    }

    private String guessMime(String name) {
        if (name.endsWith(".html")) return "text/html; charset=UTF-8";
        if (name.endsWith(".css")) return "text/css; charset=UTF-8";
        if (name.endsWith(".js")) return "application/javascript; charset=UTF-8";
        if (name.endsWith(".png")) return "image/png";
        if (name.endsWith(".svg")) return "image/svg+xml";
        return "application/octet-stream";
    }
}
