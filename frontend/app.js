let token = localStorage.getItem('token') || null;
let currentUser = null;
let sse = null;
let calYear = 2027;
let calMonth = 7; // Juillet 2027 par défaut pour faciliter la démo

const $ = (id) => document.getElementById(id);

async function api(path, options = {}) {
  const headers = { ...(options.headers || {}) };
  if (token) headers['Authorization'] = `Bearer ${token}`;
  if (options.body && typeof options.body === 'object') {
    headers['Content-Type'] = 'application/json';
    options.body = JSON.stringify(options.body);
  }
  const res = await fetch(path, { ...options, headers });
  const text = await res.text();
  let data = {};
  try { data = text ? JSON.parse(text) : {}; } catch { data = { raw: text }; }
  if (!res.ok && res.status !== 409) {
    throw new Error(data.error || `Erreur HTTP ${res.status}`);
  }
  return { status: res.status, data };
}

function showToast(msg) {
  const div = document.createElement('div');
  div.className = 'toast';
  div.textContent = msg;
  $('toast-container').appendChild(div);
  setTimeout(() => div.remove(), 5000);
}

// --- LOGIN ---
document.querySelectorAll('.chip').forEach((btn) => {
  btn.addEventListener('click', () => {
    $('login-email').value = btn.dataset.email;
    $('login-password').value = '123456';
  });
});

$('login-form').addEventListener('submit', async (e) => {
  e.preventDefault();
  $('login-error').classList.add('hidden');
  try {
    const { data } = await api('/api/auth/login', {
      method: 'POST',
      body: { email: $('login-email').value, password: $('login-password').value }
    });
    token = data.token;
    localStorage.setItem('token', token);
    currentUser = data.user;
    enterApp();
  } catch (err) {
    $('login-error').textContent = err.message;
    $('login-error').classList.remove('hidden');
  }
});

$('logout-btn').addEventListener('click', async () => {
  try { await api('/api/auth/logout', { method: 'POST' }); } catch {}
  localStorage.removeItem('token');
  token = null;
  currentUser = null;
  if (sse) sse.close();
  $('app-view').classList.add('hidden');
  $('login-view').classList.remove('hidden');
});

async function bootstrap() {
  if (!token) return;
  try {
    const { data } = await api('/api/auth/me');
    currentUser = data;
    enterApp();
  } catch {
    localStorage.removeItem('token');
    token = null;
  }
}

function enterApp() {
  $('login-view').classList.add('hidden');
  $('app-view').classList.remove('hidden');
  $('user-role-badge').textContent = currentUser.role;
  $('user-subtitle').textContent = `${currentUser.prenom} ${currentUser.nom}` +
    (currentUser.equipeNom ? ` • Équipe ${currentUser.equipeNom}` : '');

  if (currentUser.soldeConge !== undefined) {
    $('solde-badge').textContent = `Solde CP : ${currentUser.soldeConge} j`;
    $('solde-badge').classList.remove('hidden');
  } else {
    $('solde-badge').classList.add('hidden');
  }

  buildNav();
  connectSse();
  loadNotifications();
}

function buildNav() {
  const role = currentUser.role;
  const items = [];
  if (role === 'EMPLOYE' || role === 'MANAGER') {
    items.push({ id: 'demandes', label: 'Mes demandes' });
  }
  if (role === 'MANAGER' || role === 'RESSOURCE_HUMAINE') {
    items.push({ id: 'validation', label: 'Validation demandes' });
  }
  if (role === 'MANAGER') {
    items.push({ id: 'optimisation', label: 'Optimisation' });
  }
  items.push({ id: 'calendrier', label: 'Calendrier' });
  if (role === 'MANAGER' || role === 'RESSOURCE_HUMAINE') {
    items.push({ id: 'statistiques', label: 'Statistiques' });
  }
  if (role === 'RESSOURCE_HUMAINE') {
    items.push({ id: 'rh', label: 'Gestion RH' });
    items.push({ id: 'historique', label: 'Journal actions' });
  }

  const nav = $('sidebar-nav');
  nav.innerHTML = '';
  items.forEach((it, idx) => {
    const btn = document.createElement('button');
    btn.className = 'nav-btn' + (idx === 0 ? ' active' : '');
    btn.textContent = it.label;
    btn.onclick = () => switchSection(it.id, it.label, btn);
    nav.appendChild(btn);
  });
  switchSection(items[0].id, items[0].label, nav.firstChild);
}

function switchSection(id, title, btn) {
  document.querySelectorAll('.nav-btn').forEach((b) => b.classList.remove('active'));
  if (btn) btn.classList.add('active');
  document.querySelectorAll('.page-section').forEach((s) => s.classList.add('hidden'));
  $(`sec-${id}`).classList.remove('hidden');
  $('page-title').textContent = title;

  if (id === 'demandes') loadMesDemandes();
  if (id === 'validation') loadValidation();
  if (id === 'calendrier') loadCalendrier();
  if (id === 'statistiques') loadStatistiques();
  if (id === 'rh') loadRhData();
  if (id === 'historique') loadHistorique();
}

// --- NOTIFICATIONS SSE ---
function connectSse() {
  if (sse) sse.close();
  sse = new EventSource(`/api/notifications/stream?token=${encodeURIComponent(token)}`);
  sse.addEventListener('notification', (e) => {
    const n = JSON.parse(e.data);
    showToast(n.message);
    loadNotifications();
  });
}

async function loadNotifications() {
  try {
    const { data } = await api('/api/notifications');
    const unread = data.filter((n) => !n.lu).length;
    $('notif-count').textContent = unread;
    $('notif-count').classList.toggle('hidden', unread === 0);
    $('notif-list').innerHTML = data.length === 0
      ? '<div class="notif-item muted">Aucune notification</div>'
      : data.map((n) => `
          <div class="notif-item ${n.lu ? '' : 'unread'}" onclick="markRead(${n.id})">
            <div>${n.message}</div>
            <div class="muted">${new Date(n.dateEnvoi).toLocaleString()}</div>
          </div>`).join('');
  } catch {}
}

window.markRead = async (id) => {
  await api(`/api/notifications/${id}/lire`, { method: 'POST' });
  loadNotifications();
};

$('notif-btn').addEventListener('click', () => $('notif-dropdown').classList.toggle('hidden'));
$('notif-read-all').addEventListener('click', async () => {
  await api('/api/notifications/lire-tout', { method: 'POST' });
  loadNotifications();
});

// --- MES DEMANDES ---
$('dem-type').addEventListener('change', () => {
  const decl = ['MALADIE', 'NAISSANCE', 'DECES'].includes($('dem-type').value);
  $('justif-box').classList.toggle('hidden', !decl);
  previewDemande();
});
['dem-debut', 'dem-fin', 'dem-justif-check', 'dem-justif-ref'].forEach((id) => {
  $(id).addEventListener('change', previewDemande);
});

async function previewDemande() {
  const debut = $('dem-debut').value;
  const fin = $('dem-fin').value;
  if (!debut || !fin) return;
  try {
    const { data } = await api('/api/demandes/calculer-duree', {
      method: 'POST',
      body: {
        type: $('dem-type').value,
        dateDebut: debut,
        dateFin: fin,
        justificatifFourni: $('dem-justif-check').checked,
        justificatifReference: $('dem-justif-ref').value
      }
    });
    const box = $('dem-preview');
    box.classList.remove('hidden');
    let html = `<strong>Durée calculée : ${data.nombreJours} jour(s) ouvré(s)</strong>`;
    if (data.conflits && data.conflits.length > 0) {
      html += `<div style="color:#fca5a5;margin-top:4px;">Conflits : ${data.conflits.join(' ; ')}</div>`;
    }
    if (data.joursSousEffectif && data.joursSousEffectif.length > 0) {
      html += `<div style="color:#fcd34d;margin-top:4px;">Attention sous-effectif les : ${data.joursSousEffectif.join(', ')}</div>`;
      if (data.datesAlternatives) {
        html += `<button type="button" class="btn btn-ghost btn-sm mt-16" onclick="appliquerAlt('${data.datesAlternatives.dateDebut}','${data.datesAlternatives.dateFin}')">
          Utiliser dates alternatives (${data.datesAlternatives.dateDebut} → ${data.datesAlternatives.dateFin})</button>`;
      }
    }
    box.innerHTML = html;
  } catch (err) {
    $('dem-preview').classList.remove('hidden');
    $('dem-preview').innerHTML = `<span style="color:#fca5a5">${err.message}</span>`;
  }
}

window.appliquerAlt = (d1, d2) => {
  $('dem-debut').value = d1;
  $('dem-fin').value = d2;
  previewDemande();
};

$('demande-form').addEventListener('submit', async (e) => {
  e.preventDefault();
  try {
    const { data } = await api('/api/demandes', {
      method: 'POST',
      body: {
        type: $('dem-type').value,
        dateDebut: $('dem-debut').value,
        dateFin: $('dem-fin').value,
        justificatifFourni: $('dem-justif-check').checked,
        justificatifReference: $('dem-justif-ref').value
      }
    });
    showToast('Demande enregistrée avec succès');
    $('demande-form').reset();
    $('justif-box').classList.add('hidden');
    $('dem-preview').classList.add('hidden');
    if (data.alerteEffectif) {
      showToast(`Alerte effectif minimal sur : ${data.alerteEffectif.join(', ')}`);
    }
    loadMesDemandes();
    refreshMe();
  } catch (err) {
    showToast(`Refus : ${err.message}`);
  }
});

async function refreshMe() {
  const { data } = await api('/api/auth/me');
  currentUser = data;
  if (currentUser.soldeConge !== undefined) {
    $('solde-badge').textContent = `Solde CP : ${currentUser.soldeConge} j`;
  }
}

async function loadMesDemandes() {
  const { data } = await api('/api/demandes');
  const mine = data.filter((d) => d.employeId === currentUser.id);
  $('mes-demandes-body').innerHTML = mine.map((d) => `
    <tr>
      <td>${d.typeLibelle}</td>
      <td>${d.dateDebut} → ${d.dateFin}</td>
      <td>${d.nombreJours} j</td>
      <td><span class="badge badge-${d.statut}">${d.statutLibelle}</span></td>
      <td>${(d.statut === 'EN_ATTENTE' || d.statut === 'APPROUVEE')
        ? `<button class="btn btn-danger btn-sm" onclick="annulerDemande(${d.id})">Annuler</button>`
        : '-'}</td>
    </tr>`).join('');
}

window.annulerDemande = async (id) => {
  await api(`/api/demandes/${id}/annuler`, { method: 'POST' });
  showToast('Demande annulée');
  loadMesDemandes();
  refreshMe();
};

// --- VALIDATION ---
async function loadValidation() {
  const { data } = await api('/api/demandes');
  $('validation-body').innerHTML = data.map((d) => {
    const canDecide = d.statut === 'EN_ATTENTE' && (
      (currentUser.role === 'MANAGER' && d.employeId !== currentUser.id) ||
      (currentUser.role === 'RESSOURCE_HUMAINE' && d.employeRole === 'MANAGER')
    );
    return `
      <tr>
        <td>${d.employeNom}</td>
        <td>${d.typeLibelle}</td>
        <td>${d.dateDebut} → ${d.dateFin}</td>
        <td>${d.nombreJours} j</td>
        <td>${d.justificatifReference ? d.justificatifReference : (d.aJustificatif ? 'Fourni' : '-')}</td>
        <td><span class="badge badge-${d.statut}">${d.statutLibelle}</span></td>
        <td>
          ${canDecide ? `
            <button class="btn btn-success btn-sm" onclick="approuverDemande(${d.id}, false)">Approuver</button>
            <button class="btn btn-danger btn-sm" onclick="refuserDemande(${d.id})">Refuser</button>
          ` : (d.employeId === currentUser.id && d.statut === 'EN_ATTENTE' ? '<span class="muted">Validation RH</span>' : '-')}
        </td>
      </tr>`;
  }).join('');
}

window.approuverDemande = async (id, confirm) => {
  const { status, data } = await api(`/api/demandes/${id}/approuver`, {
    method: 'POST',
    body: { confirmEffectif: confirm }
  });
  if (status === 409 && data.effectifAlert) {
    $('confirm-modal-msg').textContent = data.message;
    if (data.datesAlternatives) {
      $('confirm-modal-alt').textContent =
        `Dates alternatives proposées : ${data.datesAlternatives.dateDebut} → ${data.datesAlternatives.dateFin}`;
      $('confirm-modal-alt').classList.remove('hidden');
    } else {
      $('confirm-modal-alt').classList.add('hidden');
    }
    $('confirm-modal').classList.remove('hidden');
    $('confirm-modal-ok').onclick = async () => {
      $('confirm-modal').classList.add('hidden');
      await approuverDemande(id, true);
    };
    $('confirm-modal-cancel').onclick = () => $('confirm-modal').classList.add('hidden');
    return;
  }
  showToast('Demande approuvée');
  loadValidation();
};

window.refuserDemande = async (id) => {
  await api(`/api/demandes/${id}/refuser`, { method: 'POST' });
  showToast('Demande refusée');
  loadValidation();
};

// --- OPTIMISATION ---
$('opt-form').addEventListener('submit', async (e) => {
  e.preventDefault();
  const { data } = await api('/api/optimisation/generer', {
    method: 'POST',
    body: { dateDebut: $('opt-debut').value, dateFin: $('opt-fin').value }
  });
  $('opt-results').classList.remove('hidden');
  $('opt-valider-btn').classList.remove('hidden');

  const renderPlan = (plan, scoreId, accId, refId) => {
    $(scoreId).textContent = `Valeur totale : ${plan.valeurTotale}`;
    $(accId).innerHTML = plan.acceptees.map((d) =>
      `<li>✅ ${d.employeNom} (${d.nombreJours} j, score ${d.scorePriorite})</li>`).join('') || '<li class="muted">Aucune</li>';
    $(refId).innerHTML = plan.refusees.map((d) =>
      `<li>❌ ${d.employeNom} (${d.nombreJours} j, score ${d.scorePriorite})</li>`).join('') || '<li class="muted">Aucune</li>';
  };
  renderPlan(data.optimisee, 'opt-score-badge', 'opt-acc-list', 'opt-ref-list');
  renderPlan(data.ordreArrivee, 'fifo-score-badge', 'fifo-acc-list', 'fifo-ref-list');
});

$('opt-valider-btn').addEventListener('click', async () => {
  await api('/api/optimisation/valider', {
    method: 'POST',
    body: { dateDebut: $('opt-debut').value, dateFin: $('opt-fin').value }
  });
  showToast('Planification optimisée validée et appliquée !');
  $('opt-valider-btn').classList.add('hidden');
});

// --- CALENDRIER ---
$('cal-prev').addEventListener('click', () => {
  calMonth--;
  if (calMonth < 1) { calMonth = 12; calYear--; }
  loadCalendrier();
});
$('cal-next').addEventListener('click', () => {
  calMonth++;
  if (calMonth > 12) { calMonth = 1; calYear++; }
  loadCalendrier();
});
$('export-ics-btn').addEventListener('click', () => {
  window.open(`/api/export/ics?token=${encodeURIComponent(token)}`, '_blank');
});

async function loadCalendrier() {
  const { data } = await api('/api/calendrier');
  const moisNoms = ['', 'Janvier','Février','Mars','Avril','Mai','Juin','Juillet','Août','Septembre','Octobre','Novembre','Décembre'];
  $('cal-title').textContent = `${moisNoms[calMonth]} ${calYear}`;

  const grid = $('cal-grid');
  grid.innerHTML = ['Lun','Mar','Mer','Jeu','Ven','Sam','Dim'].map((d) => `<div class="cal-head">${d}</div>`).join('');

  const firstDay = new Date(calYear, calMonth - 1, 1);
  const offset = (firstDay.getDay() + 6) % 7;
  for (let i = 0; i < offset; i++) grid.innerHTML += '<div></div>';

  const daysInMonth = new Date(calYear, calMonth, 0).getDate();
  for (let day = 1; day <= daysInMonth; day++) {
    const iso = `${calYear}-${String(calMonth).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
    const dow = new Date(calYear, calMonth - 1, day).getDay();
    const isWeekend = dow === 0 || dow === 6;
    const ferie = data.joursFeries.find((jf) => jf.date === iso);
    const abs = data.absences.filter((a) => iso >= a.dateDebut && iso <= a.dateFin);

    grid.innerHTML += `
      <div class="cal-cell ${isWeekend ? 'weekend' : ''} ${ferie ? 'ferie' : ''}">
        <div class="cal-day-num">${day}</div>
        ${ferie ? `<div class="cal-ev cal-ev-ferie">🇹🇳 ${ferie.libelle}</div>` : ''}
        ${!isWeekend && !ferie ? abs.map((a) =>
          `<div class="cal-ev cal-ev-${a.statut}" title="${a.employeNom} - ${a.typeLibelle} (${a.statutLibelle})">
            ${a.employeNom.split(' ')[0]}: ${a.typeLibelle}
          </div>`).join('') : ''}
      </div>`;
  }
}

// --- STATISTIQUES ---
$('stat-refresh').addEventListener('click', loadStatistiques);

async function loadStatistiques() {
  try {
    const mois = $('stat-mois').value;
    const annee = $('stat-annee').value;
    const { data } = await api(`/api/statistiques?annee=${annee}&mois=${mois}`);

    $('stat-kpis').innerHTML = `
      <div class="kpi-card"><div class="kpi-label">Taux d'absentéisme</div><div class="kpi-value">${data.tauxAbsenteismeGlobal}%</div></div>
      <div class="kpi-card"><div class="kpi-label">Jours d'absence (${mois}/${annee})</div><div class="kpi-value">${data.totalJoursAbsence} j</div></div>
      <div class="kpi-card"><div class="kpi-label">Taux d'acceptation</div><div class="kpi-value">${data.tauxAcceptation}%</div></div>
      <div class="kpi-card"><div class="kpi-label">Conflits détectés</div><div class="kpi-value">${data.conflitsDetectes}</div></div>
    `;

    const maxType = Math.max(1, ...Object.values(data.parType));
    $('stat-par-type').innerHTML = Object.entries(data.parType).map(([k, v]) => `
      <div class="bar-row">
        <div class="bar-label">${k}</div>
        <div class="bar-track"><div class="bar-fill" style="width:${(v * 100) / maxType}%"></div></div>
        <div>${v} j</div>
      </div>`).join('');

    $('stat-par-equipe').innerHTML = data.parEquipe.map((eq) => `
      <div class="bar-row">
        <div class="bar-label">${eq.equipeNom}</div>
        <div class="bar-track"><div class="bar-fill" style="width:${Math.min(100, eq.tauxAbsenteisme)}%"></div></div>
        <div>${eq.joursAbsence} j (${eq.tauxAbsenteisme}%)</div>
      </div>`).join('');

    $('stat-soldes-body').innerHTML = data.soldes.map((s) =>
      `<tr><td>${s.nom}</td><td>${s.equipe}</td><td>${s.soldeConge} j</td></tr>`).join('');
  } catch (err) {
    showToast(`Erreur statistiques : ${err.message}`);
  }
}

// --- GESTION RH ---
async function loadRhData() {
  const [eqRes, jfRes, empRes] = await Promise.all([
    api('/api/equipes'), api('/api/jours-feries'), api('/api/employes')
  ]);

  $('equipes-body').innerHTML = eqRes.data.map((eq) => `
    <tr>
      <td>${eq.nom}</td><td>${eq.effectifMinimal}</td><td>${eq.nbMembres}</td>
      <td><button class="btn btn-danger btn-sm" onclick="deleteEquipe(${eq.id})">Supprimer</button></td>
    </tr>`).join('');

  $('emp-equipe').innerHTML = `<option value="">Sans équipe</option>` +
    eqRes.data.map((eq) => `<option value="${eq.id}">${eq.nom}</option>`).join('');

  $('feries-body').innerHTML = jfRes.data.map((jf) => `
    <tr>
      <td>${jf.date}</td><td>${jf.libelle}</td>
      <td><button class="btn btn-danger btn-sm" onclick="deleteFerie(${jf.id})">Supprimer</button></td>
    </tr>`).join('');

  $('employes-body').innerHTML = empRes.data.map((u) => `
    <tr>
      <td>${u.prenom} ${u.nom}</td><td>${u.email}</td><td>${u.role}</td>
      <td>${u.equipeNom || '-'}</td><td>${u.anciennete ?? '-'}</td><td>${u.soldeConge ?? '-'}</td>
      <td>
        ${u.soldeConge !== undefined ? `<button class="btn btn-ghost btn-sm" onclick="editSolde(${u.id}, '${u.nom}', '${u.prenom}', '${u.email}', '${u.matricule}', ${u.anciennete}, ${u.soldeConge}, '${u.role}', ${u.equipeId || 'null'})">Solde</button>` : ''}
        <button class="btn btn-danger btn-sm" onclick="deleteEmploye(${u.id})">Suppr.</button>
      </td>
    </tr>`).join('');
}

$('equipe-form').addEventListener('submit', async (e) => {
  e.preventDefault();
  await api('/api/equipes', { method: 'POST', body: { nom: $('eq-nom').value, effectifMinimal: Number($('eq-eff').value) } });
  $('equipe-form').reset();
  loadRhData();
});

$('ferie-form').addEventListener('submit', async (e) => {
  e.preventDefault();
  await api('/api/jours-feries', { method: 'POST', body: { date: $('jf-date').value, libelle: $('jf-libelle').value } });
  $('ferie-form').reset();
  loadRhData();
});

$('employe-form').addEventListener('submit', async (e) => {
  e.preventDefault();
  await api('/api/employes', {
    method: 'POST',
    body: {
      nom: $('emp-nom').value, prenom: $('emp-prenom').value, email: $('emp-email').value,
      password: $('emp-pass').value, matricule: $('emp-mat').value,
      anciennete: Number($('emp-anc').value), soldeConge: Number($('emp-solde').value),
      role: $('emp-role').value, equipeId: $('emp-equipe').value ? Number($('emp-equipe').value) : null
    }
  });
  $('employe-form').reset();
  loadRhData();
});

window.deleteEquipe = async (id) => { await api(`/api/equipes/${id}`, { method: 'DELETE' }); loadRhData(); };
window.deleteFerie = async (id) => { await api(`/api/jours-feries/${id}`, { method: 'DELETE' }); loadRhData(); };
window.deleteEmploye = async (id) => { await api(`/api/employes/${id}`, { method: 'DELETE' }); loadRhData(); };
window.editSolde = async (id, nom, prenom, email, matricule, anc, solde, role, eqId) => {
  const val = prompt(`Nouveau solde de congé pour ${prenom} ${nom} :`, solde);
  if (val === null) return;
  await api(`/api/employes/${id}`, {
    method: 'PUT',
    body: { nom, prenom, email, matricule, anciennete: anc, soldeConge: Number(val), role, equipeId: eqId }
  });
  loadRhData();
};

// --- HISTORIQUE ---
$('hist-refresh').addEventListener('click', loadHistorique);

async function loadHistorique() {
  const empRes = await api('/api/employes');
  const select = $('hist-filter-emp');
  const current = select.value;
  select.innerHTML = `<option value="">Tous les utilisateurs</option>` +
    empRes.data.map((u) => `<option value="${u.id}">${u.prenom} ${u.nom}</option>`).join('');
  select.value = current;

  const q = current ? `?employeId=${current}` : '';
  const { data } = await api(`/api/historique${q}`);
  $('historique-body').innerHTML = data.map((h) => `
    <tr>
      <td>${new Date(h.dateAction).toLocaleString()}</td>
      <td>${h.utilisateur}</td>
      <td><code>${h.action}</code></td>
      <td>${h.description}</td>
    </tr>`).join('');
}

bootstrap();
