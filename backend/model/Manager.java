package model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Manager extends Employe {
	private Equipe equipe;

	public Manager(int id, String nom, String prenom, String email, String motDePasseHash,
			String matricule, int anciennete, int soldeConge, Equipe equipe) {
		super(id, nom, prenom, email, motDePasseHash, matricule, anciennete, soldeConge);
		this.equipe = equipe;
	}

	public Manager(String nom, String prenom, String email, String motDePasseHash,
			String matricule, int anciennete, int soldeConge, Equipe equipe) {
		super(nom, prenom, email, motDePasseHash, matricule, anciennete, soldeConge);
		this.equipe = equipe;
	}

	@Override
	public Role getRole() {
		return Role.MANAGER;
	}

	public Equipe getEquipe() {
		return equipe;
	}

	public void setEquipe(Equipe equipe) {
		this.equipe = equipe;
	}

	public ArrayList<DemandeAbsence> consulterDemandeEquipe() {
		ArrayList<DemandeAbsence> L = new ArrayList<>();
		for (Employe e : equipe.getListEmp()) {
			L.addAll(e.consulterDemandes());
		}
		return L;
	}

	// Jours où approuver cette demande ferait passer l'équipe sous l'effectif minimal
	public List<LocalDate> joursSousEffectif(DemandeAbsence d) {
		List<LocalDate> jours = new ArrayList<>();
		for (LocalDate jour : d.getJoursOuvres()) {
			if (!equipe.verifierEffectifMinimal(jour)) {
				jours.add(jour);
			}
		}
		return jours;
	}

	// Renvoie false si rien n'est fait : demande déjà traitée, ou effectif insuffisant
	// (le manager est alerté par joursSousEffectif et doit utiliser confirmerDepassementEff)
	public boolean approuverDemande(DemandeAbsence d) {
		if (d.getStatut() == StatutDemande.EN_ATTENTE && joursSousEffectif(d).isEmpty()) {
			d.approuver(this);
			return true;
		}
		return false;
	}

	public void refuserDemande(DemandeAbsence d) {
		if (d.getStatut() == StatutDemande.EN_ATTENTE) {
			d.refuser(this);
		}
	}

	// Propose une planification des congés en attente sur la période, sans changer leur statut.
	// Le manager l'applique ensuite avec planification.validerPlanification(this)
	public Planification lancerOptimisation(LocalDate debut, LocalDate fin) {
		Planification proposition = new optimisateurDemandes()
				.genererPlanification(demandesConcurrentes(debut, fin));
		proposition.setDateDebut(debut);
		proposition.setDateFin(fin);
		return proposition;
	}

	// Ce que donnerait un traitement par ordre d'arrivée (à appeler avant de valider la proposition)
	public Planification comparerAvecOrdreArrivee(LocalDate debut, LocalDate fin) {
		Planification ordreArrivee = new optimisateurDemandes()
				.comparerAvecOrdreArrivee(demandesConcurrentes(debut, fin));
		ordreArrivee.setDateDebut(debut);
		ordreArrivee.setDateFin(fin);
		return ordreArrivee;
	}

	// Approuve malgré le non-respect de l'effectif minimal (décision explicite du manager)
	public void confirmerDepassementEff(DemandeAbsence d) {
		if (d.getStatut() == StatutDemande.EN_ATTENTE && !joursSousEffectif(d).isEmpty()) {
			d.approuver(this);
		}
	}

	// La demande du manager va aux RH ; maladie, naissance et décès ne sont pas mis en concurrence
	private Map<DemandeAbsence, Equipe> demandesConcurrentes(LocalDate debut, LocalDate fin) {
		if (debut == null || fin == null || fin.isBefore(debut)) {
			throw new IllegalArgumentException("La période à optimiser est invalide");
		}
		Map<DemandeAbsence, Equipe> concurrentes = new HashMap<>();
		for (DemandeAbsence d : consulterDemandeEquipe()) {
			if (d.getStatut() == StatutDemande.EN_ATTENTE
					&& d.getEmploye().getRole() != Role.MANAGER
					&& !d.getType().estDeclaration()
					&& !d.getDateDebut().isAfter(fin)
					&& !d.getDateFin().isBefore(debut)) {
				concurrentes.put(d, equipe);
			}
		}
		return concurrentes;
	}
}
