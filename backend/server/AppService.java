package server;

import dao.*;
import model.*;
import util.PasswordUtils;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Service applicatif central reliant les modèles métier, les DAO MySQL,
 * l'optimisation, les notifications (Email + SSE) et le journal des actions.
 */
public class AppService {
    private final EquipeDAO equipeDAO = new EquipeDAO();
    private final UtilisateurDAO utilisateurDAO = new UtilisateurDAO();
    private final JourFerieDAO jourFerieDAO = new JourFerieDAO();
    private final DemandeAbsenceDAO demandeDAO = new DemandeAbsenceDAO();
    private final NotificationDAO notificationDAO = new NotificationDAO();
    private final HistoriqueDAO historiqueDAO = new HistoriqueDAO();

    private final SseNotificationHub sseHub;
    private final ExecutorService emailExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "email-notifier");
        t.setDaemon(true);
        return t;
    });
    private final AtomicInteger conflitsDetectes = new AtomicInteger(0);
    private final Map<Integer, Planification> dernieresPlanifications = new ConcurrentHashMap<>();

    public AppService(SseNotificationHub sseHub) {
        this.sseHub = sseHub;
    }

    public static class Contexte {
        public final Map<Integer, Equipe> equipes = new LinkedHashMap<>();
        public final Map<Integer, Utilisateur> utilisateurs = new LinkedHashMap<>();
        public final List<JourFerie> joursFeries = new ArrayList<>();
        public final List<LocalDate> datesFeriees = new ArrayList<>();
        public final List<DemandeAbsence> demandes = new ArrayList<>();
        public final Map<Integer, DemandeAbsence> demandesById = new LinkedHashMap<>();
    }

    public void initDatabaseIfNeeded(Path schemaPath) throws Exception {
        DatabaseConnection.initializeSchema(schemaPath);
        try (Connection conn = DatabaseConnection.getConnection()) {
            Map<Integer, Equipe> eqs = new LinkedHashMap<>();
            for (Equipe eq : equipeDAO.findAll(conn)) {
                eqs.put(eq.getId(), eq);
            }
            Map<Integer, Utilisateur> users = utilisateurDAO.findAllMap(conn, eqs);
            if (users.isEmpty()) {
                seedDemoData(conn);
            } else {
                // Corrige les libellés/prénoms insérés avant la compilation UTF-8
                try (var st = conn.createStatement()) {
                    st.executeUpdate("UPDATE utilisateur SET prenom = 'Léa' WHERE email = 'lea@entreprise.tn' AND prenom <> 'Léa'");
                    st.executeUpdate("UPDATE jour_ferie SET libelle = 'Fête de la République' WHERE date = '2027-07-25' AND libelle <> 'Fête de la République'");
                    st.executeUpdate("UPDATE jour_ferie SET libelle = 'Fête de la Femme' WHERE date = '2027-08-13' AND libelle <> 'Fête de la Femme'");
                }
            }
        }
    }

    /**
     * Jeu de données initial correspondant au Scénario 1 du sujet (mots de passe hachés).
     * Mot de passe par défaut pour la démo : "123456"
     */
    public void seedDemoData(Connection conn) throws SQLException {
        String defaultPass = PasswordUtils.hashPassword("123456");

        Equipe support = equipeDAO.insert(conn, new Equipe(0, "Support", 4));
        RessourceHumaine omar = (RessourceHumaine) utilisateurDAO.insert(conn,
                new RessourceHumaine("Ben Ali", "Omar", "omar.rh@entreprise.tn", defaultPass), null);

        Manager nadia = (Manager) utilisateurDAO.insert(conn,
                new Manager("Trabelsi", "Nadia", "nadia.manager@entreprise.tn", defaultPass,
                        "MAT-001", 8, 18, support), support.getId());
        Employe lea = (Employe) utilisateurDAO.insert(conn,
                new Employe("Mansouri", "Léa", "lea@entreprise.tn", defaultPass,
                        "MAT-002", 2, 10), support.getId());
        Employe karim = (Employe) utilisateurDAO.insert(conn,
                new Employe("Gharbi", "Karim", "karim@entreprise.tn", defaultPass,
                        "MAT-003", 6, 20), support.getId());
        Employe sonia = (Employe) utilisateurDAO.insert(conn,
                new Employe("Khelifi", "Sonia", "sonia@entreprise.tn", defaultPass,
                        "MAT-004", 3, 12), support.getId());
        Employe paul = (Employe) utilisateurDAO.insert(conn,
                new Employe("Moreau", "Paul", "paul@entreprise.tn", defaultPass,
                        "MAT-005", 1, 5), support.getId());

        jourFerieDAO.insert(conn, new JourFerie(0, LocalDate.of(2027, 7, 25), "Fête de la République"));
        jourFerieDAO.insert(conn, new JourFerie(0, LocalDate.of(2027, 8, 13), "Fête de la Femme"));

        // Congés passés août 2026 pour le calcul de rotation
        DemandeAbsence dKarim2026 = new DemandeAbsence(0, karim, TypeAbsence.CONGE_PAYE,
                LocalDate.of(2026, 8, 10), LocalDate.of(2026, 8, 14));
        dKarim2026.setStatut(StatutDemande.APPROUVEE);
        dKarim2026.setDateCreation(LocalDate.of(2026, 7, 15));
        demandeDAO.insert(conn, dKarim2026);

        DemandeAbsence dPaul2026 = new DemandeAbsence(0, paul, TypeAbsence.CONGE_PAYE,
                LocalDate.of(2026, 8, 17), LocalDate.of(2026, 8, 21));
        dPaul2026.setStatut(StatutDemande.APPROUVEE);
        dPaul2026.setDateCreation(LocalDate.of(2026, 7, 20));
        demandeDAO.insert(conn, dPaul2026);

        historiqueDAO.insert(conn, "INITIALISATION",
                "Initialisation de l'équipe Support (" + nadia.getPrenom() + ", " + lea.getPrenom()
                        + ", " + karim.getPrenom() + ", " + sonia.getPrenom() + ", " + paul.getPrenom() + ")",
                omar);
    }

    public Contexte chargerContexte(Connection conn) throws SQLException {
        Contexte ctx = new Contexte();
        for (Equipe eq : equipeDAO.findAll(conn)) {
            ctx.equipes.put(eq.getId(), eq);
        }
        ctx.utilisateurs.putAll(utilisateurDAO.findAllMap(conn, ctx.equipes));
        ctx.joursFeries.addAll(jourFerieDAO.findAll(conn));
        for (JourFerie jf : ctx.joursFeries) {
            ctx.datesFeriees.add(jf.getDate());
        }
        ctx.demandes.addAll(demandeDAO.loadAll(conn, ctx.utilisateurs, ctx.datesFeriees));
        for (DemandeAbsence d : ctx.demandes) {
            ctx.demandesById.put(d.getId(), d);
        }
        return ctx;
    }

    public Utilisateur authenticate(String email, String password) throws SQLException {
        try (Connection conn = DatabaseConnection.getConnection()) {
            Utilisateur u = utilisateurDAO.authenticate(conn, email, password);
            if (u != null) {
                historiqueDAO.insert(conn, TypeAction.CONNEXION.name(),
                        "Connexion de " + u.getPrenom() + " " + u.getNom(), u);
            }
            return u;
        }
    }

    public Utilisateur findUserById(int id) throws SQLException {
        try (Connection conn = DatabaseConnection.getConnection()) {
            return chargerContexte(conn).utilisateurs.get(id);
        }
    }

    public Map<String, Object> toUserDto(Utilisateur u, Equipe eq) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.getId());
        m.put("nom", u.getNom());
        m.put("prenom", u.getPrenom());
        m.put("email", u.getEmail());
        m.put("role", u.getRole().name());
        if (u instanceof Employe emp) {
            m.put("matricule", emp.getMatricule());
            m.put("anciennete", emp.getAnciennete());
            m.put("soldeConge", emp.getSoldeConge());
            if (eq != null) {
                m.put("equipeId", eq.getId());
                m.put("equipeNom", eq.getNom());
            }
        }
        return m;
    }

    public Equipe findEquipeOfUser(Contexte ctx, Utilisateur u) {
        if (u instanceof Manager m && m.getEquipe() != null) {
            return m.getEquipe();
        }
        if (u instanceof Employe emp) {
            for (Equipe eq : ctx.equipes.values()) {
                if (eq.getListEmp().contains(emp)) {
                    return eq;
                }
            }
        }
        return null;
    }

    public Map<String, Object> toDemandeDto(DemandeAbsence d, Utilisateur lecteur, Equipe eq) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.getId());
        m.put("employeId", d.getEmploye().getId());
        m.put("employeNom", d.getEmploye().getPrenom() + " " + d.getEmploye().getNom());
        m.put("employeRole", d.getEmploye().getRole().name());
        if (eq != null) {
            m.put("equipeId", eq.getId());
            m.put("equipeNom", eq.getNom());
        }
        String motifVisible = d.consulterMotif(lecteur);
        boolean motifMasque = "Absent".equals(motifVisible);
        m.put("type", motifMasque ? "CONFIDENTIEL" : d.getType().name());
        m.put("typeLibelle", motifVisible);
        m.put("motifConfidentiel", motifMasque);
        m.put("dateDebut", d.getDateDebut().toString());
        m.put("dateFin", d.getDateFin().toString());
        m.put("statut", d.getStatut().name());
        m.put("statutLibelle", d.getStatut().getLibelle());
        m.put("nombreJours", d.getNombreJours());
        m.put("dateCreation", d.getDateCreation().toString());
        m.put("scorePriorite", d.getScorePriorite());
        m.put("aJustificatif", d.getJustificatif() != null);

        boolean peutVoirJustif = lecteur != null && (lecteur.getRole() == Role.RESSOURCE_HUMAINE
                || (lecteur instanceof Manager mgr && mgr.getEquipe() != null
                && mgr.getEquipe().getListEmp().contains(d.getEmploye())));
        if (peutVoirJustif && d.getJustificatif() != null) {
            m.put("justificatifReference", d.getJustificatif().getReference());
        }
        return m;
    }

    public List<String> previewConflits(Employe emp, TypeAbsence type, LocalDate debut, LocalDate fin,
                                      boolean justificatifFourni, String refJustif,
                                      Collection<LocalDate> feries, DemandeAbsence[] outDemande) {
        DemandeAbsence d = new DemandeAbsence(0, emp, type, debut, fin, feries);
        if (justificatifFourni && refJustif != null && !refJustif.isBlank()) {
            d.ajouterJustificatif(0, refJustif);
        }
        if (outDemande != null && outDemande.length > 0) {
            outDemande[0] = d;
        }
        List<String> conflits = new ArrayList<>();
        if (type.isDecompteDuSolde() && d.getNombreJours() == 0) {
            conflits.add("La demande ne contient aucun jour ouvré");
        }
        conflits.addAll(d.detecterConflits());
        return conflits;
    }

    public Map<String, Object> creerDemande(int actorId, TypeAbsence type, LocalDate debut, LocalDate fin,
                                            boolean justificatifFourni, String refJustif, boolean passee)
            throws SQLException {
        try (Connection conn = DatabaseConnection.getConnection()) {
            Contexte ctx = chargerContexte(conn);
            Utilisateur u = ctx.utilisateurs.get(actorId);
            if (!(u instanceof Employe emp)) {
                throw new IllegalArgumentException("Seul un employé ou manager peut déposer une demande");
            }
            DemandeAbsence[] holder = new DemandeAbsence[1];
            if (passee) {
                DemandeAbsence d = new DemandeAbsence(0, emp, type, debut, fin, ctx.datesFeriees);
                emp.enregistrerAbsencePassee(d);
                demandeDAO.insert(conn, d);
                historiqueDAO.insert(conn, "CREATION_HISTORIQUE",
                        "Saisie d'absence passée (" + type.getLibelle() + ") du " + debut + " au " + fin, emp);
                return Map.of("demande", toDemandeDto(d, emp, findEquipeOfUser(ctx, emp)));
            }

            List<String> conflits = previewConflits(emp, type, debut, fin, justificatifFourni, refJustif,
                    ctx.datesFeriees, holder);
            DemandeAbsence d = holder[0];
            if (!conflits.isEmpty()) {
                conflitsDetectes.incrementAndGet();
                throw new IllegalArgumentException(String.join(" ; ", conflits));
            }

            // Déclaration (maladie/naissance/décès) avec justificatif -> acceptée à la saisie
            if (type.estDeclaration()) {
                d.setStatut(StatutDemande.APPROUVEE);
            }
            d.calculerScore();
            demandeDAO.insert(conn, d);

            Equipe eq = findEquipeOfUser(ctx, emp);
            historiqueDAO.insert(conn, "CREATION_DEMANDE",
                    "Demande #" + d.getId() + " (" + type.getLibelle() + ", " + d.getNombreJours()
                            + " j) du " + debut + " au " + fin, emp);

            // Notifier le manager (ou les RH si c'est un manager qui dépose)
            if (emp.getRole() == Role.MANAGER) {
                for (Utilisateur dest : ctx.utilisateurs.values()) {
                    if (dest.getRole() == Role.RESSOURCE_HUMAINE) {
                        notifier(conn, dest, TypeNotification.NOUVELLE_DEMANDE,
                                "Nouvelle demande du manager " + emp.getPrenom() + " " + emp.getNom()
                                        + " (" + type.getLibelle() + ") du " + debut + " au " + fin);
                    }
                }
            } else if (eq != null) {
                for (Manager mgr : utilisateurDAO.findManagersByEquipe(conn, eq.getId(), ctx.utilisateurs)) {
                    notifier(conn, mgr, TypeNotification.NOUVELLE_DEMANDE,
                            "Nouvelle demande de " + emp.getPrenom() + " " + emp.getNom()
                                    + " (" + type.getLibelle() + ") du " + debut + " au " + fin);
                }
            }

            Map<String, Object> res = new LinkedHashMap<>();
            res.put("demande", toDemandeDto(d, emp, eq));
            if (eq != null && !d.getType().estDeclaration()) {
                List<LocalDate> sousEff = new ArrayList<>();
                for (LocalDate j : d.getJoursOuvres()) {
                    if (!eq.verifierEffectifMinimal(j)) {
                        sousEff.add(j);
                    }
                }
                if (!sousEff.isEmpty()) {
                    res.put("alerteEffectif", sousEff.stream().map(LocalDate::toString).toList());
                    LocalDate[] alt = d.proposerDatesAlternatives(eq, ctx.datesFeriees);
                    if (alt != null) {
                        res.put("datesAlternatives", Map.of("dateDebut", alt[0].toString(), "dateFin", alt[1].toString()));
                    }
                }
            }
            return res;
        }
    }

    public Map<String, Object> approuverDemande(int actorId, int demandeId, boolean confirmEffectif)
            throws SQLException {
        try (Connection conn = DatabaseConnection.getConnection()) {
            Contexte ctx = chargerContexte(conn);
            Utilisateur actor = ctx.utilisateurs.get(actorId);
            DemandeAbsence d = ctx.demandesById.get(demandeId);
            if (d == null) {
                throw new IllegalArgumentException("Demande introuvable");
            }
            if (actor instanceof Manager mgr) {
                List<LocalDate> sousEff = mgr.joursSousEffectif(d);
                if (!sousEff.isEmpty() && !confirmEffectif) {
                    conflitsDetectes.incrementAndGet();
                    Map<String, Object> conflict = new LinkedHashMap<>();
                    conflict.put("effectifAlert", true);
                    conflict.put("message", "Effectif minimal (" + mgr.getEquipe().getEffectifMinimal()
                            + ") non respecté les jours suivants : "
                            + String.join(", ", sousEff.stream().map(LocalDate::toString).toList()));
                    conflict.put("joursSousEffectif", sousEff.stream().map(LocalDate::toString).toList());
                    LocalDate[] alt = d.proposerDatesAlternatives(mgr.getEquipe(), ctx.datesFeriees);
                    if (alt != null) {
                        conflict.put("datesAlternatives", Map.of(
                                "dateDebut", alt[0].toString(),
                                "dateFin", alt[1].toString()));
                    }
                    return conflict;
                }
                if (!sousEff.isEmpty()) {
                    mgr.confirmerDepassementEff(d);
                } else {
                    if (!mgr.approuverDemande(d)) {
                        throw new IllegalStateException("La demande n'est pas en attente");
                    }
                }
            } else if (actor instanceof RessourceHumaine rh) {
                rh.validerDemandeManager(d);
            } else {
                throw new SecurityException("Accès refusé");
            }

            demandeDAO.updateStatutAndSolde(conn, d);
            historiqueDAO.insert(conn, "APPROBATION",
                    "Approbation de la demande #" + d.getId() + " de " + d.getEmploye().getPrenom()
                            + " " + d.getEmploye().getNom(), actor);
            notifier(conn, d.getEmploye(), TypeNotification.DEMANDE_ACCEPTEE,
                    "Votre demande (" + d.getType().getLibelle() + ") du " + d.getDateDebut()
                            + " au " + d.getDateFin() + " a été approuvée.");

            return Map.of("demande", toDemandeDto(d, actor, findEquipeOfUser(ctx, d.getEmploye())));
        }
    }

    public Map<String, Object> refuserDemande(int actorId, int demandeId) throws SQLException {
        try (Connection conn = DatabaseConnection.getConnection()) {
            Contexte ctx = chargerContexte(conn);
            Utilisateur actor = ctx.utilisateurs.get(actorId);
            DemandeAbsence d = ctx.demandesById.get(demandeId);
            if (d == null) {
                throw new IllegalArgumentException("Demande introuvable");
            }
            if (actor instanceof Manager mgr) {
                mgr.refuserDemande(d);
            } else if (actor instanceof RessourceHumaine rh) {
                rh.refuserDemandeManager(d);
            } else {
                throw new SecurityException("Accès refusé");
            }
            demandeDAO.updateStatutAndSolde(conn, d);
            historiqueDAO.insert(conn, "REFUS",
                    "Refus de la demande #" + d.getId() + " de " + d.getEmploye().getPrenom(), actor);
            notifier(conn, d.getEmploye(), TypeNotification.DEMANDE_REFUSEE,
                    "Votre demande (" + d.getType().getLibelle() + ") du " + d.getDateDebut()
                            + " au " + d.getDateFin() + " a été refusée.");
            return Map.of("demande", toDemandeDto(d, actor, findEquipeOfUser(ctx, d.getEmploye())));
        }
    }

    public Map<String, Object> annulerDemande(int actorId, int demandeId) throws SQLException {
        try (Connection conn = DatabaseConnection.getConnection()) {
            Contexte ctx = chargerContexte(conn);
            Utilisateur actor = ctx.utilisateurs.get(actorId);
            DemandeAbsence d = ctx.demandesById.get(demandeId);
            if (d == null) {
                throw new IllegalArgumentException("Demande introuvable");
            }
            if (d.getEmploye().getId() != actorId && actor.getRole() != Role.RESSOURCE_HUMAINE) {
                throw new SecurityException("Vous ne pouvez annuler que vos propres demandes");
            }
            d.getEmploye().annulerDemande(demandeId);
            demandeDAO.updateStatutAndSolde(conn, d);
            historiqueDAO.insert(conn, "ANNULATION",
                    "Annulation de la demande #" + d.getId() + " du " + d.getDateDebut() + " au " + d.getDateFin(),
                    actor);
            Equipe eq = findEquipeOfUser(ctx, d.getEmploye());
            if (eq != null) {
                for (Manager mgr : utilisateurDAO.findManagersByEquipe(conn, eq.getId(), ctx.utilisateurs)) {
                    notifier(conn, mgr, TypeNotification.DEMANDE_ANNULEE,
                            d.getEmploye().getPrenom() + " " + d.getEmploye().getNom()
                                    + " a annulé sa demande du " + d.getDateDebut() + " au " + d.getDateFin());
                }
            }
            return Map.of("demande", toDemandeDto(d, actor, eq));
        }
    }

    public Map<String, Object> genererOptimisation(int managerId, LocalDate debut, LocalDate fin) throws SQLException {
        try (Connection conn = DatabaseConnection.getConnection()) {
            Contexte ctx = chargerContexte(conn);
            Utilisateur u = ctx.utilisateurs.get(managerId);
            if (!(u instanceof Manager mgr) || mgr.getEquipe() == null) {
                throw new SecurityException("Réservé aux managers d'équipe");
            }
            Planification opt = mgr.lancerOptimisation(debut, fin);
            Planification fifo = mgr.comparerAvecOrdreArrivee(debut, fin);
            dernieresPlanifications.put(mgr.getId(), opt);

            Map<String, Object> res = new LinkedHashMap<>();
            res.put("dateDebut", debut.toString());
            res.put("dateFin", fin.toString());
            res.put("optimisee", toPlanifDto(opt, mgr));
            res.put("ordreArrivee", toPlanifDto(fifo, mgr));
            return res;
        }
    }

    public Map<String, Object> validerOptimisation(int managerId, LocalDate debut, LocalDate fin) throws SQLException {
        try (Connection conn = DatabaseConnection.getConnection()) {
            Contexte ctx = chargerContexte(conn);
            Utilisateur u = ctx.utilisateurs.get(managerId);
            if (!(u instanceof Manager mgr) || mgr.getEquipe() == null) {
                throw new SecurityException("Réservé aux managers d'équipe");
            }
            Planification opt = mgr.lancerOptimisation(debut, fin);
            List<DemandeAbsence> acceptees = new ArrayList<>(opt.obtenirDemandesAcceptees());
            List<DemandeAbsence> refusees = new ArrayList<>(opt.obtenirDemandesRefusees());
            opt.validerPlanification(mgr);

            for (DemandeAbsence d : acceptees) {
                demandeDAO.updateStatutAndSolde(conn, d);
                notifier(conn, d.getEmploye(), TypeNotification.DEMANDE_ACCEPTEE,
                        "Votre demande du " + d.getDateDebut() + " au " + d.getDateFin()
                                + " a été approuvée par l'optimisation.");
            }
            for (DemandeAbsence d : refusees) {
                demandeDAO.updateStatutAndSolde(conn, d);
                notifier(conn, d.getEmploye(), TypeNotification.DEMANDE_REFUSEE,
                        "Votre demande du " + d.getDateDebut() + " au " + d.getDateFin()
                                + " n'a pas pu être retenue lors de l'optimisation.");
            }
            historiqueDAO.insert(conn, "OPTIMISATION",
                    "Validation de la planification optimisée du " + debut + " au " + fin
                            + " (valeur=" + opt.getValeurTotale() + ")", mgr);

            return Map.of("planification", toPlanifDto(opt, mgr));
        }
    }

    private Map<String, Object> toPlanifDto(Planification p, Manager mgr) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("valeurTotale", p.getValeurTotale());
        List<Map<String, Object>> acc = new ArrayList<>();
        for (DemandeAbsence d : p.obtenirDemandesAcceptees()) {
            acc.add(toDemandeDto(d, mgr, mgr.getEquipe()));
        }
        List<Map<String, Object>> ref = new ArrayList<>();
        for (DemandeAbsence d : p.obtenirDemandesRefusees()) {
            ref.add(toDemandeDto(d, mgr, mgr.getEquipe()));
        }
        m.put("acceptees", acc);
        m.put("refusees", ref);
        return m;
    }

    public Map<String, Object> calculerStatistiques(int actorId, int annee, int mois) throws SQLException {
        try (Connection conn = DatabaseConnection.getConnection()) {
            Contexte ctx = chargerContexte(conn);
            Utilisateur actor = ctx.utilisateurs.get(actorId);
            if (actor.getRole() == Role.EMPLOYE) {
                throw new SecurityException("Accès refusé aux statistiques");
            }
            YearMonth ym = YearMonth.of(annee, mois);
            LocalDate moisDebut = ym.atDay(1);
            LocalDate moisFin = ym.atEndOfMonth();

            int joursOuvresMois = 0;
            LocalDate cur = moisDebut;
            while (!cur.isAfter(moisFin)) {
                DayOfWeek dow = cur.getDayOfWeek();
                if (dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY && !ctx.datesFeriees.contains(cur)) {
                    joursOuvresMois++;
                }
                cur = cur.plusDays(1);
            }

            Collection<Equipe> equipesScope = actor instanceof Manager mgr && mgr.getEquipe() != null
                    ? List.of(mgr.getEquipe())
                    : ctx.equipes.values();

            List<Map<String, Object>> statsEquipes = new ArrayList<>();
            Map<String, Integer> joursParType = new LinkedHashMap<>();
            for (TypeAbsence t : TypeAbsence.values()) {
                joursParType.put(t.getLibelle(), 0);
            }

            int totalDemandes = 0, approuvees = 0, refusees = 0, enAttente = 0;
            int totalJoursAbsenceGlobal = 0, totalEmployesGlobal = 0;

            for (Equipe eq : equipesScope) {
                int joursEq = 0;
                Map<String, Integer> eqParType = new LinkedHashMap<>();
                for (Employe emp : eq.getListEmp()) {
                    totalEmployesGlobal++;
                    for (DemandeAbsence d : emp.consulterDemandes()) {
                        totalDemandes++;
                        switch (d.getStatut()) {
                            case APPROUVEE -> approuvees++;
                            case REFUSEE -> refusees++;
                            case EN_ATTENTE -> enAttente++;
                            default -> {}
                        }
                        if (d.getStatut() == StatutDemande.APPROUVEE) {
                            int joursDansMois = 0;
                            for (LocalDate j : d.getJoursOuvres()) {
                                if (!j.isBefore(moisDebut) && !j.isAfter(moisFin)) {
                                    joursDansMois++;
                                }
                            }
                            if (joursDansMois > 0) {
                                joursEq += joursDansMois;
                                totalJoursAbsenceGlobal += joursDansMois;
                                String label = d.getType().getLibelle();
                                eqParType.merge(label, joursDansMois, Integer::sum);
                                joursParType.merge(label, joursDansMois, Integer::sum);
                            }
                        }
                    }
                }
                int nbEmp = eq.getListEmp().size();
                double taux = (nbEmp > 0 && joursOuvresMois > 0)
                        ? Math.round((joursEq * 1000.0) / (nbEmp * joursOuvresMois)) / 10.0
                        : 0.0;
                Map<String, Object> eqStat = new LinkedHashMap<>();
                eqStat.put("equipeId", eq.getId());
                eqStat.put("equipeNom", eq.getNom());
                eqStat.put("nbEmployes", nbEmp);
                eqStat.put("joursAbsence", joursEq);
                eqStat.put("tauxAbsenteisme", taux);
                eqStat.put("parType", eqParType);
                statsEquipes.add(eqStat);
            }

            List<Map<String, Object>> soldes = new ArrayList<>();
            for (Equipe eq : equipesScope) {
                for (Employe emp : eq.getListEmp()) {
                    soldes.add(Map.of(
                            "id", emp.getId(),
                            "nom", emp.getPrenom() + " " + emp.getNom(),
                            "equipe", eq.getNom(),
                            "soldeConge", emp.getSoldeConge()
                    ));
                }
            }

            double tauxGlobal = (totalEmployesGlobal > 0 && joursOuvresMois > 0)
                    ? Math.round((totalJoursAbsenceGlobal * 1000.0) / (totalEmployesGlobal * joursOuvresMois)) / 10.0
                    : 0.0;
            int demandesTraitees = approuvees + refusees;
            double tauxAcceptation = demandesTraitees > 0
                    ? Math.round((approuvees * 1000.0) / demandesTraitees) / 10.0
                    : 0.0;

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("annee", annee);
            out.put("mois", mois);
            out.put("joursOuvresMois", joursOuvresMois);
            out.put("totalJoursAbsence", totalJoursAbsenceGlobal);
            out.put("tauxAbsenteismeGlobal", tauxGlobal);
            out.put("tauxAcceptation", tauxAcceptation);
            out.put("totalDemandes", totalDemandes);
            out.put("approuvees", approuvees);
            out.put("refusees", refusees);
            out.put("enAttente", enAttente);
            out.put("conflitsDetectes", conflitsDetectes.get());
            out.put("parEquipe", statsEquipes);
            out.put("parType", joursParType);
            out.put("soldes", soldes);
            return out;
        }
    }

    public String exportIcs(int actorId) throws SQLException {
        try (Connection conn = DatabaseConnection.getConnection()) {
            Contexte ctx = chargerContexte(conn);
            Utilisateur actor = ctx.utilisateurs.get(actorId);
            Equipe eqScope = findEquipeOfUser(ctx, actor);
            DateTimeFormatter icsDate = DateTimeFormatter.BASIC_ISO_DATE;

            StringBuilder sb = new StringBuilder();
            sb.append("BEGIN:VCALENDAR\r\n");
            sb.append("VERSION:2.0\r\n");
            sb.append("PRODID:-//CongesAbsencesOptimizer//FR\r\n");
            for (DemandeAbsence d : ctx.demandes) {
                if (d.getStatut() != StatutDemande.APPROUVEE) {
                    continue;
                }
                if (actor.getRole() != Role.RESSOURCE_HUMAINE && eqScope != null
                        && !eqScope.getListEmp().contains(d.getEmploye())) {
                    continue;
                }
                // Règle stricte : le motif d'une maladie, naissance ou décès n'y figure JAMAIS
                String resume = d.getType().isMotifConfidentiel()
                        ? "Absent - " + d.getEmploye().getPrenom() + " " + d.getEmploye().getNom()
                        : d.getType().getLibelle() + " - " + d.getEmploye().getPrenom() + " " + d.getEmploye().getNom();
                sb.append("BEGIN:VEVENT\r\n");
                sb.append("UID:demande-").append(d.getId()).append("@conges.local\r\n");
                sb.append("DTSTART;VALUE=DATE:").append(d.getDateDebut().format(icsDate)).append("\r\n");
                sb.append("DTEND;VALUE=DATE:").append(d.getDateFin().plusDays(1).format(icsDate)).append("\r\n");
                sb.append("SUMMARY:").append(resume).append("\r\n");
                sb.append("END:VEVENT\r\n");
            }
            sb.append("END:VCALENDAR\r\n");
            return sb.toString();
        }
    }

    public void notifier(Connection conn, Utilisateur dest, TypeNotification type, String message)
            throws SQLException {
        if (dest == null) return;
        Notification notif = new Notification(0, message, new Date(), type, dest);
        notificationDAO.insert(conn, notif);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", notif.getId());
        payload.put("type", type.name());
        payload.put("message", message);
        payload.put("dateEnvoi", notif.getDateEnvoi().getTime());
        payload.put("lu", false);
        sseHub.push(dest.getId(), payload);

        emailExecutor.submit(() -> {
            try {
                notif.envoyerEmail();
            } catch (EnvoiEmailException ignored) {
                // Configuration SMTP optionnelle en environnement local
            }
        });
    }

    public EquipeDAO getEquipeDAO() { return equipeDAO; }
    public UtilisateurDAO getUtilisateurDAO() { return utilisateurDAO; }
    public JourFerieDAO getJourFerieDAO() { return jourFerieDAO; }
    public NotificationDAO getNotificationDAO() { return notificationDAO; }
    public HistoriqueDAO getHistoriqueDAO() { return historiqueDAO; }
}
