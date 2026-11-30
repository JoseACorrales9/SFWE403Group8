/* Admissions lifecycle controls. All writes retain the shared CSRF and error handling. */
const originalNavigation=navigation;
navigation=function(){
 originalNavigation();if(!me)return;
 if(['IT','REFERENCE'].includes(me.role)&&!me.invitation_account)button('Programs',catalog,nav,true);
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
const originalHome=home;home=async function(){await originalHome();await followApplicationLink();};
if(me)navigation();
