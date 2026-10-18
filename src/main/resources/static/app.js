/* UA-GDAS browser client. All authorization and submission rules also run in Java. */
let me = null;
let csrf = null;
let programs = [];
let currentApp = null;
let dirty = false;
const view = document.querySelector('#view');
const nav = document.querySelector('#nav');
const notice = document.querySelector('#notice');
const esc = value => String(value ?? '').replace(/[&<>"']/g, c => ({
  '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
}[c]));

function say(message) { notice.textContent = message; }
async function token() { csrf = await (await fetch('/api/csrf')).json(); }
async function response(result) {
  if (!result.ok) {
    let error;
    try { error = await result.json(); } catch { /* Use the status below. */ }
    throw Error([error?.message || `Request failed (${result.status}). Check your login and permissions.`,
      ...(error?.errors || [])].join('\n'));
  }
  const text = await result.text();
  return text ? JSON.parse(text) : null;
}
async function api(path, method = 'GET', data) {
  if (!csrf) await token();
  return response(await fetch(path, {
    method, headers: { 'Content-Type': 'application/json', [csrf.header]: csrf.token },
    body: data === undefined ? undefined : JSON.stringify(data)
  }));
}
async function multipart(path, data) {
  if (!csrf) await token();
  return response(await fetch(path, { method: 'POST', headers: { [csrf.header]: csrf.token }, body: data }));
}
function button(text, action, where = view, secondary = false) {
  const b = document.createElement('button');
  b.type = 'button'; b.textContent = text;
  if (secondary) b.className = 'secondary';
  b.onclick = async () => {
    b.disabled = true;
    try { await action(); } catch (error) { say(error.message); }
    finally { b.disabled = false; }
  };
  where.append(b); return b;
}
async function navigate(action) {
  if (dirty && !confirm('Leave this page and discard unsaved edits?')) return;
  dirty = false; say(''); await action();
}
function field(name, label, value = '', type = 'text', required = false, max = 300) {
  return `<label>${esc(label)}<input name="${esc(name)}" type="${type}" value="${esc(value)}" ${required ? 'required' : ''} maxlength="${max}" ${type === 'number' ? 'step="any"' : ''}></label>`;
}
function select(name, label, options, value, blank = false) {
  const all = blank ? ['', ...options] : options;
  return `<label>${esc(label)}<select name="${esc(name)}">${all.map(x => `<option value="${esc(x)}" ${String(x) === String(value ?? '') ? 'selected' : ''}>${esc(x || 'Choose…')}</option>`).join('')}</select></label>`;
}
function area(name, label, value = '', max = 4000) {
  return `<label>${esc(label)}<textarea name="${esc(name)}" maxlength="${max}">${esc(value)}</textarea></label>`;
}
function form(html, submitText, action, where = view) {
  const f = document.createElement('form'); f.innerHTML = html;
  const b = document.createElement('button'); b.type = 'submit'; b.textContent = submitText; f.append(b);
  f.onsubmit = async event => {
    event.preventDefault(); b.disabled = true;
    try { await action(Object.fromEntries(new FormData(f)), f); }
    catch (error) { say(error.message); }
    finally { b.disabled = false; }
  };
  where.append(f); return f;
}
function heading(title, subtitle) {
  view.innerHTML = `<h1>${esc(title)}</h1><p class="muted">${esc(subtitle)}</p>`;
}
function panel(title, html = '') {
  const section = document.createElement('section'); section.className = 'card';
  section.innerHTML = `<h2>${esc(title)}</h2>${html}`; view.append(section); return section;
}
function navigation() {
  nav.replaceChildren();
  if (!me) {
    button('Sign in', () => navigate(login), nav);
    button('Create account', () => navigate(register), nav, true);
    button('Reference portal', () => navigate(referenceAccess), nav, true);
    return;
  }
  button('Programs', () => navigate(catalog), nav, true);
  if (['ADMIN', 'APPLICANT', 'ADVISOR', 'REVIEWER'].includes(me.role)) {
    button('Applications', () => navigate(applications), nav, true);
  }
  button('Change password', () => navigate(recover), nav, true);
  if (me.role === 'ADMIN') button('Users', () => navigate(users), nav, true);
  button('Reference portal', () => navigate(referenceAccess), nav, true);
  button('Sign out', () => navigate(async () => {
    await api('/logout', 'POST'); me = null; await token(); navigation(); login();
  }), nav);
}
function login() {
  heading('Your next chapter starts here.', 'Sign in to browse programs and manage your application. New accounts require administrator approval.');
  form(field('username', 'Username', '', 'text', true, 80) + field('password', 'Password', '', 'password', true, 72), 'Sign in', async data => {
    await token();
    const result = await fetch('/login', {
      method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded', [csrf.header]: csrf.token },
      body: new URLSearchParams(data)
    });
    if (!result.ok) throw Error('Unable to sign in. Check your credentials, account approval, or lockout.');
    await token(); me = await api('/api/me'); say(''); navigation(); await catalog();
  });
  button('Create account', register);
  button('Recover / change password', recover, view, true);
  button('I am submitting a reference', referenceAccess, view, true);
}
function register() {
  heading('Create your account', 'Use fictional data for this course prototype. Passwords need at least 12 characters.');
  const fields = [
    ['username', 'Username'], ['password', 'Password', 'password'], ['first_name', 'First name'],
    ['last_name', 'Last name'], ['email', 'Email', 'email'], ['phone', 'Phone'], ['net_id', 'NetID (if applicable)'],
    ['question1', 'Security question 1'], ['answer1', 'Answer 1', 'password'],
    ['question2', 'Security question 2'], ['answer2', 'Answer 2', 'password']
  ];
  form('<div class="fields">' + fields.map(([n, l, t]) => field(n, l, '', t || 'text', n !== 'net_id', t === 'password' ? 72 : 200)).join('') + '</div>', 'Request account', async data => {
    await api('/api/register', 'POST', data); login(); say('Account created. Ask the administrator to approve it before signing in.');
  });
}
function recover() {
  heading('Change password', 'Answer your two original security questions. Successful changes sign out existing sessions. Five failed recovery attempts require an administrator unlock.');
  form(field('username', 'Username', me?.username || '', 'text', true, 80) +
    field('answer1', me?.question1 || 'Answer to security question 1', '', 'password', true, 72) +
    field('answer2', me?.question2 || 'Answer to security question 2', '', 'password', true, 72) +
    field('password', 'New password (12+ characters)', '', 'password', true, 72), 'Change password', async data => {
    await api('/api/recover', 'POST', data); me = null; await token(); navigation(); login(); say('Password changed. Sign in with the new password.');
  });
}
async function catalog() {
  programs = await api('/api/programs');
  heading('Find your graduate program', 'Explore emulated programs, campus/term offerings, requirements and deadlines.');
  if (['ADMIN', 'ADVISOR'].includes(me.role)) button('Add program', () => editProgram({ offerings: [{ campus: 'Main', term: '' }] }));
  const grid = document.createElement('div'); grid.className = 'grid'; view.append(grid);
  for (const program of programs) {
    const card = document.createElement('article'); card.className = 'card';
    card.innerHTML = `<span class="tag">${esc(program.level)}</span><h2>${esc(program.name)}</h2>
      <p>${esc(program.description)}</p><p><strong>${esc(program.college)}</strong></p>
      <p>${esc(program.requirements)}</p><p>Deadline: ${esc(program.deadline)} · Fee: $${esc(program.fee)}</p>
      <p>${esc(program.contact)}</p>`;
    grid.append(card);
    if (me.role === 'APPLICANT') {
      const choices = program.offerings.map((o, i) => `<option value="${i}">${esc(o.campus)} · ${esc(o.term)}</option>`).join('');
      form(`<label>Campus and term<select name="offering">${choices}</select></label>`, 'Start application', async data => {
        const offering = program.offerings[Number(data.offering)];
        const app = await api('/api/applications', 'POST', { program_id: String(program.id), ...offering });
        renderEditor(app); say('Draft created. Complete and save the form, then upload its documents.');
      }, card);
    } else {
      card.insertAdjacentHTML('beforeend', `<p>${program.offerings.map(o => esc(`${o.campus} · ${o.term}`)).join('<br>')}</p>`);
    }
    if (program.can_manage) button('Edit program', () => editProgram(program), card, true);
    if (me.role === 'ADMIN') button('Assign advisors', () => advisorAssignments(program), card, true);
  }
}
function editProgram(program) {
  heading(program.id ? 'Edit program' : 'Add program', 'One offering per line: Campus | Term. Existing applications retain their saved program requirements.');
  const offeringText = program.offerings.map(o => `${o.campus} | ${o.term}`).join('\n');
  form('<div class="fields">' + field('name', 'Program name', program.name, 'text', true, 200) +
    select('level', 'Degree level', ['Masters', 'Doctorate'], program.level) +
    field('college', 'College', program.college, 'text', true, 200) +
    field('deadline', 'Application deadline', program.deadline, 'date', true) +
    field('fee', 'Application fee', program.fee ?? 0, 'number', true) +
    field('contact', 'Contact information', program.contact, 'text', true, 200) + '</div>' +
    area('offerings', 'Campus and term offerings (Main, Online or Distance)', offeringText) +
    area('description', 'Description', program.description) + area('requirements', 'Requirements', program.requirements) +
    area('questions', 'Required supplemental questions (one per line, at most 20)', program.questions), 'Save program', async data => {
    const offerings = data.offerings.split('\n').filter(line => line.trim()).map(line => {
      const parts = line.split('|').map(x => x.trim());
      if (parts.length !== 2) throw Error('Each offering must use Campus | Term.');
      return { campus: parts[0], term: parts[1] };
    });
    await api('/api/programs', 'POST', { ...data, id: program.id ?? '', offerings });
    dirty = false; await catalog(); say('Program saved.');
  }).addEventListener('input', () => { dirty = true; });
}
async function advisorAssignments(program) {
  const [accounts, assigned] = await Promise.all([api('/api/users'), api(`/api/programs/${program.id}/advisors`)]);
  heading('Advisors · ' + program.name, 'Only assigned advisors can access this program’s applications and edit its requirements.');
  for (const advisor of accounts.filter(a => a.role === 'ADVISOR' && a.approved)) {
    const exists = assigned.some(a => a.id === advisor.id);
    const card = panel(`${advisor.first_name} ${advisor.last_name} (${advisor.username})`, `<p>${exists ? 'Assigned' : 'Not assigned'}</p>`);
    button(exists ? 'Remove assignment' : 'Assign advisor', async () => {
      await api(`/api/programs/${program.id}/advisors`, 'POST', { account_id: String(advisor.id), assigned: String(!exists) });
      await advisorAssignments(program);
    }, card);
  }
  if (!accounts.some(a => a.role === 'ADVISOR' && a.approved)) say('Create and approve a user with role ADVISOR through Users first.');
}
async function applications() {
  const list = await api('/api/applications');
  heading('Applications', me.role === 'APPLICANT' ? 'Your saved drafts, submitted applications and updates.' : 'Applications within your assigned permissions.');
  if (!list.length) view.insertAdjacentHTML('beforeend', '<p>No applications are available.</p>');
  for (const app of list) {
    const card = panel(`${app.program_name} · #${app.id}`, `<span class="tag">${esc(app.status)}</span><span class="tag">${esc(app.decision)}</span>
      <p>${esc(app.campus)} · ${esc(app.term)}</p><p>Saved: ${esc(app.updated_at)}<br>Submitted: ${esc(app.submitted_at || 'Not submitted')}</p>`);
    button(app.can_edit ? 'Open application' : 'View application', () => openApplication(app.id), card);
    button('Status messages', () => messages(app.id), card, true);
  }
}
async function openApplication(id) { dirty = false; renderEditor(await api(`/api/applications/${id}`)); }
function ensureSaved() { if (dirty) throw Error('Save your form changes before uploading files, making payment, or requesting recommendations.'); }
function capture() {
  const formElement = document.querySelector('#application-form');
  if (!formElement) return;
  const data = Object.fromEntries(new FormData(formElement));
  const details = { ...currentApp.details };
  for (const [key, value] of Object.entries(data)) if (key.startsWith('details.')) details[key.slice(8)] = value;
  const questions = currentApp.program.questions.split('\n').filter(line => line.trim());
  details.supplemental_answers = questions.map((_, i) => data[`answer.${i}`] || '');
  currentApp.details = details;
  for (const [kind, keys] of [['education', ['degree_name', 'university', 'degree_type', 'credits', 'start_date', 'end_date', 'gpa']],
    ['references', ['full_name', 'title', 'affiliation', 'email', 'phone']]]) {
    currentApp[kind] = currentApp[kind].map((row, index) => {
      const copy = { ...row };
      for (const key of keys) copy[key] = data[`${kind}.${index}.${key}`] ?? row[key] ?? '';
      return copy;
    });
  }
  const selected = currentApp.program.offerings[Number(data.offering)];
  if (selected) { currentApp.campus = selected.campus; currentApp.term = selected.term; }
}
function renderEditor(app) {
  currentApp = app;
  const canEdit = app.can_edit;
  const d = app.details;
  heading(`${app.program.name} · Application #${app.id}`, `${app.status} · ${app.decision} · Form version ${app.version}. ${canEdit ? 'Save your changes before using the document, payment or recommendation controls.' : 'This application is read-only for your account.'}`);
  const info = panel('Application requirements', `<p>${esc(app.program.requirements)}</p><p>Deadline: ${esc(app.program.deadline)} · Application fee: $${esc(app.program.fee)}</p>
    <p>Submitted: ${esc(app.submitted_at || 'Not submitted')}</p>`);
  button('Status messages', () => navigate(() => messages(app.id)), info, true);
  const offerOptions = app.program.offerings.map((o, index) => `<option value="${index}" ${o.campus === app.campus && o.term === app.term ? 'selected' : ''}>${esc(o.campus)} · ${esc(o.term)}</option>`).join('');
  const personal = [
    ['full_name', 'Full name'], ['pronoun', 'Preferred pronoun (optional)'], ['mailing_address', 'Mailing address'],
    ['email', 'Email', 'email'], ['phone', 'Phone'], ['date_of_birth', 'Date of birth', 'date'],
    ['citizenship', 'Citizenship'], ['country_of_birth', 'Country of birth'], ['residence', 'Legal residence country'],
    ['visa', 'Visa (if applicable)'], ['prior_ua', 'Previous UA affiliation (if applicable)']
  ];
  let html = `<fieldset ${canEdit ? '' : 'disabled'}><legend>Application form</legend><label>Campus and term<select name="offering">${offerOptions}</select></label><h2>Personal information</h2><div class="fields">` +
    personal.map(([key, label, type]) => field('details.' + key, label, d[key], type || 'text')).join('') +
    select('details.military', 'US military affiliation', ['Yes', 'No'], d.military, true) +
    select('details.tuition', 'Resident tuition eligible', ['Yes', 'No'], d.tuition, true) +
    select('details.ethnicity', 'Ethnicity', ['Caucasian', 'Hispanic', 'Black', 'European', 'Asian', 'Indian', 'American Indian', 'Arabic/Middle Eastern', 'Other'], d.ethnicity, true) +
    select('details.international', 'International applicant', ['Yes', 'No'], d.international, true) + '</div><h2>Education history</h2><p>GPA uses a 0–4 scale in this prototype. Completion may be an expected future date. Upload a transcript for each saved education record.</p>';
  app.education.forEach((row, i) => {
    html += `<section class="repeat-row"><h3>Education ${i + 1}</h3><div class="fields">` +
      [['degree_name', 'Degree name'], ['university', 'University'], ['degree_type', 'Degree type'], ['credits', 'Total credits', 'number'],
        ['start_date', 'Date degree started', 'date'], ['end_date', 'Date received / expected', 'date'], ['gpa', 'Cumulative GPA (0–4)', 'number']]
        .map(([key, label, type]) => field(`education.${i}.${key}`, label, row[key], type || 'text', false, 200)).join('') +
      `</div>${canEdit ? `<button type="button" class="secondary" data-remove-education="${i}">Remove education ${i + 1}</button>` : ''}</section>`;
  });
  html += `${canEdit ? '<button type="button" class="secondary" id="add-education">Add education</button>' : ''}<h2>References</h2><p>Provide at least three distinct references. You can see receipt status, but their letters remain confidential.</p>`;
  app.references.forEach((row, i) => {
    html += `<section class="repeat-row"><h3>Reference ${i + 1} ${row.received ? '· Letter received' : ''}</h3><div class="fields">` +
      [['full_name', 'Full name'], ['title', 'Title'], ['affiliation', 'Affiliation'], ['email', 'Email', 'email'], ['phone', 'Phone']]
        .map(([key, label, type]) => field(`references.${i}.${key}`, label, row[key], type || 'text', false, 200)).join('') +
      `</div>${canEdit && !row.received ? `<button type="button" class="secondary" data-remove-reference="${i}">Remove reference ${i + 1}</button>` : ''}</section>`;
  });
  html += `${canEdit ? '<button type="button" class="secondary" id="add-reference">Add reference</button>' : ''}<h2>Statement and supplemental questions</h2>` +
    area('details.statement', 'Personal statement (or upload a statement file below)', d.statement) + '<div class="fields">' +
    select('details.sponsor', 'Do you have a program sponsor?', ['Yes', 'No'], d.sponsor, true) +
    select('details.ta_ra', 'Do you have TA or RA experience?', ['Yes', 'No'], d.ta_ra, true) +
    select('details.funding', 'Do you require funding?', ['Yes', 'No'], d.funding, true) +
    select('details.scholarship_sufficient', 'If funding is needed, is a tuition scholarship sufficient?', ['Yes', 'No'], d.scholarship_sufficient, true) + '</div>' +
    area('details.sponsor_details', 'If sponsored: sponsor name and contact information', d.sponsor_details) +
    area('details.ta_ra_details', 'If TA/RA experience: program and location', d.ta_ra_details) +
    '<div class="fields">' + field('details.english_test_date', 'International applicants: English proficiency test month', d.english_test_date, 'month') +
    field('details.english_score', 'International applicants: English proficiency score', d.english_score) + '</div>';
  app.program.questions.split('\n').filter(line => line.trim()).forEach((question, i) => {
    html += area(`answer.${i}`, question, d.supplemental_answers?.[i]);
  });
  if (d.degree || d.references || d.education_history || d.supplemental) {
    html += `<details><summary>Previous-version notes (retained)</summary><p>Re-enter the relevant information into structured education, references and supplemental fields above. Original text remains stored.</p><pre>${esc(JSON.stringify({ degree: d.degree, university: d.university, degree_type: d.degree_type, credits: d.credits, degree_start: d.degree_start, degree_received: d.degree_received, gpa: d.gpa, references: d.references, education_history: d.education_history, supplemental: d.supplemental }, null, 2))}</pre></details>`;
  }
  html += '</fieldset>';
  const f = form(html, canEdit ? 'Save application' : 'Read-only application', async () => {
    capture();
    const updated = await api(`/api/applications/${app.id}`, 'POST', {
      version: app.version, campus: currentApp.campus, term: currentApp.term,
      details: currentApp.details, education: currentApp.education, references: currentApp.references
    });
    dirty = false; renderEditor(updated); say('Application saved.');
  });
  f.id = 'application-form';
  if (!canEdit) f.querySelector('button[type="submit"]').remove();
  f.addEventListener('input', () => { dirty = true; });
  const rerender = () => { renderEditor(currentApp); dirty = true; };
  f.querySelector('#add-education')?.addEventListener('click', () => { capture(); currentApp.education.push({}); rerender(); });
  f.querySelector('#add-reference')?.addEventListener('click', () => { capture(); currentApp.references.push({}); rerender(); });
  f.querySelectorAll('[data-remove-education]').forEach(b => b.addEventListener('click', () => {
    if (!confirm('Remove this education record and its linked transcript when you save?')) return;
    capture(); currentApp.education.splice(Number(b.dataset.removeEducation), 1); rerender();
  }));
  f.querySelectorAll('[data-remove-reference]').forEach(b => b.addEventListener('click', () => {
    capture(); currentApp.references.splice(Number(b.dataset.removeReference), 1); rerender();
  }));
  renderDocuments(app);
  renderPayment(app);
  renderInvitations(app);
  const checklist = panel('Submission checklist', app.validation.length
    ? '<ul>' + app.validation.map(error => `<li>${esc(error)}</li>`).join('') + '</ul>'
    : '<p>All required items are complete.</p>');
  if (canEdit && app.status === 'IN_PROCESS') button('Submit application', async () => {
    ensureSaved();
    if (!confirm('Submit this application? Your submission date will be recorded.')) return;
    const updated = await api(`/api/applications/${app.id}/submit`, 'POST', { version: app.version });
    dirty = false; renderEditor(updated); say('Application submitted successfully.');
  }, checklist);
  if (app.can_view_letters) button('View confidential recommendations', () => navigate(() => letters(app.id)), view, true);
}
function renderDocuments(app) {
  const section = panel('Documents', '<p>PDF, DOC or DOCX; up to 10 MB per file. Downloaded files are attachments. Save education rows before uploading their transcripts.</p>');
  for (const doc of app.documents) {
    const row = document.createElement('p');
    const link = document.createElement('a');
    link.href = `/api/applications/${app.id}/documents/${doc.id}`; link.textContent = `${doc.category}: ${doc.file_name} (${Math.ceil(doc.size_bytes / 1024)} KB)`;
    row.append(link); section.append(row);
    if (app.can_edit && app.status === 'IN_PROCESS') button('Delete ' + doc.file_name, async () => {
      ensureSaved(); if (!confirm('Delete this uploaded document?')) return;
      renderEditor(await api(`/api/applications/${app.id}/documents/${doc.id}`, 'DELETE', { version: app.version }));
      say('Document deleted.');
    }, row, true);
  }
  if (!app.can_edit) return;
  const choices = '<option value="">Not a transcript</option>' + app.education.filter(e => e.id).map(e => `<option value="${e.id}">${esc(e.degree_name || 'Degree')} · ${esc(e.university)}</option>`).join('');
  form(select('category', 'Document type', ['TRANSCRIPT', 'CV', 'STATEMENT', 'ENGLISH_PROOF', 'OTHER'], 'CV') +
    `<label>For transcripts: education record<select name="education_id">${choices}</select></label><label>Document<input type="file" name="file" accept=".pdf,.doc,.docx" required></label>`, 'Upload / replace document', async (_, f) => {
    ensureSaved(); const data = new FormData(f); data.set('version', app.version);
    if (!data.get('education_id')) data.delete('education_id');
    const updated = await multipart(`/api/applications/${app.id}/documents`, data);
    renderEditor(updated); say('Document uploaded.');
  }, section);
}
function renderPayment(app) {
  const section = panel('Application fee simulation', `<p>Amount: $${esc(app.program.fee)} · Status: ${esc(app.payment_status)}</p>
    ${app.payment_receipt ? `<p>Receipt: ${esc(app.payment_receipt)} · Recorded amount: $${esc(app.payment_amount)}</p>` : ''}<p>No actual money is charged. Do not enter card or bank information.</p>`);
  if (app.can_edit && app.payment_status !== 'SIMULATED_PAID') button('Record simulated payment', async () => {
    ensureSaved(); if (!confirm('Confirm this is a course simulation. No money will be charged.')) return;
    renderEditor(await api(`/api/applications/${app.id}/payment`, 'POST', { version: app.version, confirm_simulation: true }));
    say('Simulated payment recorded. No money was charged.');
  }, section);
}
function renderInvitations(app) {
  const section = panel('Recommendation requests', '<p>Applicants request invitations here. An administrator or assigned advisor can retrieve the one-time simulated email for local testing. No email is sent. Reissuing revokes the previous code.</p>');
  for (const reference of app.references.filter(r => r.id)) {
    const row = document.createElement('p'); row.textContent = `${reference.full_name} · ${reference.email} · ${reference.received ? 'Received' : 'Not received'}`;
    section.append(row);
    if (app.can_edit && !reference.received) button('Request invitation for ' + reference.full_name, async () => {
      ensureSaved();
      const result = await api(`/api/applications/${app.id}/invitations`, 'POST', { version: app.version, reference_id: reference.id });
      await openApplication(app.id); say(result.message);
    }, row, true);
  }
  if (['ADMIN', 'ADVISOR'].includes(me.role)) button('Open one-time simulated email previews', async () => {
    ensureSaved();
    const previews = await api(`/api/applications/${app.id}/invitation-preview`, 'POST', {});
    say(previews.length ? previews.map(credentials => `SIMULATED EMAIL TO: ${credentials.recipient}\nReference portal: ${location.origin}/#reference\nLogin name: ${credentials.login_name}\nAuthorization code: ${credentials.authorization_code}\nExpires: ${credentials.expires}. Copy now; this preview is shown once.`).join('\n\n') : 'No pending simulated emails. Request or reissue an invitation first. Previews are held in memory and cleared on server restart.');
  }, section, true);
}
async function messages(id) {
  const list = await api(`/api/applications/${id}/messages`);
  heading('Application messages · #' + id, 'Status updates and applicant-visible messages.');
  for (const message of list) panel(message.created_at, `<p>${esc(message.body)}</p>`);
  if (['ADMIN', 'ADVISOR'].includes(me.role)) form(area('body', 'Message to applicant'), 'Send in-app message', async data => {
    await api(`/api/applications/${id}/messages`, 'POST', data); await messages(id); say('Message saved. No email was sent.');
  });
  button('Back to application', () => openApplication(id), view, true);
}
async function letters(id) {
  const list = await api(`/api/applications/${id}/letters`);
  heading('Confidential recommendations · #' + id, 'Only authorized staff can read these letters. Applicants cannot access this page or its API.');
  for (const letter of list) {
    const section = panel(letter.email, `<p>Received: ${esc(letter.submitted_at)}</p>`);
    const link = document.createElement('a'); link.href = `/api/applications/${id}/letters/${letter.id}`;
    link.textContent = letter.file_name || 'Download text recommendation'; section.append(link);
  }
  if (!list.length) view.insertAdjacentHTML('beforeend', '<p>No letters have been received.</p>');
  button('Back to application', () => openApplication(id), view, true);
}
function referenceAccess() {
  heading('Submit a confidential recommendation', 'Use the login name and authorization code from your invitation. You do not need an applicant account and cannot view application records.');
  form(field('login_name', 'System-assigned reference login', '', 'text', true, 80) +
    field('authorization_code', 'Authorization code', '', 'password', true, 100), 'Verify invitation', async data => {
    await api('/api/reference/access', 'POST', data);
    heading('Your recommendation', 'Enter a letter OR upload one PDF/DOC/DOCX file (10 MB maximum). Submission is final and the invitation can be used only once.');
    form(area('letter_text', 'Type your recommendation (maximum 20000 characters)', '', 20000) +
      '<label>Or upload your recommendation<input name="file" type="file" accept=".pdf,.doc,.docx"></label>', 'Submit confidential recommendation', async (_, f) => {
      if (!confirm('Submit this recommendation? You cannot edit it after submission.')) return;
      const body = new FormData(f);
      if (!body.get('file')?.size) body.delete('file');
      await multipart('/api/reference/letter', body);
      heading('Thank you.', 'Your confidential recommendation was received. The invitation has been used and is no longer valid.'); say('');
    });
  });
}
async function users() {
  const list = await api('/api/users');
  heading('User administration', 'Approve accounts, edit profiles and manage roles. Role, approval and password changes invalidate existing sessions.');
  for (const user of list) {
    const section = panel(`${user.first_name} ${user.last_name} (${user.username})`, `<p>${user.approved ? 'Enabled' : 'Pending approval'} · ${esc(user.role)} · Failed logins: ${user.failures}</p>`);
    button('Manage user', () => editUser(user), section);
  }
}
function editUser(user) {
  heading('Manage ' + user.username, 'Create advisor accounts here, then assign their programs from the Programs page.');
  form('<div class="fields">' + field('first_name', 'First name', user.first_name, 'text', true, 100) +
    field('last_name', 'Last name', user.last_name, 'text', true, 100) + field('email', 'Email', user.email, 'email', true, 200) +
    field('phone', 'Phone', user.phone, 'text', true, 40) + field('net_id', 'NetID', user.net_id, 'text', false, 80) +
    select('role', 'Role', ['APPLICANT', 'ADMIN', 'ADVISOR', 'REVIEWER', 'IT', 'REFERENCE'], user.role) +
    select('approved', 'Account approved', ['false', 'true'], String(user.approved)) +
    select('unlock', 'Reset login and recovery lockout', ['false', 'true'], 'false') +
    field('password', 'Optional new password (12+ characters)', '', 'password', false, 72) + '</div>', 'Save user', async data => {
    await api('/api/users/' + user.id, 'POST', data);
    if (user.id === me.id && data.password) { me = null; await token(); navigation(); login(); say('Password changed. Sign in again.'); }
    else { await users(); say('User updated.'); }
  });
}
window.addEventListener('beforeunload', event => { if (dirty) { event.preventDefault(); event.returnValue = ''; } });
(async () => {
  await token();
  try { me = await api('/api/me'); } catch { /* Public login/reference screen. */ }
  navigation();
  if (location.hash === '#reference') referenceAccess(); else if (me) await catalog(); else login();
})().catch(error => say(error.message));
