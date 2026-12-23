package model;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Collections;
import java.text.SimpleDateFormat;

public class Historique {
    private static List<Historique> listeHist = new ArrayList<>();
    private static int i = 1;
    private int id;
    private String action;
    private Date dateAction;
    private String description;
    private Utilisateur utilisateur;

    public Historique(String action, Date dateAction, String description, Utilisateur utilisateur) {
        this.id = i++;
        this.action = action;
        this.dateAction = dateAction;
        this.description = description;
        this.utilisateur = utilisateur;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    public String getAction() { return action; }
    public Date getDateAction() { return dateAction; }
    public String getDescription() { return description; }
    public Utilisateur getUtilisateur() { return utilisateur; }

    public static void enregistrerAction(String action, Date dateAction, String description, Utilisateur utilisateur) {
        listeHist.add(new Historique(action, dateAction, description, utilisateur));
    }

    public static List<Historique> consulterHistorique() {
        return Collections.unmodifiableList(listeHist);
    }

    public static List<Historique> consulterHistoriqueParPersonne(Utilisateur personne) {
        List<Historique> histPers = new ArrayList<>();
        for (Historique h : listeHist)
            if (h.utilisateur != null && h.utilisateur.equals(personne))
                histPers.add(h);
        return histPers;
    }

    public static List<Historique> consulterHistoriqueParDate(Date date) {
        List<Historique> histDate = new ArrayList<>();
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        String jour = sdf.format(date);
        for (Historique h : listeHist)
            if (h.dateAction != null && sdf.format(h.dateAction).equals(jour))
                histDate.add(h);
        return histDate;
    }
}
