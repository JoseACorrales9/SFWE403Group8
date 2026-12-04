/* Admissions lifecycle controls. All writes retain the shared CSRF and error handling. */
const originalNavigation=navigation;
navigation=function(){
 originalNavigation();if(!me)return;
 if(['IT','REFERENCE'].includes(me.role)&&!me.invitation_account)button('Programs',catalog,nav,true);
 if(!me.invitation_account)button('Scholarships',scholarshipsView,nav,true);
 if(['ADMIN','ADVISOR'].includes(me.role)){if(me.role==='ADVISOR')button('Reports',reports,nav,true);button('Analytics',analyticsView,nav,true);}
 if(me.role==='IT')button('Users',users,nav,true);
 button('Help and support',helpView,nav,true);
};
const originalViewApplication=viewApplication;
viewApplication=async function(id){await originalViewApplication(id);button('Admission and payment',()=>admissionView(id),view);if(['ADMIN','ADVISOR','REVIEWER'].includes(me.role))button('Private staff conversation',()=>conversationView(id),view,true);};
const originalApplicationStatus=applicationStatus;
applicationStatus=async function(id){await originalApplicationStatus(id);button('Admission and payment',()=>admissionView(id));};
const originalCardActions=applicationCardActions;
applicationCardActions=function(card,a){originalCardActions(card,a);button('Admission and payment',()=>admissionView(a.id),card,true);if(['ADMIN','ADVISOR','REVIEWER'].includes(me.role))button('Private conversation',()=>conversationView(a.id),card,true);};
const originalEditApplication=editApplication;
editApplication=async function(a){await originalEditApplication(a);button('Payment and transcript associations',()=>admissionView(a.id),view,true);};
const originalEditUser=editUser;
editUser=function(u){originalEditUser(u);const role=view.querySelector('[name=role]');if(me.role==='IT'&&role){role.disabled=true;const hidden=document.createElement('input');hidden.type='hidden';hidden.name='role';hidden.value=u.role;role.form.append(hidden);}button('Retire account',async()=>{if(!confirm('Deactivate this account and preserve its application records?'))return;await api(`/api/users/${u.id}/retire`,{},'POST');await users();say('Account retired.');},view,true);};
function dataTable(rows,where=view){
 if(!rows.length){const p=document.createElement('p');p.textContent='No records.';where.append(p);return;}
 const wrap=document.createElement('div');wrap.className='table-scroll';const table=document.createElement('table'),head=document.createElement('thead'),tr=document.createElement('tr');
 const columns=[...new Set(rows.flatMap(row=>Object.keys(row)))];
 for(const key of columns){const th=document.createElement('th');th.scope='col';th.textContent=key.replaceAll('_',' ');tr.append(th);}head.append(tr);table.append(head);const body=document.createElement('tbody');
 for(const row of rows){const tr=document.createElement('tr');for(const key of columns){const td=document.createElement('td');td.textContent=typeof row[key]==='object'&&row[key]!==null?JSON.stringify(row[key]):String(row[key]??'');tr.append(td);}body.append(tr);}table.append(body);wrap.append(table);where.append(wrap);
}
async function admissionView(id){
 const [a,state]=await Promise.all([api(`/api/applications/${id}`),api(`/api/applications/${id}/lifecycle`)]);
 heading('Admission and payment · #'+id,`${a.program_name} · ${a.campus} · ${a.term}`);
 const staff=['ADMIN','ADVISOR'].includes(me.role),editable=a.decision==='UNDECIDED'&&['ADMIN','ADVISOR','STUDENT','APPLICANT'].includes(me.role);
 const p=document.createElement('p');p.textContent=`Decision: ${decisionLabel(a.decision)} · ${state.intent?'Intent to Matriculate':'No acceptance recorded'}`;view.append(p);
 const title=document.createElement('h2');title.textContent='Application fee';view.append(title);dataTable(state.payment);
 if(editable&&!state.payment.length){const note=document.createElement('p');note.textContent=`Fee: $${a.fee}. This payment is simulated; no money is collected. Do not enter card or banking details.`;view.append(note);button('Record simulated payment',async()=>{await api(`/api/applications/${id}/payment`,{status:'SIMULATED_PAID'},'POST');await admissionView(id);say('Simulated fee recorded.');});if(staff)button('Waive fee',async()=>{await api(`/api/applications/${id}/payment`,{status:'WAIVED'},'POST');await admissionView(id);},view,true);}
 if(editable){const guidance=document.createElement('p');guidance.textContent='Save education changes before linking transcripts. Changing education records clears earlier links. A single education record uses the first uploaded transcript automatically at submission; multiple records each need an explicit link.';view.append(guidance);const details=JSON.parse(a.details||'{}'),education=Array.isArray(details.education)?details.education:details.degree?[details]:[],files=(await api(`/api/applications/${id}/documents`)).filter(f=>f.document_type==='TRANSCRIPT');
  if(education.length&&files.length)form(choice('education_index','Education record',education.map((e,i)=>[String(i),`${i+1}. ${e.university||'Institution'} · ${e.degree||'Degree'}`]))+choice('document_id','Official transcript',files.map(f=>[String(f.id),f.file_name])),'Associate transcript',async data=>{await api(`/api/applications/${id}/transcripts`,data,'POST');await admissionView(id);say('Transcript linked.');});
 }
 if(state.transcripts.length){const h=document.createElement('h2');h.textContent='Education transcript associations';view.append(h);dataTable(state.transcripts);}
 if(staff&&a.decision==='UNDECIDED'){
  form(field('due_date','Review completion deadline','','date',true),'Notify reviewers: ready for review',async d=>{await api(`/api/applications/${id}/review-ready`,d,'POST');await admissionView(id);say('Reviewer notifications queued.');});
  button('Remind outstanding reviewers',async()=>{const result=await api(`/api/applications/${id}/review-reminders`,{},'POST');say(`${result.queued} reminder(s) queued. ${result.message}`);},view,true);
  form(select('decision','Department recommendation',['RECOMMEND','DENY','DEFER'],state.department_decision),'Send department decision to College',async d=>{await api(`/api/applications/${id}/department-decision`,d,'POST');await admissionView(id);say('Department recommendation recorded.');});
 }
 if(a.decision==='ADMIT'&&!state.intent&&(['STUDENT','APPLICANT'].includes(me.role)||me.role==='ADMIN')){
  form('<label><input type="checkbox" name="agreement" value="true" required>I agree to accept admission and intend to begin this program in the stated term.</label>','Accept offer — Intent to Matriculate',async d=>{await api(`/api/applications/${id}/acceptance`,d,'POST');await admissionView(id);say('Acceptance recorded.');});
 }
 if(state.letters.length){button('View and print official letter',()=>printLetter(id),view);dataTable(state.letters);}
 if(staff){const h=document.createElement('h2');h.textContent='Notification delivery history';view.append(h);dataTable(state.notifications);
  for(const n of state.notifications.filter(n=>['FAILED','PENDING','PREVIEW'].includes(n.status)))button(`Retry notification #${n.id}`,async()=>{await api(`/api/applications/${id}/notifications/${n.id}/retry`,{},'POST');await admissionView(id);},view,true);
  if(state.admitted_students.length){const h=document.createElement('h2');h.textContent='Admitted-student record';view.append(h);dataTable(state.admitted_students);}
  if(state.registrar.length){const h=document.createElement('h2');h.textContent='Simulated Registrar notification';view.append(h);dataTable(state.registrar);}
 }
 button('Back to application',()=>viewApplication(id),view,true);
}
async function printLetter(id){
 const letter=await api(`/api/applications/${id}/decision-letter`);heading('Official decision letter','Print a hard copy for mailing or save the letter.');
 const printable=document.createElement('article');printable.className='official-letter';const text=document.createElement('pre');text.textContent=letter.body;printable.append(text);view.append(printable);
 button('Print letter',()=>globalThis.print());const download=document.createElement('a');download.href=`/api/applications/${id}/decision-letter.txt`;download.textContent='Download letter';view.append(download);
 if(['ADMIN','ADVISOR'].includes(me.role)){button('Record hard copy printed',async()=>{await api(`/api/applications/${id}/decision-letter`,{action:'PRINTED'},'POST');say('Print recorded.');},view,true);button('Record hard copy mailed',async()=>{await api(`/api/applications/${id}/decision-letter`,{action:'MAILED'},'POST');say('Mailing recorded.');},view,true);}
 button('Back',()=>admissionView(id),view,true);
}
async function conversationView(id){
 const [contacts,messages]=await Promise.all([api(`/api/applications/${id}/staff-contacts`),api(`/api/applications/${id}/staff-messages`)]);
 heading('Private staff conversation · #'+id,'Applicants cannot access these messages. Email notifications contain a sign-in link.');
 const people=new Map(contacts.map(p=>[p.id,p.username]));
 for(const m of messages){const card=document.createElement('article');card.className='card';const h=document.createElement('h2');h.textContent=`${people.get(m.sender_id)||m.sender_id} → ${people.get(m.recipient_id)||m.recipient_id}`;const text=document.createElement('p');text.textContent=m.body;card.append(h,text);view.append(card);}
 const recipients=contacts.filter(p=>p.id!==me.id&&(me.role!=='REVIEWER'||p.role!=='REVIEWER'));
 if(recipients.length)form(choice('recipient_id','Recipient',recipients.map(p=>[String(p.id),`${p.username} (${p.role})`]))+area('body','Private message'),'Send private message',async d=>{await api(`/api/applications/${id}/staff-messages`,d,'POST');await conversationView(id);say('Private message sent.');});
 button('Back to application',()=>viewApplication(id),view,true);
}
function advancedFilters(where){
 const section=document.createElement('fieldset');section.innerHTML='<legend>Additional application field filters</legend>';where.append(section);const list=document.createElement('div');section.append(list);
 function add(){const row=document.createElement('div');row.className='fields';row.innerHTML=field('path','Field path (e.g. citizenship, education.gpa, answers.question_id)')+select('operator','Comparison',['contains','eq','gte','lte','exists'],'contains')+field('value','Value');list.append(row);button('Remove filter',()=>row.remove(),row,true);}
 button('Add field filter',add,section,true);
 return ()=>Object.fromEntries(Array.from(list.children).map(row=>{const get=n=>row.querySelector(`[name=${n}]`).value;return [get('path')+'__'+get('operator'),get('value')];}).filter(([k])=>!k.startsWith('__')));
}
reports=async function(){
 const [list,fields]=await Promise.all([api('/api/programs'),api('/api/reports/fields')]);heading('Application reports','Select the report, filters and output fields. CSV and online results use the same projection.');
 const f=document.createElement('form');f.innerHTML=select('report_type','Report type',['CURRENT','STATUS','TAILORED','ACCEPTED','DENIED_DEFERRED','PENDING'],'CURRENT')+filterSelect('program','Graduate program',list.map(p=>p.name))+field('applicant','Applicant name')+filterSelect('campus','Campus',['Main','Online','Distance'])+field('term','Term')+filterSelect('decision','Decision',['RECOMMEND','ADMIT','DENY','DEFER','INTENT_TO_MATRICULATE'])+filterSelect('status','Status',['IN_PROCESS','SUBMITTED','IN_REVIEW']);view.append(f);
 const getFilters=advancedFilters(f),columns=document.createElement('fieldset');columns.innerHTML='<legend>Report output fields (all by default)</legend>';f.append(columns);
 for(const key of fields){const label=document.createElement('label'),checkbox=document.createElement('input');checkbox.type='checkbox';checkbox.value=key;checkbox.checked=true;label.append(checkbox,document.createTextNode(key.replaceAll('_',' ')));columns.append(label);}
 const run=document.createElement('button');run.textContent='Generate report';f.append(run);const output=document.createElement('section');view.append(output);
 f.onsubmit=async event=>{event.preventDefault();run.disabled=true;try{const params=Object.fromEntries(new FormData(f));for(const key of ['path','operator','value'])delete params[key];Object.assign(params,getFilters());params.columns=Array.from(columns.querySelectorAll('input:checked')).map(c=>c.value).join(',');if(!params.columns)throw new Error('Select at least one output field.');const query=new URLSearchParams(params),rows=await api('/api/reports/applications?'+query);output.replaceChildren();const link=document.createElement('a');link.href='/api/reports/applications.csv?'+query;link.textContent='Download CSV';output.append(link);dataTable(rows,output);}catch(e){say(e.message,'error');}finally{run.disabled=false;}};
};
async function analyticsView(){
 const programs=await api('/api/programs');heading('Graphical application analysis','Compare authorized applications by program, demographics, prior degree, campus, term, status, decision and matriculation.');
 const f=document.createElement('form');f.innerHTML=filterSelect('program','Program',programs.map(p=>p.name))+field('term','Term')+filterSelect('campus','Campus',['Main','Online','Distance']);view.append(f);const filters=advancedFilters(f),submit=document.createElement('button');submit.textContent='Generate charts';f.append(submit);const output=document.createElement('section');view.append(output);
 async function load(){const params={...Object.fromEntries(new FormData(f)),...filters()};for(const key of ['path','operator','value'])delete params[key];const data=await api('/api/reports/analytics?'+new URLSearchParams(params));output.replaceChildren();const p=document.createElement('p');p.textContent=`${data.total} application(s). ${data.note}`;output.append(p);
  for(const [group,counts] of Object.entries(data.groups)){const section=document.createElement('section');section.className='card';const h=document.createElement('h2');h.textContent=group.replaceAll('_',' ');section.append(h);output.append(section);const max=Math.max(1,...Object.values(counts));
   for(const [label,count] of Object.entries(counts)){const row=document.createElement('div');row.className='chart-row';const name=document.createElement('span');name.textContent=`${label}: ${count}`;const meter=document.createElement('meter');meter.min=0;meter.max=max;meter.value=count;meter.setAttribute('aria-label',`${label}: ${count} applications`);row.append(name,meter);section.append(row);}
   dataTable(Object.entries(counts).map(([category,count])=>({category,count})),section);
  }
 }
 f.onsubmit=async e=>{e.preventDefault();submit.disabled=true;try{await load();}catch(e){say(e.message,'error');}finally{submit.disabled=false;}};await load();
}
async function helpView(){
 const help=await api('/api/help');heading('Help and support','Guidance for applicants, staff and reference writers.');for(const [title,text] of Object.entries(help)){const section=document.createElement('section');section.className='card';const h=document.createElement('h2');h.textContent=title;const p=document.createElement('p');p.textContent=text;section.append(h,p);view.append(section);}
 form(area('body','Describe your support request'),'Open support ticket',async d=>{await api('/api/support/tickets',d,'POST');await helpView();say('Support ticket opened.');});
 const tickets=await api('/api/support/tickets');for(const ticket of tickets){const card=document.createElement('section');card.className='card';const p=document.createElement('p');p.textContent=`#${ticket.id} · ${ticket.status} · ${ticket.body} · ${ticket.response||'Awaiting response'}`;card.append(p);view.append(card);if(['ADMIN','IT'].includes(me.role)&&ticket.status==='OPEN')form(area('response','Response'),'Resolve ticket',async d=>{await api(`/api/support/tickets/${ticket.id}`,d,'POST');await helpView();},card);}
}
async function followApplicationLink(){if(!me)return;const match=globalThis.location.hash.match(/^#application-(\d+)$/);if(match)await viewApplication(Number(match[1]));else if(globalThis.location.hash==='#applications')await applications();}
globalThis.addEventListener('hashchange',()=>followApplicationLink().catch(e=>say(e.message,'error')));
const originalHome=home;home=async function(){if(me&&['SPONSOR','DONOR'].includes(me.role)){await scholarshipsView();await followApplicationLink();return;}await originalHome();await followApplicationLink();};
if(me)navigation();

async function scholarshipsView(initial={}){
 heading('Engineering scholarships','Search available scholarships, manage annual award offerings, and customize online application forms.');
 const actions=document.createElement('div');actions.className='actions';view.append(actions);
 if(['ADMIN','ADVISOR','SPONSOR','DONOR'].includes(me.role)){
  button('Create scholarship',()=>editScholarship({}),actions);
  button('Manage by award year',scholarshipYearsView,actions,true);
  button(['ADMIN','ADVISOR'].includes(me.role)?'Sponsor communications':'My sponsor communications',sponsorCommunicationsView,actions,true);
 }
 if(['ADMIN','ADVISOR'].includes(me.role)){
  button('Disbursement reports',()=>scholarshipDisbursementReportView(),actions,true);
 }
 if(['STUDENT','APPLICANT'].includes(me.role)){
  button('My scholarship applications',myScholarshipApplicationsView,actions,true);
 }
 const f=form(
  '<div class="fields">'
  +field('q','Search keyword',initial.q||'')
  +field('award_year','Award year',initial.award_year||'','number')
  +field('college','College',initial.college||'')
  +filterSelect('frequency','Offering frequency',['ONE_TIME','SEMESTER','ANNUAL','MULTI_YEAR'])
  +filterSelect('status','Status',['OPEN','CLOSED','ARCHIVED'])
  +field('min_amount','Minimum amount (USD)',initial.min_amount||'','number')
  +field('max_amount','Maximum amount (USD)',initial.max_amount||'','number')
  +filterSelectPairs('open_only','Availability',[['true','Open & accepting applications']])
  +(['ADMIN','ADVISOR','REVIEWER'].includes(me.role)?filterSelectPairs('panel_only','Review panel',[['true','Assigned to my review panel']]):'')
  +'</div>',
  'Search scholarships',
  async d=>{await renderResults(d);}
 );
 const results=document.createElement('div');results.className='grid';view.append(results);
 async function renderResults(filters={}){
  const params=new URLSearchParams(Object.entries(filters).filter(([,v])=>String(v||'').trim()!=='')).toString();
  const list=await api('/api/scholarships'+(params?'?'+params:''));
  results.replaceChildren();
  if(!list.length){results.insertAdjacentHTML('beforeend','<p>No scholarships match your search criteria.</p>');return;}
  for(const s of list){
   const c=document.createElement('article');c.className='card';
   c.innerHTML=`<span class="tag">${esc(s.award_year)}</span><span class="tag">${esc(s.status)}</span><span class="tag">${esc(s.frequency)}</span>${s.panel_size?`<span class="tag">Panel: ${esc(s.panel_size)}</span>`:''}<h2>${esc(s.name)}</h2><p>${esc(s.description)}</p><p><strong>${esc(s.college)}</strong> · <strong>Amount:</strong> $${esc(s.amount)}</p><p><strong>Awards:</strong> ${esc(s.awarded_count)} / ${esc(s.max_awards)} awarded (${esc(s.remaining_awards)} remaining)</p><p><strong>Deadline:</strong> ${esc(calendarDate(s.deadline))} · <strong>Contact:</strong> ${esc(s.contact_name)}</p>`;
   results.append(c);
   button('View details',()=>scholarshipDetails(s.id),c,true);
   if(['STUDENT','APPLICANT'].includes(me.role)&&s.status==='OPEN'&&s.remaining_awards>0)button('Apply online',()=>startScholarshipApplication(s.id),c);
   if(s.can_edit)button('Edit scholarship',()=>editScholarship(s),c,true);
   if(s.can_customize_form)button('Customize application form',()=>scholarshipFormEditor(s.id),c,true);
   if(s.can_review_applications)button(s.is_panel_member?'Panel review & selection':'Review applications',()=>scholarshipApplicationsView(s.id),c,true);
  }
 }
 await renderResults(initial);
}

async function scholarshipDetails(id){
 const s=await api(`/api/scholarships/${id}`);
 heading(s.name,`${s.college} · Award year ${s.award_year} · ${s.status}`);
 const card=document.createElement('section');card.className='card';
 card.innerHTML=`<p><strong>Description / requirements:</strong> ${esc(s.description)}</p><p><strong>Recipient selection requirements:</strong> ${esc(s.selection_requirements)}</p><p><strong>Amount:</strong> $${esc(s.amount)} · <strong>Frequency:</strong> ${esc(s.frequency)}</p><p><strong>Annual awards:</strong> ${esc(s.awarded_count)} / ${esc(s.max_awards)} awarded (${esc(s.remaining_awards)} remaining)</p><p><strong>Review panel:</strong> ${esc(s.panel_size||0)} member(s)${s.panel_role?' · Your panel role: '+esc(s.panel_role):''}</p><p><strong>Disbursement requirements:</strong> ${esc(s.disbursement_requirements)}</p><p><strong>Point of contact:</strong> ${esc(s.contact_name)} (${esc(s.contact_info)})</p><p><strong>Deadline:</strong> ${esc(calendarDate(s.deadline))}</p><p><strong>Donor / sponsor comments:</strong> ${esc(s.comments||'None')}</p><p><strong>Application form instructions:</strong> ${esc(s.custom_instructions||'Standard Engineering scholarship form')}</p><p><strong>Required document details:</strong> ${esc((s.required_documents||[]).join(', ')||'None')}</p><p><strong>Customized form questions:</strong> ${esc((s.question_definitions||[]).map(q=>q.label).join('; ')||'None')}</p>`;
 view.append(card);
 if(['STUDENT','APPLICANT'].includes(me.role)&&s.status==='OPEN'&&s.remaining_awards>0)button('Apply online',()=>startScholarshipApplication(s.id));
 if(s.can_edit)button('Edit scholarship',()=>editScholarship(s),view,true);
 if(s.can_customize_form)button('Customize application form',()=>scholarshipFormEditor(s.id),view,true);
 if(s.can_review_applications)button(s.is_panel_member?'Panel review & selection':'Review applications',()=>scholarshipApplicationsView(s.id),view,true);
 if(['ADMIN','ADVISOR'].includes(me.role)&&s.awarded_count>0)button('Fund disbursement report',()=>scholarshipDisbursementReportView({scholarship_id:String(s.id)}),view,true);
 if(['ADMIN','ADVISOR'].includes(me.role)){
  const notifyCard=document.createElement('section');notifyCard.className='card';notifyCard.innerHTML='<h2>Sponsor communications for this scholarship</h2><p>Notify the sponsor of current applicants or send a post-award report once awards are granted.</p>';view.append(notifyCard);
  form('<div class="fields">'+select('kind','Communication type',['APPLICANT_NOTIFICATION','AWARD_REPORT'],'APPLICANT_NOTIFICATION')+field('additional_recipients','Additional sponsor email(s) (optional)')+'</div>'+area('note','Additional note (optional)'),'Send to sponsor',async d=>{
   const res=await api(`/api/scholarships/${s.id}/sponsor-communications`,d,'POST');
   say(`Queued ${res.queued} sponsor communication(s).`);
  },notifyCard);
 }
 button('Back to scholarships',()=>scholarshipsView(),view,true);
}

function editScholarship(s){
 const editing=Boolean(s.id);
 heading(editing?'Edit scholarship':'Create scholarship',editing?'Update scholarship information and annual award capacity.':'Enter scholarship sponsor, amount, disbursement, and selection details.');
 const html='<fieldset class="form-group"><legend>Scholarship offering</legend><div class="fields">'
  +field('name','Scholarship name',s.name,'text',true)
  +field('college','College',s.college||'Engineering','text',true)
  +field('award_year','Award year',s.award_year||new Date().getFullYear(),'number',true)
  +field('max_awards','Maximum awards for year',s.max_awards||1,'number',true)
  +field('deadline','Application deadline',s.deadline,'date',true)
  +select('status','Offering status',['OPEN','CLOSED','ARCHIVED'],s.status||'OPEN')
  +'<label>Scholarship amount (USD) <span class="required-marker" aria-hidden="true">*</span><input name="amount" type="number" min="0" step="0.01" max="99999999.99" value="'+esc(s.amount??'')+'" required aria-required="true"></label>'
  +select('frequency','Frequency of offering',['ONE_TIME','SEMESTER','ANNUAL','MULTI_YEAR'],s.frequency||'ANNUAL')
  +field('contact_name','Point of contact',s.contact_name,'text',true)
  +field('contact_info','Contact information (email / phone / office)',s.contact_info,'text',true)
  +'</div></fieldset>'
  +'<fieldset class="form-group"><legend>Requirements and sponsor details</legend>'
  +'<label>Scholarship description / requirements <span class="required-marker" aria-hidden="true">*</span><textarea name="description" maxlength="4000" required>'+esc(s.description)+'</textarea></label>'
  +'<label>Recipient selection requirements <span class="required-marker" aria-hidden="true">*</span><textarea name="selection_requirements" maxlength="4000" required>'+esc(s.selection_requirements)+'</textarea></label>'
  +'<label>Disbursement requirements <span class="required-marker" aria-hidden="true">*</span><textarea name="disbursement_requirements" maxlength="4000" required>'+esc(s.disbursement_requirements)+'</textarea></label>'
  +area('comments','Other information and sponsor comments (optional)',s.comments)+'</fieldset>';
 form(html,editing?'Save scholarship':'Create scholarship',async d=>{
  const saved=await api(editing?`/api/scholarships/${s.id}`:'/api/scholarships',d,editing?'PUT':'POST');
  await scholarshipDetails(saved.id);say(editing?'Scholarship updated.':'Scholarship created.');
 });
 button('Cancel',()=>scholarshipsView(),view,true);
}

async function scholarshipYearsView(){
 const rows=await api('/api/scholarships/years');
 heading('Annual scholarship management','Manage scholarships and award capacities by award year.');
 dataTable(rows);
 for(const row of rows){
  button(`Manage ${row.award_year} scholarships (${row.total_scholarships})`,()=>scholarshipsView({award_year:String(row.award_year)}),view,true);
 }
 button('Back to scholarships',()=>scholarshipsView(),view,true);
}

async function scholarshipFormEditor(id){
 const data=await api(`/api/scholarships/${id}/form`);
 heading('Customize scholarship application form',`${data.name} (${data.college} · ${data.award_year})`);
 const f=document.createElement('form');view.append(f);
 f.innerHTML=area('custom_instructions','Online form instructions',data.custom_instructions)
  +'<fieldset><legend>Required document details</legend>'
  +['TRANSCRIPT','RESUME','ESSAY','ENGLISH_TEST'].map(type=>`<label><input type="checkbox" name="document" value="${type}" ${(data.required_documents||[]).includes(type)?'checked':''}>${type}</label>`).join('')
  +'</fieldset>';
 const section=document.createElement('fieldset');section.innerHTML='<legend>Custom scholarship form questions</legend>';f.append(section);
 const rows=document.createElement('div');section.append(rows);
 function add(q={}){
  const row=document.createElement('fieldset');
  row.innerHTML=field('id','Stable question ID',q.id)+field('label','Question label',q.label)
   +select('type','Answer type',['TEXT','NUMBER','BOOLEAN','CHOICE'],q.type||'TEXT')
   +yesNo('required','Required?',q.required??false)
   +area('options','Choice options (one per line)',q.options?.join('\n'))
   +field('min','Numeric minimum (optional)',q.min,'number')
   +field('max','Numeric maximum (optional)',q.max,'number')
   +field('max_length','Text character limit (optional)',q.max_length,'number')
   +select('condition','Show when (optional)',['','requires_funding'],q.when?.field)
   +yesNo('equals','Condition value',q.when?.equals??true);
  rows.append(row);button('Remove question',()=>row.remove(),row,true);
 }
 (data.question_definitions||[]).forEach(add);
 button('Add question',()=>add(),section,true);
 const submit=document.createElement('button');submit.textContent='Save form configuration';f.append(submit);
 f.onsubmit=async e=>{
  e.preventDefault();submit.disabled=true;
  try{
   const definitions=Array.from(rows.children).map(row=>{
    const get=name=>row.querySelector(`[name="${name}"]`).value;
    const q={id:get('id'),label:get('label'),type:get('type'),required:get('required')==='true'};
    if(q.type==='CHOICE')q.options=get('options').split(/\r?\n/).map(s=>s.trim()).filter(Boolean);
    for(const key of q.type==='NUMBER'?['min','max']:q.type==='TEXT'?['max_length']:[])if(get(key)!=='')q[key]=Number(get(key));
    if(get('condition'))q.when={field:get('condition'),equals:get('equals')==='true'};
    return q;
   });
   await api(`/api/scholarships/${id}/form`,{
    custom_instructions:f.elements.namedItem('custom_instructions').value,
    required_documents:Array.from(f.querySelectorAll('[name=document]:checked')).map(el=>el.value),
    question_definitions:definitions
   },'PUT');
   say('Scholarship form saved.');
  }catch(err){say(err.message,'error');}
  finally{submit.disabled=false;}
 };
 button('Back to scholarship',()=>scholarshipDetails(id),view,true);
}

async function startScholarshipApplication(scholarshipId){
 const draft=await api(`/api/scholarships/${scholarshipId}/apply`,{},'POST');
 await editScholarshipApplication(draft.id);
 say(draft.existing?'Loaded your existing scholarship application draft.':'Scholarship application draft started.');
}

async function editScholarshipApplication(appId){
 const app=await api(`/api/scholarship-applications/${appId}`);
 const d=JSON.parse(app.details||'{}');
 heading(app.scholarship_name,`${app.college} · Award year ${app.award_year} · Status: ${app.status}`);
 if(app.custom_instructions){const note=document.createElement('div');note.className='panel-note';note.textContent=app.custom_instructions;view.append(note);}
 const f=document.createElement('form');f.noValidate=true;view.append(f);
 f.innerHTML='<fieldset><legend>Applicant details</legend><div class="fields">'
  +field('full_name','Full name',d.full_name||`${me.first_name||''} ${me.last_name||''}`.trim())
  +field('email','Email',d.email||me.email,'email')
  +field('major','Engineering major / program',d.major)
  +field('gpa','Current GPA',d.gpa,'number')
  +yesNo('requires_funding','Financial need / requires funding',d.requires_funding)
  +'</div>'+area('statement','Scholarship personal statement',d.statement)+'</fieldset>';
 const docs=app.required_documents||[];
 if(docs.length){
  const docSet=document.createElement('fieldset');docSet.innerHTML='<legend>Required document details</legend>';f.append(docSet);
  for(const type of docs){docSet.insertAdjacentHTML('beforeend',field('doc_'+type,`${type} reference / summary`,d.documents?.[type]||''));}
 }
 const qSection=document.createElement('fieldset');qSection.innerHTML='<legend>Customized scholarship questions</legend>';f.append(qSection);
 const controls=[];
 for(const q of app.question_definitions||[]){
  const box=document.createElement('div'),name='answer_'+q.id,val=d.answers?.[q.id];
  box.innerHTML=q.type==='CHOICE'?select(name,q.label,['',...q.options],val):q.type==='BOOLEAN'?yesNo(name,q.label,val):q.type==='TEXT'?area(name,q.label,val):field(name,q.label,val,'number');
  const control=box.querySelector('input,select,textarea');
  if(q.type==='NUMBER'){control.step='any';if(q.min!==undefined)control.min=q.min;if(q.max!==undefined)control.max=q.max;}
  if(q.max_length)control.maxLength=q.max_length;
  qSection.append(box);controls.push({q,box,control});
 }
 if(!controls.length)qSection.append(document.createTextNode('No additional custom questions configured.'));
 function syncConditions(){for(const {q,box,control} of controls){box.hidden=Boolean(q.when)&&inputValue(f.elements.namedItem(q.when.field)?.value)!==q.when.equals;control.disabled=box.hidden;}}
 f.addEventListener('change',syncConditions);syncConditions();
 const errors=document.createElement('div');errors.setAttribute('role','alert');f.append(errors);
 function values(){
  const res={...d};
  for(const key of ['full_name','email','major','gpa','statement','requires_funding'])res[key]=inputValue(f.elements.namedItem(key)?.value);
  if(res.gpa==='')delete res.gpa;
  res.documents={...(d.documents||{})};
  for(const type of docs){res.documents[type]=f.elements.namedItem('doc_'+type)?.value||'';}
  res.answers={...(d.answers||{})};
  for(const {q,control} of controls){if(control.disabled)continue;res.answers[q.id]=q.type==='NUMBER'&&control.value!==''?Number(control.value):q.type==='BOOLEAN'?inputValue(control.value):control.value;}
  return res;
 }
 async function persist(submit){
  errors.replaceChildren();
  try{
   await api(`/api/scholarship-applications/${appId}`+(submit?'/submit':''),values(),'POST');
   if(submit){await myScholarshipApplicationsView();say('Scholarship application submitted.');}
   else say('Scholarship draft saved.');
  }catch(err){
   const ul=document.createElement('ul');
   for(const msg of err.errors||[err.message]){const li=document.createElement('li');li.textContent=msg;ul.append(li);}
   errors.append(ul);say(err.message,'error');
  }
 }
 if(!['AWARDED','NOT_SELECTED'].includes(app.status)){
  const save=document.createElement('button');save.type='submit';save.textContent='Save draft';f.append(save);
  f.onsubmit=async e=>{e.preventDefault();save.disabled=true;try{await persist(false);}finally{save.disabled=false;}};
  if(app.status==='IN_PROCESS'&&['STUDENT','APPLICANT'].includes(me.role))button('Submit scholarship application',()=>persist(true),f);
 }
 button('Back to scholarships',()=>scholarshipsView(),view,true);
}

async function myScholarshipApplicationsView(){
 const rows=await api('/api/scholarships/my-applications');
 heading('My scholarship applications','Review drafts, submitted scholarship forms, and award decisions.');
 if(!rows.length)view.insertAdjacentHTML('beforeend','<p>No scholarship applications started yet.</p>');
 for(const r of rows){
  const c=document.createElement('article');c.className='card';
  c.innerHTML=`<span class="tag">${esc(r.status)}</span><span class="tag">${esc(r.award_year)}</span><h2>${esc(r.scholarship_name)}</h2><p><strong>${esc(r.college)}</strong> · $${esc(r.amount)} · Deadline: ${esc(calendarDate(r.deadline))}</p>`;
  view.append(c);
  button(r.status==='IN_PROCESS'?'Edit / submit application':'View application',()=>editScholarshipApplication(r.id),c);
 }
 button('Browse scholarships',()=>scholarshipsView(),view,true);
}

async function scholarshipApplicationsView(scholarshipId){
 const staff=['ADMIN','ADVISOR'].includes(me.role);
 const [s,list,panel,candidates]=await Promise.all([
  api(`/api/scholarships/${scholarshipId}`),
  api(`/api/scholarships/${scholarshipId}/applications`),
  api(`/api/scholarships/${scholarshipId}/panel`),
  staff?api('/api/scholarships/panel-candidates'):Promise.resolve([])
 ]);
 heading(`Scholarship review & selection · ${s.name}`,`${s.award_year} · ${s.awarded_count} / ${s.max_awards} awarded · Panel: ${panel.members.length} member(s)`);

 const panelCard=document.createElement('section');panelCard.className='card';
 panelCard.innerHTML='<h2>Designated review panel</h2><p>Designated review panel members evaluate submitted applicants and make the final award selection.</p>';
 view.append(panelCard);
 if(!panel.members.length)panelCard.insertAdjacentHTML('beforeend','<p>No designated panel members assigned yet. Staff may decide directly or assign a review panel below.</p>');
 for(const m of panel.members){
  const row=document.createElement('p');
  row.textContent=`${m.first_name} ${m.last_name} (${m.username} · ${m.account_role}) — Panel role: ${m.panel_role} `;
  panelCard.append(row);
  if(staff)button('Remove',async()=>{await api(`/api/scholarships/${scholarshipId}/panel/${m.account_id}`,undefined,'DELETE');await scholarshipApplicationsView(scholarshipId);say('Panel member removed.');},row,true);
 }
 if(staff&&candidates.length){
  form('<div class="fields">'+choice('account_id','Panel member',candidates.map(c=>[String(c.id),`${c.first_name} ${c.last_name} (${c.username} · ${c.role})`]))+select('panel_role','Panel role',['MEMBER','CHAIR'],'MEMBER')+'</div>',
   'Assign to review panel',
   async d=>{await api(`/api/scholarships/${scholarshipId}/panel`,d,'POST');await scholarshipApplicationsView(scholarshipId);say('Review panel updated.');},
   panelCard
  );
 }

 const reviewPairs=await Promise.all(list.filter(a=>a.status!=='IN_PROCESS').map(a=>api(`/api/scholarship-applications/${a.id}/panel-reviews`).then(r=>[a.id,r])));
 const reviewsByApp=new Map(reviewPairs);

 const submittedApps=list.filter(a=>a.status!=='IN_PROCESS');
 if(s.can_finalize_selection&&submittedApps.length){
  const selCard=document.createElement('section');selCard.className='card';
  selCard.innerHTML=`<h2>Final panel selection</h2><p>Select up to ${esc(s.max_awards)} applicant(s) to receive this scholarship.</p>`;
  view.append(selCard);
  const f=document.createElement('form');selCard.append(f);
  const boxWrap=document.createElement('fieldset');boxWrap.innerHTML='<legend>Submitted applicants</legend>';f.append(boxWrap);
  for(const a of submittedApps){
   const d=JSON.parse(a.details||'{}'),sum=a.panel_review_summary||{};
   const label=document.createElement('label');
   label.innerHTML=`<input type="checkbox" name="selected_application_ids" value="${esc(a.id)}" ${a.status==='AWARDED'?'checked':''}> ${esc(d.full_name||a.username)} (${esc(a.status)} · SELECT votes: ${esc(sum.select_votes||0)}${sum.average_score!=null?' · Avg score: '+esc(sum.average_score):''})`;
   boxWrap.append(label);
  }
  f.insertAdjacentHTML('beforeend',area('decision_rationale','Selection rationale (optional)')+'<label><input type="checkbox" name="finalize_remaining" value="true" checked> Mark unselected submitted applicants as NOT_SELECTED</label>');
  const submitBtn=document.createElement('button');submitBtn.type='submit';submitBtn.textContent='Record final panel selection';f.append(submitBtn);
  f.onsubmit=async e=>{
   e.preventDefault();submitBtn.disabled=true;
   try{
    const selected=Array.from(f.querySelectorAll('input[name="selected_application_ids"]:checked')).map(el=>Number(el.value));
    const finalizeRemaining=Boolean(f.querySelector('input[name="finalize_remaining"]')?.checked);
    const rationale=f.elements.namedItem('decision_rationale')?.value||'';
    await api(`/api/scholarships/${scholarshipId}/final-selection`,{selected_application_ids:selected,finalize_remaining:finalizeRemaining,decision_rationale:rationale},'POST');
    await scholarshipApplicationsView(scholarshipId);
    say('Final panel selection recorded.');
   }catch(err){say(err.message,'error');}
   finally{submitBtn.disabled=false;}
  };
 }

 if(!list.length)view.insertAdjacentHTML('beforeend','<p>No scholarship applications submitted yet.</p>');
 for(const a of list){
  const d=JSON.parse(a.details||'{}');
  const rev=reviewsByApp.get(a.id);
  const sum=rev?.summary||a.panel_review_summary||{};
  const c=document.createElement('article');c.className='card';
  c.innerHTML=`<span class="tag">${esc(a.status)}</span>${a.status==='AWARDED'?`<span class="tag">${esc(a.disbursement_status||'PENDING_DISBURSEMENT')}</span>`:''}<h2>${esc(d.full_name||a.username)}</h2><p><strong>Email:</strong> ${esc(d.email||a.account_email)} · <strong>Major:</strong> ${esc(d.major||'N/A')} · <strong>GPA:</strong> ${esc(d.gpa??'N/A')}</p><p>${esc(d.statement||'')}</p>${a.decided_by_username?`<p class="muted">Selection recorded by ${esc(a.decided_by_username)}${a.decided_at?' · '+esc(timestamp(a.decided_at)):''}${a.decision_rationale?' · Rationale: '+esc(a.decision_rationale):''}</p>`:''}`;
  view.append(c);
  if(rev){
   const rBox=document.createElement('div');rBox.className='panel-note';
   rBox.textContent=`Panel tally: ${sum.submitted_reviews||0}/${sum.panel_size||0} submitted · SELECT: ${sum.select_votes||0}, ALTERNATE: ${sum.alternate_votes||0}, DO_NOT_SELECT: ${sum.do_not_select_votes||0}${sum.average_score!=null?' · Average score: '+sum.average_score:''}`;
   c.append(rBox);
   for(const item of rev.reviews||[]){
    const rp=document.createElement('p');
    rp.textContent=`${item.username}${item.panel_role?' ('+item.panel_role+')':''}: ${item.recommendation}${item.score!=null?' · Score: '+item.score+'/100':''} — ${item.comments}`;
    c.append(rp);
   }
  }
  if(s.is_panel_member&&a.status==='SUBMITTED'){
   const mine=(rev?.reviews||[]).find(r=>r.reviewer_id===me.id);
   form('<div class="fields">'+select('recommendation','My panel recommendation',['SELECT','ALTERNATE','DO_NOT_SELECT'],mine?.recommendation||'SELECT')+field('score','Score (1–100, optional)',mine?.score??'','number')+'</div>'+area('comments','Evaluation comments',mine?.comments||''),
    'Save panel evaluation',
    async data=>{await api(`/api/scholarship-applications/${a.id}/panel-reviews`,data,'POST');await scholarshipApplicationsView(scholarshipId);say('Panel evaluation saved.');},
    c
   );
  }
  if(s.can_finalize_selection&&a.status!=='IN_PROCESS'){
   form('<div class="fields">'+select('decision','Individual decision',['AWARDED','NOT_SELECTED'],a.status==='AWARDED'?'AWARDED':'NOT_SELECTED')+field('decision_rationale','Selection rationale (optional)',a.decision_rationale||'')+'</div>','Record decision',async data=>{await api(`/api/scholarship-applications/${a.id}/decision`,data,'POST');await scholarshipApplicationsView(scholarshipId);say('Scholarship decision recorded.');},c);
  }
  if(staff&&a.status==='AWARDED'){
   form('<div class="fields">'+select('disbursement_status','Disbursement status',['PENDING_DISBURSEMENT','AUTHORIZED','DISBURSED','ON_HOLD'],a.disbursement_status||'PENDING_DISBURSEMENT')+field('disbursement_reference','Disbursement / voucher reference',a.disbursement_reference||'')+field('disbursement_notes','Disbursement notes',a.disbursement_notes||'')+'</div>',
    'Update disbursement status',
    async data=>{await api(`/api/scholarship-applications/${a.id}/disbursement`,data,'POST');await scholarshipApplicationsView(scholarshipId);say('Disbursement status updated.');},
    c
   );
  }
 }
 if(staff){
  const actions=document.createElement('div');actions.className='actions';view.append(actions);
  if(s.awarded_count>0){
   button('Generate fund disbursement report',()=>scholarshipDisbursementReportView({scholarship_id:String(scholarshipId)}),actions);
  }
  button('Send post-award report to sponsor',async()=>{
   const res=await api(`/api/scholarships/${scholarshipId}/sponsor-communications`,{kind:'AWARD_REPORT'},'POST');
   say(`Queued ${res.queued} post-award report(s).`);
  },actions,true);
 }
 button('Back to scholarship',()=>scholarshipDetails(scholarshipId),view,true);
}

async function scholarshipDisbursementReportView(initial={}){
 heading('Scholarship fund disbursement report','Review selected scholarship recipients, disbursement requirements, NetIDs, and download CSV disbursement reports.');
 const allScholarships=await api('/api/scholarships');
 const f=form(
  '<div class="fields">'
  +filterSelectPairs('scholarship_id','Scholarship',allScholarships.map(s=>[String(s.id),`${s.name} (${s.award_year})`]))
  +field('award_year','Award year',initial.award_year||'','number')
  +field('college','College',initial.college||'')
  +filterSelect('frequency','Frequency',['ONE_TIME','SEMESTER','ANNUAL','MULTI_YEAR'])
  +filterSelect('disbursement_status','Disbursement status',['PENDING_DISBURSEMENT','AUTHORIZED','DISBURSED','ON_HOLD'])
  +'</div>',
  'Generate disbursement report',
  async d=>{await loadReport(d);}
 );
 if(initial.scholarship_id){
  const sel=f.elements.namedItem('scholarship_id');
  if(sel)sel.value=String(initial.scholarship_id);
 }
 const output=document.createElement('section');view.append(output);
 async function loadReport(filters={}){
  const params=new URLSearchParams(Object.entries(filters).filter(([,v])=>String(v||'').trim()!=='')).toString();
  const q=params?'?'+params:'';
  const data=await api('/api/scholarships/disbursement-report'+q);
  output.replaceChildren();
  const s=data.summary||{};
  const summaryCard=document.createElement('section');summaryCard.className='card';
  summaryCard.innerHTML=`<h2>Disbursement summary</h2><p><strong>Selected recipients:</strong> ${esc(s.total_recipients||0)} · <strong>Total committed:</strong> $${esc(s.total_committed_amount||'0.00')}</p><p><strong>Pending disbursement:</strong> ${esc(s.pending_disbursement_count||0)} ($${esc(s.pending_disbursement_amount||'0.00')}) · <strong>Authorized:</strong> ${esc(s.authorized_count||0)} ($${esc(s.authorized_amount||'0.00')}) · <strong>Disbursed:</strong> ${esc(s.disbursed_count||0)} ($${esc(s.disbursed_amount||'0.00')}) · <strong>On hold:</strong> ${esc(s.on_hold_count||0)} ($${esc(s.on_hold_amount||'0.00')})</p>${s.missing_net_id_count?`<p class="panel-note">Warning: ${esc(s.missing_net_id_count)} selected recipient(s) do not have a NetID on file.</p>`:''}`;
  output.append(summaryCard);
  const actions=document.createElement('div');actions.className='actions';output.append(actions);
  const link=document.createElement('a');link.href='/api/scholarships/disbursement-report.csv'+q;link.textContent='Download disbursement CSV';link.className='button secondary';actions.append(link);
  button('Print disbursement report',()=>globalThis.print(),actions,true);
  const byTitle=document.createElement('h2');byTitle.textContent='Totals by scholarship';output.append(byTitle);
  dataTable(data.by_scholarship||[],output);
  const recTitle=document.createElement('h2');recTitle.textContent='Selected recipients & disbursement schedule';output.append(recTitle);
  dataTable(data.recipients||[],output);
 }
 try{await loadReport(initial);}catch(err){say(err.message,'error');}
 button('Back to scholarships',()=>scholarshipsView(),view,true);
}

async function sponsorCommunicationsView(){
 const staff=['ADMIN','ADVISOR'].includes(me.role);
 heading('Scholarship sponsor communications',staff?'Send academic year key dates to current and prospective sponsors, notify sponsors of applicants, and send post-award reports.':'Key dates, applicant notifications, and post-award scholarship reports addressed to you.');
 if(staff){
  const [prospective,history]=await Promise.all([api('/api/scholarships/prospective-sponsors'),api('/api/scholarships/communications')]);
  const cycleCard=document.createElement('section');cycleCard.className='card';
  cycleCard.innerHTML='<h2>Announce academic year key dates & deadlines</h2>';view.append(cycleCard);
  form('<div class="fields">'
   +field('award_year','Award year',new Date().getFullYear()+1,'number',true)
   +select('audience','Recipient audience',['BOTH','CURRENT','PROSPECTIVE'],'BOTH')
   +field('application_open_date','Applications open date','','date',true)
   +field('application_deadline','Application deadline','','date',true)
   +field('award_notification_date','Award notification date (optional)','','date')
   +field('additional_recipients','Additional prospective email(s) (optional)')
   +'</div>'+area('message','Announcement message (optional)'),
   'Send cycle dates',
   async d=>{const res=await api('/api/scholarships/communications/cycle-dates',d,'POST');await sponsorCommunicationsView();say(`Queued ${res.queued} sponsor communication(s).`);},
   cycleCard
  );

  const prospectCard=document.createElement('section');prospectCard.className='card';
  prospectCard.innerHTML='<h2>Prospective sponsors / donors</h2>';view.append(prospectCard);
  form('<div class="fields">'+field('name','Name','','text',true)+field('email','Email','','email',true)+field('organization','Organization (optional)')+'</div>'+area('notes','Notes (optional)'),
   'Add prospective sponsor',
   async d=>{await api('/api/scholarships/prospective-sponsors',d,'POST');await sponsorCommunicationsView();say('Prospective sponsor added.');},
   prospectCard
  );
  if(!prospective.length)prospectCard.insertAdjacentHTML('beforeend','<p>No prospective sponsors recorded yet.</p>');
  for(const p of prospective){
   const row=document.createElement('p');row.textContent=`${p.name} (${p.email})${p.organization?' · '+p.organization:''} `;prospectCard.append(row);
   button('Remove',async()=>{await api(`/api/scholarships/prospective-sponsors/${p.id}`,undefined,'DELETE');await sponsorCommunicationsView();say('Prospective sponsor removed.');},row,true);
  }
  renderCommunicationList(history,true);
 }else{
  const inbox=await api('/api/scholarships/communications');
  renderCommunicationList(inbox,false);
 }
 button('Back to scholarships',()=>scholarshipsView(),view,true);
}

function renderCommunicationList(rows,staff){
 const h=document.createElement('h2');h.textContent='Communication log';view.append(h);
 if(!rows.length){view.insertAdjacentHTML('beforeend','<p>No sponsor communications yet.</p>');return;}
 for(const item of rows){
  const card=document.createElement('article');card.className='card';
  card.innerHTML=`<span class="tag">${esc(item.kind)}</span><span class="tag">${esc(item.audience)}</span><span class="tag">${esc(item.status)}</span><h2>${esc(item.subject)}</h2><p><strong>To:</strong> ${esc(item.recipient_email)}${item.scholarship_name?' · <strong>Scholarship:</strong> '+esc(item.scholarship_name):''}${item.award_year?' · <strong>Year:</strong> '+esc(item.award_year):''}</p><p class="muted">Created: ${esc(timestamp(item.created_at))}${item.attempts?' · Attempts: '+esc(item.attempts):''}</p><pre class="message-body">${esc(item.body)}</pre>`;
  view.append(card);
  if(staff&&['FAILED','PENDING','PREVIEW'].includes(item.status)){
   button('Retry delivery',async()=>{await api(`/api/scholarships/communications/${item.id}/retry`,{},'POST');await sponsorCommunicationsView();say('Communication queued for retry.');},card,true);
  }
 }
}
