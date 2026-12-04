let me=null,csrf=null,programs=[];
const view=document.querySelector('#view'),nav=document.querySelector('#nav'),notice=document.querySelector('#notice');
const esc=x=>String(x??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const compareText=(a,b)=>String(a).localeCompare(String(b),undefined,{numeric:true,sensitivity:'base'});
function say(s,kind='success'){notice.textContent=s;if(notice.dataset){notice.dataset.kind=kind;}if(notice.setAttribute){notice.setAttribute('role',kind==='error'?'alert':'status');}notice.classList?.toggle?.('visible',Boolean(s));}
const mobileMenu=document.querySelector('#menu-toggle');
if(mobileMenu){mobileMenu.addEventListener('click',()=>{const open=nav.classList.toggle('is-open');mobileMenu.setAttribute('aria-expanded',String(open));});}
async function token(){csrf=await (await fetch('/api/csrf')).json();}
async function responseError(response){const body=await response.text();let details=null;if(body){try{details=JSON.parse(body);}catch{details={message:body};}}const error=new Error(details?.message||`Request failed (${response.status}). Check your login and permissions.`);error.status=response.status;if(Array.isArray(details?.errors)){error.errors=details.errors;}throw error;}
async function api(path,data,method='GET'){if(!csrf){await token();}const r=await fetch(path,{method,headers:{'Content-Type':'application/json',[csrf.header]:csrf.token},body:data===undefined?undefined:JSON.stringify(data)});if(!r.ok){return responseError(r);}const t=await r.text();return t?JSON.parse(t):null;}
async function apiMultipart(path,method,data){if(!csrf){await token();}const r=await fetch(path,{method,headers:{[csrf.header]:csrf.token},body:data});if(!r.ok){return responseError(r);}const t=await r.text();return t?JSON.parse(t):null;}
function button(text,fn,where=view,secondary=false){const b=document.createElement('button');b.type='button';b.textContent=text;if(secondary){b.className='secondary';}b.onclick=()=>Promise.resolve().then(fn).catch(e=>say(e.message,'error'));where.append(b);return b;}
function field(name,label,value='',type='text',required=false){return `<label>${esc(label)}${required?' <span class="required-marker" aria-hidden="true">*</span>':''}<input id="field-${esc(name)}" name="${esc(name)}" type="${esc(type)}" value="${esc(value)}" ${required?'required aria-required="true"':''} maxlength="${type==='password'?72:4000}"></label>`;}
function option(value,label,selected=false){return '<option value="'+esc(value)+'"'+(selected?' selected':'')+'>'+esc(label)+'</option>';}
function select(name,label,options,value){return `<label>${esc(label)}<select id="field-${esc(name)}" name="${esc(name)}">${options.map(x=>option(x,x,x===value)).join('')}</select></label>`;}
function filterSelect(name,label,options){return `<label>${esc(label)}<select name="${esc(name)}"><option value="">All</option>${options.map(x=>option(x,x)).join('')}</select></label>`;}
function filterSelectPairs(name,label,options){return `<label>${esc(label)}<select name="${esc(name)}"><option value="">All</option>${options.map(([value,text])=>option(value,text)).join('')}</select></label>`;}
function area(name,label,value=''){return `<label>${esc(label)}<textarea id="field-${esc(name)}" name="${esc(name)}" maxlength="4000">${esc(value)}</textarea></label>`;}
function form(html,submit,action,where=view){const f=document.createElement('form');f.innerHTML=html;const b=document.createElement('button');b.type='submit';b.textContent=submit;f.append(b);f.onsubmit=async e=>{e.preventDefault();b.disabled=true;const original=b.textContent;b.textContent='Saving…';try{await action(Object.fromEntries(new FormData(f)));}catch(e){say(e.message,'error');}finally{b.disabled=false;b.textContent=original;}};where.append(f);return f;}
function heading(title,subtitle){const panel=document.createElement('section');panel.className='heading-panel';const eyebrow=document.createElement('div');eyebrow.className='eyebrow';eyebrow.textContent='UA-GDAS / Graduate College';const titleNode=document.createElement('h1');titleNode.textContent=title;const subtitleNode=document.createElement('p');subtitleNode.className='muted';subtitleNode.textContent=subtitle;panel.append(eyebrow);panel.append(titleNode);panel.append(subtitleNode);view.replaceChildren(panel);nav.classList?.remove?.('is-open');if(mobileMenu){mobileMenu.setAttribute('aria-expanded','false');}}
function navigation(){
 nav.replaceChildren();
 if(!me){button('Sign in',login,nav);button('Create account',register,nav,true);return;}
 if(['ADMIN','STUDENT','APPLICANT','ADVISOR','REVIEWER'].includes(me.role)){
  button('Programs',catalog,nav,true);
  button(['STUDENT','APPLICANT'].includes(me.role)?'Dashboard':'Applications',applications,nav,true);
 }
 if(me.role==='REFERENCE')button('Submit letter',referenceLetter,nav,true);
 if(['ADMIN','IT'].includes(me.role))button('Account support',support,nav,true);
 if(me.role==='ADMIN'){
  button('Assignments',assignments,nav,true);button('Reports',reports,nav,true);
 }
 if(['STUDENT','APPLICANT'].includes(me.role))button('My account',myAccount,nav,true);
 if(!me.invitation_account)button('Change password',changeOwnPassword,nav,true);
 if(me.role==='ADMIN')button('Users',users,nav,true);
 button('Sign out',async()=>{await api('/logout',undefined,'POST');me=null;await token();navigation();login();},nav);
}
function login(){const invited=globalThis.location?.hash==='#recommendation';heading(invited?'Recommendation sign-in':'Your next chapter starts here.',invited?'Enter the login name and authorization code from your latest invitation email.':'Sign in to browse graduate programs and manage your application. New accounts need administrator approval.');form(field('username',invited?'Invitation login name':'Username','','text',true)+field('password',invited?'Authorization code':'Password','','password',true),'Sign in',async d=>{await token();const r=await fetch('/login',{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded',[csrf.header]:csrf.token},body:new URLSearchParams(d)});if(!r.ok){throw new Error('Unable to sign in. Check your credentials, approval, or account lockout.');}await token();me=await api('/api/me');say('');navigation();await home();});button('Create account',register);button('Recover / change password',recover,view,true);}
function register(){heading('Create your account','Create your applicant profile. This educational prototype uses fictional information only.');form('<div class="fields">'+[['username','Username'],['password','Password','password'],['first_name','First name'],['last_name','Last name'],['email','Email','email'],['phone','Phone'],['net_id','NetID (if applicable)'],['question1','Security question 1'],['answer1','Answer 1','password'],['question2','Security question 2'],['answer2','Answer 2','password']].map(([n,l,t])=>field(n,l,'',t||'text',n!=='net_id')).join('')+'</div>','Request account',async d=>{await api('/api/register',d,'POST');login();say('Account created. Ask the administrator to approve it before signing in.');});}
function recover(){
 const bootstrapAdmin=me?.role==='ADMIN'&&me.username==='admin';
 heading('Change password',bootstrapAdmin?'The bootstrap administrator account has random recovery answers, so normal recovery is intentionally unavailable. Use administrator maintenance from another administrator account to set its password.':'Enter the answers to the two security questions you chose during registration. Five failed recovery attempts require an administrator unlock.');
 if(bootstrapAdmin){button('Back to applications',applications,view,true);return;}
 form(field('username','Username',me?.username||'','text',true)+field('answer1',me?.question1||'Answer to security question 1','','password',true)+field('answer2',me?.question2||'Answer to security question 2','','password',true)+field('password','New password (12+ characters)','','password',true),'Change password',async d=>{await api('/api/recover',d,'POST');say('Password changed.');});
}
async function catalog(){
 programs=await api('/api/programs');
 heading('Find your graduate program','Explore graduate programs, compare requirements, and begin your next chapter.');
 if(['ADMIN','ADVISOR'].includes(me.role)){button('Add program',()=>editProgram({}));}
 const grid=document.createElement('div');grid.className='grid';view.append(grid);
 for(const p of programs){
  const c=document.createElement('article');c.className='card';
  c.innerHTML=`<span class="tag">${esc(p.level)}</span><span class="tag">${esc(p.campus)}</span><h2>${esc(p.name)}</h2><p>${esc(p.description)}</p><p><strong>${esc(p.college)}</strong> · ${esc(p.term)}</p><p><strong>Deadline:</strong> ${esc(calendarDate(p.deadline))} · <strong>Fee:</strong> $${esc(p.fee)}</p>`;
  const title=c.querySelector('h2');
  if(title){title.tabIndex=0;title.setAttribute('role','link');title.setAttribute('aria-label',`View program details for ${p.name}`);title.onclick=()=>programDetails(p);title.onkeydown=e=>{if(e.key==='Enter'||e.key===' '){e.preventDefault();programDetails(p);}};}
  grid.append(c);
  button('View program details',()=>programDetails(p),c,true);
  if(['STUDENT','APPLICANT'].includes(me.role)){button('Apply to this program',()=>startApplication(p),c);}
  if(me.role==='ADMIN'||(me.role==='ADVISOR'&&p.can_edit)){button('Edit program',()=>editProgram(p),c,true);button('Tuition and requirements',()=>programRequirements(p),c,true);}
 }
}
function programDetails(p){
 heading(p.name,`${p.level} · ${p.college}`);
 const details=document.createElement('section');details.className='card';
 details.innerHTML=`<p>${esc(p.description)}</p><p><strong>Campus:</strong> ${esc(p.campus)}</p><p><strong>Available terms:</strong> ${esc(p.term)}</p><p><strong>Admission requirements:</strong> ${esc(p.requirements)}</p><p><strong>Application deadline:</strong> ${esc(calendarDate(p.deadline))}</p><p><strong>Application fee:</strong> $${esc(p.fee)}</p><p><strong>Supplemental questions:</strong> ${esc(p.questions||'None listed')}</p><p><strong>Other requirements:</strong> ${esc(p.other_requirements||'None')}</p><p><strong>Structured questions:</strong> ${esc((JSON.parse(p.question_definitions||'[]')).map(q=>q.label).join('; ')||'None')}</p><p><strong>Program contact:</strong> ${esc(p.contact)}</p>`;
 view.append(details);
 if(['STUDENT','APPLICANT'].includes(me.role)){button('Apply to this program',()=>startApplication(p));}
 if(me.role==='ADMIN'||(me.role==='ADVISOR'&&p.can_edit)){button('Edit program',()=>editProgram(p),view,true);button('Tuition and requirements',()=>programRequirements(p),view,true);}
 button('Back to programs',catalog,view,true);
}
async function startApplication(p){
 const result=await api('/api/applications',{program_id:String(p.id)},'POST');
 const application=await api(`/api/applications/${result.id}`);
 if(application.status==='IN_PROCESS'){
  await editApplication(application);
  say(result.existing?'A draft already exists for this program and term. Continue your application below.':'Your application draft is ready. Enter your information below.');
 }else{
  await viewApplication(result.id);
  say('An application already exists for this program. Review its current status below.');
 }
}
function editProgram(p){
 const editing=Boolean(p.id);
 heading(editing?'Edit graduate program':'Create a graduate program',editing?'Update program information and requirements. Changes appear in the catalog immediately.':'Publish a graduate program to the catalog for prospective applicants.');
 const intro=document.createElement('div');intro.className='panel-note';intro.textContent=editing?'You are editing an existing degree program. Changes may affect information displayed to current applicants.':'All fields marked required must be completed before the program can be created.';view.append(intro);
 const html='<fieldset class="form-group"><legend>Program details</legend><div class="fields">'
 +field('name','Program name',p.name,'text',true)+select('level','Degree level',['Masters','Doctorate'],p.level)
 +field('college','College',p.college,'text',true)+select('campus','Campus',['Main','Online','Distance'],p.campus)
 +field('term','Application term',p.term,'text',true)+field('deadline','Application deadline',p.deadline,'date',true)
 +'<label>Application fee (USD)<input name="fee" type="number" min="0" step="0.01" max="999999" value="'+esc(p.fee??0)+'" required></label>'
 +field('contact','Program contact email or information',p.contact,'text',true)+'</div></fieldset>'
 +'<fieldset class="form-group"><legend>About this degree</legend>'
 +'<label>Description <span aria-hidden="true">*</span><textarea name="description" maxlength="4000" required>'+esc(p.description)+'</textarea></label>'
 +'<label>Admission requirements <span aria-hidden="true">*</span><textarea name="requirements" maxlength="4000" required>'+esc(p.requirements)+'</textarea></label>'
 +area('questions','Supplemental questions (optional)',p.questions)+'</fieldset>';
 form(html,editing?'Save changes':'Create program',async d=>{if(editing){d.id=String(p.id);}await api('/api/programs',d,'POST');await catalog();say(editing?'Program updated successfully.':'New graduate program created successfully.');});
 button('Cancel and return to programs',catalog,view,true);
}
function applicationCardActions(card,application){
 button('View application',()=>viewApplication(application.id),card);
 if(['ADMIN','ADVISOR'].includes(me.role)&&application.decision==='UNDECIDED'){
  button('Edit application',()=>api(`/api/applications/${application.id}`).then(editApplication),card,true);
 }
 button('Status and messages',()=>applicationStatus(application.id),card,true);
 if(['ADMIN','ADVISOR'].includes(me.role)){
  button('Recommendation invitations',()=>invitation(application),card,true);
 }
 if(['ADMIN','ADVISOR','REVIEWER'].includes(me.role)){
  button('Recommendation letters',()=>letters(application.id),card,true);
  button('Review progress',()=>reviews(application.id),card,true);
 }
 if(['ADMIN','ADVISOR','REVIEWER'].includes(me.role)){button('Submit review',()=>editReview(application.id),card);}
 if(['ADMIN','ADVISOR'].includes(me.role)){button('Communicate status',()=>communicate(application.id),card,true);}
 if(me.role==='ADMIN'){button('Status / final decision',()=>decisionForm(application.id),card,true);}
}
async function applications(){
 if(['STUDENT','APPLICANT'].includes(me.role)){return applicantDashboard();}
 const list=await api('/api/applications');
 heading('Applications',me.role==='ADMIN'?'Administrator view of application records.':'Applications available to your role and assignments.');
 button('Filter applications',filterApplications,view,true);
 if(!list.length){view.insertAdjacentHTML('beforeend','<p>No applications are available to your account.</p>');}
 for(const a of list){
  const c=document.createElement('article');c.className='card';
  c.innerHTML=`<span class="tag">${esc(applicationStatusLabel(a.status))}</span><h2>${esc(a.applicant_name||'Applicant')} · ${esc(a.program_name)} </h2><p><strong>Application ID:</strong> ${esc(a.id)}</p><p><strong>Email:</strong> ${esc(a.email||'Not provided')}</p><p><strong>Term:</strong> ${esc(a.term)} · <strong>Campus:</strong> ${esc(a.campus)}</p><p><strong>Decision:</strong> ${esc(decisionLabel(a.decision))}</p><p><strong>Submission date:</strong> ${a.submitted_at?esc(timestamp(a.submitted_at)):'Not submitted'}</p><p><strong>Last updated:</strong> ${esc(timestamp(a.updated_at))}</p>`;
  view.append(c);
  applicationCardActions(c,a);
 }
}
async function filterApplications(){
 programs=await api('/api/programs');
 heading('Filter applications','Filter the applications your account is authorized to view. You can combine multiple criteria.');
 const terms=[...new Set(programs.map(p=>p.term).filter(Boolean))].sort(compareText);
 const html='<div class="fields">'
  +filterSelect('program','Graduate degree',programs.map(p=>p.name).sort(compareText))
  +field('applicant','Applicant name')
  +filterSelect('gender','Applicant gender',['Female','Male','Other','Prefer not to say'])
  +field('residence','Country of legal residence')
  +filterSelect('campus','Campus',['Main','Online','Distance'])
  +filterSelect('term','Term',terms)
  +filterSelectPairs('status','Application status',[['IN_PROCESS','Pending / In Process'],['SUBMITTED','Submitted'],['IN_REVIEW','In Review']])
  +filterSelectPairs('decision','Decision',[['UNDECIDED','Undecided'],['RECOMMEND','Department recommends'],['ADMIT','Admitted'],['DENY','Denied'],['DEFER','Deferred'],['INTENT_TO_MATRICULATE','Intent to Matriculate']])
  +'</div>';
 form(html,'Apply filters',async filters=>{
  const query=new URLSearchParams(Object.entries(filters).filter(([,value])=>String(value||'').trim()!=='')).toString();
  const rows=await api('/api/applications/search'+(query?'?'+query:''));
  heading('Filtered applications',`${rows.length} application(s) match your filters.`);
  button('Change filters',filterApplications,view,true);
  if(!rows.length)view.insertAdjacentHTML('beforeend','<p>No applications match the selected criteria.</p>');
  for(const a of rows){
   const card=document.createElement('article');card.className='card';
   card.innerHTML=`<h2>${esc(a.program_name)} · #${a.id}</h2><p><strong>Applicant:</strong> ${esc(a.applicant_name)}</p><p><strong>Gender:</strong> ${esc(a.gender||'Not provided')} · <strong>Legal residence:</strong> ${esc(a.residence||'Not provided')}</p><p>${esc(a.campus)} · ${esc(a.term)}</p><p><strong>Status:</strong> ${esc(a.status)} · <strong>Decision:</strong> ${esc(a.decision)}</p>`;
   view.append(card);
   button('View application',()=>viewApplication(a.id),card);
   button('Status and messages',()=>applicationStatus(a.id),card,true);
   if(['STUDENT','APPLICANT'].includes(me.role)&&a.decision==='UNDECIDED')button(a.status==='IN_PROCESS'?'Edit draft':'Edit application',()=>api(`/api/applications/${a.id}`).then(editApplication),card,true);
   if(me.role==='REVIEWER')button('Submit review',()=>editReview(a.id),card,true);
   if(['ADMIN','ADVISOR'].includes(me.role))button('Recommendation invitations',()=>invitation(a),card,true);
  }
 },view);
 button('Back to applications',applications,view,true);
}
const requiredApplicationFields=[
 ['full_name','Full name'],['email','Email'],['mailing_address','Mailing address'],['phone','Phone'],
 ['degree','Degree earned or pursuing'],['university','University or institution'],['statement','Personal statement'],['references','References']
];
function applicationStatusLabel(status){return {IN_PROCESS:'In progress',SUBMITTED:'Submitted',IN_REVIEW:'In review'}[status]||status||'Unknown';}
function decisionLabel(decision){return {UNDECIDED:'Undecided',ADMIT:'Admitted',DENY:'Denied',DEFER:'Deferred'}[decision]||decision||'Unknown';}
function applicationErrors(values){
 const errors=[];
 for(const [fieldName,label] of requiredApplicationFields){if(!String(values[fieldName]||'').trim()){errors.push({field:fieldName,message:`${label} is required.`});}}
 const email=String(values.email||'').trim();
 if(email&&!validEmail(email)){errors.push({field:'email',message:'Email must be a valid email address.'});}
 const referenceCount=String(values.references||'').split(/\r?\n/).filter(line=>line.trim()).length;
 if(String(values.references||'').trim()&&referenceCount<3){errors.push({field:'references',message:'Provide at least three references, one per line.'});}
 return errors;
}
function validEmail(email){
 const at=email.indexOf('@');
 const dot=email.indexOf('.',at+1);
 if(at<=0||at!==email.lastIndexOf('@')||dot<=at+1||dot===email.length-1)return false;
 for(const character of email){if(/\s/.test(character))return false;}
 return true;
}
function clearApplicationErrors(f){
 f.querySelector('.validation-summary')?.remove();
 for(const control of f.querySelectorAll('[aria-invalid="true"]')){
  control.removeAttribute('aria-invalid');
  control.removeAttribute('aria-describedby');
  control.closest('label')?.querySelector('.field-error')?.remove();
 }
}
function showApplicationErrors(f,errors){
 clearApplicationErrors(f);
 const summary=document.createElement('section');summary.className='validation-summary';summary.setAttribute('role','alert');summary.setAttribute('aria-labelledby','application-error-heading');
 const title=document.createElement('h2');title.id='application-error-heading';title.textContent=`Please correct ${errors.length} application ${errors.length===1?'field':'fields'} before submitting.`;summary.append(title);
 const list=document.createElement('ul');
 for(const error of errors){
  const fieldName=applicationErrorField(error);
  const message=typeof error==='string'?error:error.message;
  const item=document.createElement('li');item.textContent=message;list.append(item);
  if(fieldName){
   const control=f.elements.namedItem(fieldName);
   if(control){
    const errorId=`error-${fieldName}`;
    control.setAttribute('aria-invalid','true');control.setAttribute('aria-describedby',errorId);
    const fieldError=document.createElement('span');fieldError.id=errorId;fieldError.className='field-error';fieldError.textContent=message;
    control.after(fieldError);
   }
  }
 }
 summary.append(list);f.prepend(summary);
 const firstInvalid=f.querySelector('[aria-invalid="true"]');
 if(firstInvalid){firstInvalid.scrollIntoView({behavior:'smooth',block:'center'});firstInvalid.focus();}
}
function applicationErrorField(error){
 if(typeof error!=='string'){return error.field;}
 const field=requiredApplicationFields.find(([,label])=>error.startsWith(label));
 if(field){return field[0];}
 return /references/i.test(error)?'references':undefined;
}
function confirmApplicationSubmission(programName){
 const dialog=document.createElement('dialog');dialog.className='confirmation-dialog';dialog.setAttribute('aria-labelledby','submission-dialog-title');
 dialog.innerHTML='<h2 id="submission-dialog-title">Confirm application submission</h2><p>Submitting this application officially sends it to the university for review. You may continue to edit it while a final admission decision has not been recorded.</p><div class="dialog-actions"></div>';
 const actions=dialog.querySelector('.dialog-actions');
 const context=document.createElement('p');context.className='dialog-program';context.textContent=`Program: ${programName}`;actions.before(context);
 return new Promise(resolve=>{
  dialog.addEventListener('close',()=>{const confirmed=dialog.returnValue==='confirm';dialog.remove();resolve(confirmed);},{once:true});
  button('Cancel',()=>dialog.close('cancel'),actions,true);
  button('Confirm submission',()=>dialog.close('confirm'),actions);
  document.body.append(dialog);dialog.showModal();
 });
}
function submissionConfirmation(result){
 heading('Application submitted','Your application has been sent for review.');
 const card=document.createElement('section');card.className='submission-success';
 const title=document.createElement('h2');title.textContent='Submission confirmed';card.append(title);
 const message=document.createElement('p');message.textContent=result.message;card.append(message);
 for(const [label,value] of [
  ['Graduate program',result.program_name],['Application ID',result.application_id],
  ['Date submitted',formatTimestamp(result.submitted_at)],['Status',applicationStatusLabel(result.status)]
 ]){
  const line=document.createElement('p');line.innerHTML=`<strong>${esc(label)}:</strong> ${esc(value)}`;card.append(line);
 }
 view.append(card);button('Return to dashboard',applicantDashboard);
}

async function users(){
 const list=await api('/api/users');
 heading('User administration','Approve or reject account requests. Each decision records the administrator and time.');
 list.sort((a,b)=>(a.approval_status==='PENDING'?0:1)-(b.approval_status==='PENDING'?0:1)||compareText(a.last_name,b.last_name)||compareText(a.first_name,b.first_name));
 for(const u of list){
  const c=document.createElement('article');c.className='card';
  c.innerHTML=`<h2>${esc(u.first_name)} ${esc(u.last_name)} <small>(${esc(u.username)})</small></h2><p>${esc({APPROVED:'Enabled',PENDING:'Pending approval',REJECTED:'Rejected'}[u.approval_status])} · ${esc(u.role)} · Failed logins: ${u.failures}</p>`;
  view.append(c);
  if(me.role==='IT'&&['ADMIN','IT'].includes(u.role))continue;
  if(u.approval_status==='PENDING'){
   for(const [decision,label] of [['APPROVE','Approve'],['REJECT','Reject']]){
    button(label,async()=>{await api(`/api/users/${u.id}/review`,{decision},'POST');await users();say(`${u.username}: account ${decision==='APPROVE'?'approved':'rejected'}.`);},c);
   }
  }
  button('Manage user',()=>editUser(u),c);button('Decision history',()=>reviewHistory(u),c,true);
 }
}
async function reviewHistory(u){
 const records=await api(`/api/users/${u.id}/reviews`);
 heading('Decision history for '+u.username,'Account approval and rejection decisions, newest first.');
 if(!records.length){view.insertAdjacentHTML('beforeend','<p>No decisions recorded.</p>');}
 for(const r of records){const p=document.createElement('p');p.textContent=`${r.decision==='APPROVE'?'Approved':'Rejected'} by ${r.administrator} · ${timestamp(r.created_at)}`;view.append(p);}
 button('Back to users',users);
}
function editUser(u){heading('Manage '+u.username,'Administrators change roles. Authorized IT staff can update nonprivileged accounts.');form('<div class="fields">'+field('first_name','First name',u.first_name,'text',true)+field('last_name','Last name',u.last_name,'text',true)+field('email','Email',u.email,'email',true)+field('phone','Phone',u.phone,'text',true)+select('role','Role',['STUDENT','APPLICANT','ADMIN','ADVISOR','REVIEWER','IT','REFERENCE','SPONSOR','DONOR'],u.role)+select('approved','Account approved',['false','true'],String(u.approved))+select('unlock','Reset login/recovery lockout',['false','true'],'false')+field('net_id','NetID',u.net_id)+field('password','Optional new password','','password')+'</div>','Save user',async d=>{await api('/api/users/'+u.id,d,'POST');await users();say('User updated.');});}
async function home(){
 if(me.role==='REFERENCE')return referenceLetter();
 if(me.role==='IT')return support();
 if(['STUDENT','APPLICANT'].includes(me.role))return applicantDashboard();
 if(['ADMIN','STUDENT','APPLICANT','ADVISOR','REVIEWER'].includes(me.role))return catalog();
 heading('Account','No functions are assigned to this role. Contact an administrator.');
}
function calendarDate(value){
 if(!value)return 'No deadline specified';
 const date=new Date(`${String(value).slice(0,10)}T00:00:00Z`);
 return Number.isNaN(date.getTime())?'Date unavailable':new Intl.DateTimeFormat('en-US',{month:'long',day:'numeric',year:'numeric',timeZone:'UTC'}).format(date);
}
function formatTimestamp(value){
 if(!value)return 'Not available';
 const text=String(value);
 const normalized=/([zZ]|[+-]\d{2}:\d{2})$/.test(text)?text:`${text.replace(' ','T').replace(/\.(\d{1,3})\d*$/,'$1')}Z`;
 const date=new Date(normalized);
 if(Number.isNaN(date.getTime()))return 'Date unavailable';
 return new Intl.DateTimeFormat('en-US',{month:'long',day:'numeric',year:'numeric',hour:'numeric',minute:'2-digit',timeZoneName:'short',timeZone:'America/Phoenix'}).format(date);
}
function timestamp(value){return formatTimestamp(value);}
function reportCellValue(row,key){
 if(key==='status'){return applicationStatusLabel(row[key]);}
 if(key==='decision'){return decisionLabel(row[key]);}
 if(key==='submitted_at'||key==='updated_at'){return row[key]?timestamp(row[key]):'Not submitted';}
 return row[key]||'—';
}
function deadlineBadge(state,request=false){
 let label='';
 if(state==='OVERDUE'){label=request?'Overdue':'Deadline passed';}
 else if(state==='TODAY'){label='Due today';}
 return label?` <span class="tag deadline-alert">${label}</span>`:'';
}
function applicationOverview(a){
 return `<p><span class="tag">${esc(a.status_label)}</span> Decision: <strong>${esc(a.decision_label)}</strong></p>
 <p>${esc(a.term)} · ${esc(a.campus)}</p>
 <p><strong>Program deadline:</strong> ${esc(calendarDate(a.program_deadline))}${deadlineBadge(a.deadline_state)}</p>
 <p class="muted">Application last updated: ${esc(timestamp(a.updated_at))}</p>`;
}
function requestList(requests,where,id,canResolve=false){
 for(const r of requests){
  const item=document.createElement('article');item.className='information-request';
  item.innerHTML=`<p class="message-body">${esc(r.body)}</p><p><strong>${r.status==='RESOLVED'?'Resolved':'Action required'}</strong> · ${r.due_date?'Due '+esc(calendarDate(r.due_date)):'No deadline specified'}${deadlineBadge(r.deadline_state,true)}</p>
  <p class="muted">Requested: ${esc(timestamp(r.created_at))}${r.resolved_at?' · Resolved: '+esc(timestamp(r.resolved_at)):''}</p>`;
  where.append(item);
  if(canResolve&&r.status==='OPEN')button('Mark resolved',async()=>{await api(`/api/applications/${id}/requests/${r.id}/resolve`,undefined,'POST');await applicationStatus(id);say('Information request resolved.');},item,true);
 }
}
async function applicantDashboard(){
 const list=await api('/api/dashboard');
 heading('My application dashboard','Your application status, deadlines and requests for information.');
 button('Refresh dashboard',applicantDashboard,view,true);
  button('Filter my applications',filterApplications,view,true);
 if(!list.length){view.insertAdjacentHTML('beforeend','<p>You have no applications yet. Browse programs to get started.</p>');button('Browse programs',catalog);return;}
 for(const a of list){
  const card=document.createElement('article');card.className='card';
  card.innerHTML=`<h2>${esc(a.program_name)} · #${a.id}</h2>${applicationOverview(a)}<h3>Outstanding actions (${a.outstanding_count})</h3>`;
  view.append(card);
  const open=a.requests.filter(r=>r.status==='OPEN');
  if(open.length)requestList(open,card,a.id);
  else card.insertAdjacentHTML('beforeend','<p>No outstanding requests for information.</p>');
  const latest=a.messages.at(-1);
  if(latest)card.insertAdjacentHTML('beforeend',`<h3>Latest message</h3><p class="message-body">${esc(latest.body)}</p><p class="muted">${esc(timestamp(latest.created_at))}</p>`);
  else card.insertAdjacentHTML('beforeend','<p>No messages yet.</p>');
  button('Status and messages',()=>applicationStatus(a.id),card);
  if(a.decision==='UNDECIDED'){
   button(a.status==='IN_PROCESS'?'Edit draft':'Edit application',()=>api(`/api/applications/${a.id}`).then(editApplication),card,true);
   card.insertAdjacentHTML('beforeend','<p class="muted">You may edit this application until a final admission decision is recorded. Contact your program advisor to arrange recommendation invitations.</p>');
  }else button('View application',()=>viewApplication(a.id),card,true);
 }
}
async function applicationStatus(id){
 const a=await api(`/api/applications/${id}/summary`);
 heading(`${a.program_name} · Application #${a.id}`,'Current status, information requests and message history.');
 view.insertAdjacentHTML('beforeend',applicationOverview(a));
 button('Refresh status',()=>applicationStatus(id),view,true);
 button(['STUDENT','APPLICANT'].includes(me.role)?'Back to dashboard':'Back to applications',applications,view,true);
 const canManage=['ADMIN','ADVISOR'].includes(me.role);
 const open=a.requests.filter(r=>r.status==='OPEN'),resolved=a.requests.filter(r=>r.status==='RESOLVED');
 const actions=document.createElement('section');actions.innerHTML=`<h2>Outstanding actions (${open.length})</h2>`;view.append(actions);
 if(open.length)requestList(open,actions,id,canManage);
 else actions.insertAdjacentHTML('beforeend','<p>No outstanding requests for information.</p>');
 if(resolved.length){const history=document.createElement('section');history.innerHTML='<h2>Resolved requests</h2>';view.append(history);requestList(resolved,history,id);}
 if(canManage){
  const section=document.createElement('section');section.innerHTML='<h2>Request information</h2><p>The applicant will see this request and its deadline.</p>';view.append(section);
  form(area('body','Information needed and how to provide it')+field('due_date','Response deadline (optional)','','date'),'Send information request',async data=>{await api(`/api/applications/${id}/requests`,data,'POST');await applicationStatus(id);say('Information request sent.');},section);
 }
 const messages=document.createElement('section');messages.innerHTML='<h2>Messages</h2>';view.append(messages);
 if(!a.messages.length)messages.insertAdjacentHTML('beforeend','<p>No messages for this application yet.</p>');
 for(const m of [...a.messages].reverse()){
  const article=document.createElement('article');article.className='information-request';
  article.innerHTML=`<p class="muted">${esc(timestamp(m.created_at))}</p><p class="message-body">${esc(m.body)}</p>`;messages.append(article);
 }
}
function myAccount(){
 heading('My account','Update your contact information.');
 form(field('first_name','First name',me.first_name,'text',true)+field('last_name','Last name',me.last_name,'text',true)+field('email','Email',me.email,'email',true)+field('phone','Phone',me.phone,'text',true)+field('net_id','NetID',me.net_id),'Save account',async data=>{await api('/api/me',data,'POST');me=await api('/api/me');say('Account updated.');});
}
async function reports(){
 const programList=await api('/api/programs');
 const terms=[...new Set(programList.map(p=>p.term).filter(Boolean))].sort(compareText);
 heading('Application reports','Generate an online application report and download the same filtered results as CSV.');
 const section=document.createElement('section');view.append(section);
 const f=document.createElement('form');
 f.innerHTML='<div class="fields">'
  +'<label>Report type<select name="report_type"><option value="STATUS">Degree Applicant Status Report</option><option value="CURRENT">Current Degree Applicants Report</option></select></label>'
  +filterSelect('program','Graduate degree',programList.map(p=>p.name).sort(compareText))
  +field('applicant','Applicant name')
  +filterSelect('gender','Applicant gender',['Female','Male','Other','Prefer not to say'])
  +field('residence','Country of legal residence')
  +filterSelect('campus','Campus',['Main','Online','Distance'])
  +filterSelect('term','Term',terms)
  +filterSelectPairs('status','Application status',[['IN_PROCESS','Pending / In Process'],['SUBMITTED','Submitted'],['IN_REVIEW','In Review']])
  +filterSelectPairs('decision','Decision',[['UNDECIDED','Undecided'],['RECOMMEND','Department recommends'],['ADMIT','Admitted'],['DENY','Denied'],['DEFER','Deferred'],['INTENT_TO_MATRICULATE','Intent to Matriculate']])
  +'</div>';
 const submit=document.createElement('button');submit.textContent='Generate report';f.append(submit);section.append(f);
 const results=document.createElement('section');view.append(results);
 async function loadReport(filters={}){
  const query=new URLSearchParams(Object.entries(filters).filter(([,value])=>String(value||'').trim()!=='')).toString();
  const rows=await api('/api/reports/applications'+(query?'?'+query:''));
  results.replaceChildren();
  const headingNode=document.createElement('h2');headingNode.textContent=`Report results (${rows.length})`;results.append(headingNode);
  const csv=document.createElement('a');csv.href='/api/reports/applications.csv'+(query?'?'+query:'');csv.textContent='Download CSV';csv.download='ua-gdas-application-report.csv';csv.className='secondary';results.append(csv);
  if(!rows.length){results.insertAdjacentHTML('beforeend','<p>No applications match the selected criteria.</p>');return;}
  const table=document.createElement('table');
  table.innerHTML='<thead><tr><th>Applicant</th><th>Program</th><th>Gender</th><th>Legal residence</th><th>Campus</th><th>Term</th><th>Status</th><th>Decision</th><th>Date submitted</th><th>Last updated</th></tr></thead>';
  const body=document.createElement('tbody');
  for(const row of rows){const tr=document.createElement('tr');for(const key of ['applicant_name','program_name','gender','residence','campus','term','status','decision','submitted_at','updated_at']){const td=document.createElement('td');td.textContent=reportCellValue(row,key);tr.append(td);}body.append(tr);}
  table.append(body);results.append(table);
 }
 f.onsubmit=async e=>{e.preventDefault();submit.disabled=true;try{await loadReport(Object.fromEntries(new FormData(f)));}catch(error){say(error.message);}finally{submit.disabled=false;}};
 await loadReport();
}

async function reviews(id){
 const rows=await api(`/api/applications/${id}/reviews`);heading('Review progress for application #'+id,'Review recommendations are separate from final admission decisions.');
 if(!rows.length)view.insertAdjacentHTML('beforeend','<p>No reviews available.</p>');
 for(const r of rows){const c=document.createElement('article');c.className='card';c.innerHTML=`<h2>${esc(r.username||'Reviewer #'+r.reviewer_id)}</h2><p>${esc(r.review_status)} · ${esc(r.recommendation||'No recommendation yet')}</p><p>${esc(r.comments)}</p><p>Due: ${esc(r.due_date||'Not scheduled')}</p>`;view.append(c);}
 button('Back to applications',applications);
}
async function editReview(id){
 const rows=await api(`/api/applications/${id}/reviews`),r=rows.find(row=>row.reviewer_id===me.id)||{};
 heading('Review application #'+id,'Your review cannot change the final admission decision.');
 form(area('comments','Review comments',r.comments)+select('recommendation','Recommendation',['RECOMMEND','DO_NOT_RECOMMEND','DEFER'],r.recommendation)+select('review_status','Review status',['IN_PROGRESS','COMPLETED'],r.review_status),'Save review',async data=>{await api(`/api/applications/${id}/reviews`,data,'POST');await reviews(id);say('Review saved.');});
}
function communicate(id){
 heading('Application #'+id+' status message','This message will be visible to the student and staff authorized to access this application.');
 form(area('body','Status message'),'Send status message',async data=>{await api(`/api/applications/${id}/messages`,data,'POST');await applications();say('Status message saved.');});
}
async function decisionForm(id){
 const a=await api(`/api/applications/${id}`);heading('Application #'+id,'Graduate College administration. A final decision closes draft editing and review updates.');
 if(a.decision!=='UNDECIDED'){say('Final decision already recorded: '+a.decision);button('Back to applications',applications);return;}
 const allowed=a.status==='IN_PROCESS'?['IN_PROCESS','SUBMITTED']:['IN_PROCESS','SUBMITTED','IN_REVIEW'];
 const statusForm=form(select('status','Application status',allowed,a.status)+(a.status==='IN_PROCESS'?'':field('due_date','Review completion deadline','','date')),'Update status',async data=>{
  if(data.status!=='IN_REVIEW'){delete data.due_date;}
  try{await api(`/api/applications/${id}/status`,data,'POST');await decisionForm(id);say('Application status updated.');}
  catch(e){throw new Error(e.errors?.length?`${e.message} ${e.errors.join(' ')}`:e.message);}
 });
 const dueInput=statusForm.elements?.namedItem?.('due_date'),statusSelect=statusForm.elements?.namedItem?.('status');
 if(dueInput&&statusSelect){
  const syncDue=()=>{const needsDue=statusSelect.value==='IN_REVIEW';dueInput.disabled=!needsDue;dueInput.required=needsDue;const wrap=dueInput.closest?.('label');if(wrap){wrap.hidden=!needsDue;}};
  statusSelect.addEventListener?.('change',syncDue);syncDue();
 }
 form(select('decision','Final admission decision',['ADMIT','DENY','DEFER'],'ADMIT'),'Record final decision',async data=>{if(!confirm(`Record ${data.decision} as the final decision for application #${id}?`))return;await api(`/api/applications/${id}/decision`,data,'POST');await applications();say('Final decision recorded.');});
}
async function viewApplication(id){
 const a=await api(`/api/applications/${id}`);
 heading(`${a.program_name} · Application #${id}`,`Read-only application view · ${applicationStatusLabel(a.status)} · ${decisionLabel(a.decision)}`);
 const metadata=document.createElement('section');metadata.className='card';metadata.innerHTML=`<h2>Application details</h2><p><strong>Program:</strong> ${esc(a.program_name)}</p><p><strong>Term:</strong> ${esc(a.term)} · <strong>Campus:</strong> ${esc(a.campus)}</p><p><strong>Application status:</strong> ${esc(applicationStatusLabel(a.status))}</p><p><strong>Decision:</strong> ${esc(decisionLabel(a.decision))}</p><p><strong>Submitted:</strong> ${a.submitted_at?esc(timestamp(a.submitted_at)):'Not submitted'}</p>`;view.append(metadata);
 const details=JSON.parse(a.details);
 const labels={full_name:'Full name',mailing_address:'Mailing address',degree:'Degree earned or pursuing',field_of_study:'Field of study / major',university:'University or institution',degree_type:'Degree type',degree_received:'Graduation date'};
 for(const [name,value] of Object.entries(details)){
  const p=document.createElement('p');p.textContent=`${labels[name]||name.replaceAll('_',' ')}: ${typeof value==='object'?JSON.stringify(value,null,2):value}`;view.append(p);
 }
 if(['ADMIN','ADVISOR','STUDENT','APPLICANT'].includes(me.role)&&a.decision==='UNDECIDED')button('Edit application',()=>editApplication(a));
 await supportingFiles(a,view);
 button('Back to applications',applications);
}
async function letters(id){
 const list=await api(`/api/applications/${id}/letters`);
 heading('Recommendation letters for application #'+id,'Confidential letters available within your assigned access.');
 if(!list.length)view.insertAdjacentHTML('beforeend','<p>No letters submitted.</p>');
 for(const letter of list){
  const c=document.createElement('article');c.className='card';
  const name=[letter.recommender_name,letter.recommender_email].filter(Boolean).join(' · ')||'Recommender';
  const type=letter.file_name?letter.file_name.split('.').pop().toUpperCase():'Text';
  c.innerHTML=`<h2>${esc(letter.applicant_first_name)} ${esc(letter.applicant_last_name)} · Application #${id}</h2><p><strong>Program:</strong> ${esc(letter.program_name)}</p><p><strong>Recommender:</strong> ${esc(name)}</p><p><strong>Submitted:</strong> ${esc(timestamp(letter.created_at))}</p><p><strong>Submission type:</strong> ${esc(type)}</p>`;
  if(letter.file_name){
   const link=document.createElement('a');link.href=`/api/applications/${id}/letters/${letter.id}/download`;link.textContent=`Download attachment: ${letter.file_name} (${Math.ceil(letter.file_size/1024)} KB)`;link.download=letter.file_name;link.className='button secondary';c.append(link);
  }else{
   const details=document.createElement('details');const summary=document.createElement('summary');summary.textContent='View letter';const body=document.createElement('p');body.className='message-body';body.textContent=letter.body;details.append(summary,body);c.append(details);
  }
  view.append(c);
 }
 button('Back to applications',applications);
}

async function support(){
 const list=await api('/api/support/accounts');heading('Account support','Reset login and recovery lockouts. Account approval and roles are managed by administrators.');
 for(const u of list){
  const c=document.createElement('article');c.className='card';
  c.innerHTML=`<h2>${esc(u.username)}</h2><p>Failed logins: ${esc(u.failures)} · Failed recovery attempts: ${esc(u.recovery_failures)}</p>`;
  view.append(c);button('Reset lockout',async()=>{await api(`/api/support/accounts/${u.id}/unlock`,undefined,'POST');await support();say('Account lockout reset.');},c);
 }
}
function deliveryLabel(status){return {PENDING:'Pending / outcome unconfirmed',PREVIEW:'Preview only (email not sent)',SMTP_ACCEPTED:'Accepted by mail server',FAILED:'Send failed'}[status]||status;}
async function invitation(a){
 const list=await api(`/api/applications/${a.id}/invitations`);
 heading(`Recommendation invitations · ${a.applicant_name||'Applicant'} · Application #${a.id}`,a.program_name||'Graduate program');
 const intro=document.createElement('p');intro.className='muted';intro.textContent='Invite a recommender with a unique login and authorization code. Resending replaces the old code and its access.';view.append(intro);
 form(field('recommender_name','Recommender name (optional)')+field('email','Recommender email','','email',true)+field('deadline','Recommendation deadline (Arizona date)','','date',true)+area('instructions','Request details and what the letter should address'),'Send invitation',async data=>{
  const result=await api(`/api/applications/${a.id}/invitations`,data,'POST');await invitation(a);invitationDelivery(result);
 });
 if(!list.length)view.insertAdjacentHTML('beforeend','<p>No invitations have been issued for this application.</p>');
 for(const item of list){
  const card=document.createElement('article');card.className='card';
  card.innerHTML=`<h2>${esc(item.recommender_name||'Recommender')}</h2><p><strong>Email:</strong> ${esc(item.email)}</p><p><strong>Status:</strong> ${esc(item.state)} · <strong>Login:</strong> ${esc(item.login_name)}</p><p><strong>Recommendation deadline:</strong> ${esc(calendarDate(item.deadline))}</p><p><strong>Date sent:</strong> ${esc(timestamp(item.created_at))}</p><p><strong>Date completed:</strong> ${item.completed_at?esc(timestamp(item.completed_at)):'Not completed'}</p><p><strong>Code expires:</strong> ${esc(timestamp(item.expires_at))}</p><p class="message-body">${esc(item.instructions)}</p><h3>Delivery history</h3>`;
  view.append(card);
  for(const attempt of item.deliveries){const p=document.createElement('p');p.textContent=`${timestamp(attempt.created_at)} · ${deliveryLabel(attempt.status)}${attempt.completed_at?' · Completed: '+timestamp(attempt.completed_at):''}${attempt.error_code?' · '+attempt.error_code:''}`;card.append(p);}
  if(item.state!=='SUBMITTED')button('Resend invitation',()=>{
   heading('Resend to '+item.email,'The old authorization code and sessions will lose access, even if the new email cannot be sent.');
   form(field('recommender_name','Recommender name (optional)',item.recommender_name)+field('deadline','Recommendation deadline',item.deadline,'date',true)+area('instructions','Request details',item.instructions),'Resend and replace code',async data=>{
    const result=await api(`/api/applications/${a.id}/invitations/${item.id}/resend`,data,'POST');await invitation(a);invitationDelivery(result);
   });button('Back to invitations',()=>invitation(a),view,true);
  },card,true);
 }
 button('Back to applications',applications,view,true);
}
function invitationDelivery(result){
 say(deliveryLabel(result.delivery_status)+(result.delivery_status==='FAILED'?'. Check mail configuration, then resend.':''),
  result.delivery_status==='FAILED'?'error':'success');
 if(result.email_preview){
  const section=document.createElement('section');section.className='email-preview';
  const brand=document.createElement('div');brand.className='email-preview-brand';brand.textContent='THE UNIVERSITY OF ARIZONA · GRADUATE COLLEGE';section.append(brand);
  const title=document.createElement('h2');title.textContent='Recommendation request email preview';section.append(title);
  const noticeText=document.createElement('p');noticeText.className='preview-notice';noticeText.textContent='Preview only. No email was sent. This one-time preview includes the generated authorization code so it can be delivered securely through your configured channel.';section.append(noticeText);
  const address=document.createElement('p');address.innerHTML=`<strong>To:</strong> ${esc(result.email_preview.to)}`;section.append(address);
  const subject=document.createElement('p');subject.innerHTML=`<strong>Subject:</strong> ${esc(result.email_preview.subject)}`;section.append(subject);
  const preview=document.createElement('pre');preview.textContent=result.email_preview.body;section.append(preview);view.append(section);
 }
}
async function referenceLetter(){
 if(me.invitation_account){
  const request=await api('/api/reference/invitation');
  heading('Recommendation for '+request.first_name+' '+request.last_name,request.program_name);
  view.insertAdjacentHTML('beforeend',`<p><strong>Recommendation deadline:</strong> ${esc(calendarDate(request.deadline))}</p><p>Authorization expires: ${esc(timestamp(request.expires_at))}</p><p class="message-body">${esc(request.instructions)}</p>`);
  const typed=document.createElement('section');typed.innerHTML='<h2>Type your recommendation</h2>';view.append(typed);
  form(area('body','Recommendation letter (maximum 4,000 characters)'),'Submit typed letter',async data=>{
   await api('/api/reference/letters',data,'POST');await api('/logout',undefined,'POST');me=null;await token();navigation();login();say('Your recommendation letter has been submitted. This invitation can no longer be used.');
  },typed);
  const uploadSection=document.createElement('section');uploadSection.innerHTML='<h2>Upload a recommendation letter</h2><p>Accepted formats: PDF, Microsoft Word DOC, and DOCX. Maximum file size: 10 MB. Submitting a file consumes this invitation.</p>';
  const upload=document.createElement('form');
  upload.innerHTML='<label>Recommendation letter file<input type="file" name="file" accept=".pdf,.doc,.docx" required></label><button type="submit">Upload and submit letter</button>';
  upload.onsubmit=async e=>{
   e.preventDefault();const submit=upload.querySelector('button');submit.disabled=true;
   try{const data=new FormData(upload);await apiMultipart('/api/reference/letters/upload','POST',data);await api('/logout',undefined,'POST');me=null;await token();navigation();login();say('Your uploaded recommendation letter has been submitted. This invitation can no longer be used.');}
   catch(error){say(error.message);}finally{submit.disabled=false;}
  };
  uploadSection.append(upload);view.append(uploadSection);return;
 }
 heading('Submit your recommendation letter','For an older invitation, enter the token addressed to your account email. New invitations use their unique login and authorization code.');
 form(field('token','Legacy invitation token','','password',true)+area('body','Recommendation letter (maximum 4,000 characters)'),'Submit letter',async data=>{
  await api('/api/reference/letters',data,'POST');await referenceLetter();say('Your letter has been submitted.');
 });
}

function choice(name,label,items){
 return `<label>${esc(label)}<select name="${esc(name)}" required>${items.map(([id,text])=>`<option value="${esc(id)}">${esc(text)}</option>`).join('')}</select></label>`;
}
async function assignments(){
 const [people,programList,applicationList,current]=await Promise.all([api('/api/users'),api('/api/programs'),api('/api/applications'),api('/api/assignments')]);
 heading('Assignments','Grant or remove advisor access to programs and reviewer access to individual applications.');
 for(const [type,resources,entries,key] of [
  ['ADVISOR',programList.map(p=>[p.id,p.name]),current.advisors,'program_id'],
  ['REVIEWER',applicationList.map(a=>[a.id,`Application #${a.id}`]),current.reviewers,'application_id']]){
  const peopleForRole=people.filter(u=>u.role===type&&u.approved).map(u=>[u.id,u.username]);
  const section=document.createElement('section');view.append(section);section.innerHTML=`<h2>${type==='ADVISOR'?'Program advisors':'Application reviewers'}</h2>`;
  if(peopleForRole.length&&resources.length)form(choice('account_id','Account',peopleForRole)+choice('resource_id',type==='ADVISOR'?'Program':'Application',resources),'Assign access',async data=>{
   await api('/api/assignments',{...data,type,assigned:'true'},'POST');await assignments();say('Assignment saved.');
  },section);
  else section.insertAdjacentHTML('beforeend','<p>An approved account with this role and a record to assign are required.</p>');
  for(const entry of entries){
   const row=document.createElement('p');row.textContent=`${people.find(u=>u.id===entry.account_id)?.username||entry.account_id} — ${resources.find(([id])=>id===entry[key])?.[1]||entry[key]} `;section.append(row);
   button('Remove access',async()=>{await api('/api/assignments',{type,account_id:String(entry.account_id),resource_id:String(entry[key]),assigned:'false'},'POST');await assignments();say('Assignment removed.');},row,true);
  }
 }
}
async function initializePortal(){
 await token();
 try{me=await api('/api/me');}
 catch(error){if(![401,403].includes(error.status)){throw error;}}
 navigation();
 if(me){await home();}
 else{login();}
}
initializePortal().catch(error=>say(error.message,'error'));

function yesNo(name,label,value){const v=typeof value==='boolean'?String(value):({yes:'true',y:'true',no:'false',n:'false'}[String(value).toLowerCase()]||value);return `<label>${esc(label)}<select name="${esc(name)}"><option value="">Choose…</option>${option('true','Yes',v==='true')}${option('false','No',v==='false')}</select></label>`;}
function inputValue(value){return value==='true'?true:value==='false'?false:value;}
function recordEditor(where,title,records,columns,max){
 const section=document.createElement('fieldset');section.innerHTML=`<legend>${esc(title)}</legend>`;where.append(section);
 const rows=document.createElement('div');section.append(rows);
 function add(record={}){if(rows.children.length>=max){say(`Maximum ${max} records.`,'error');return;}const row=document.createElement('fieldset');row.originalRecord=record;row.dataset.recordRow='true';row.innerHTML='<div class="fields">'+columns.map(([key,label,type])=>field(key,label,record[key]??'',type||'text')).join('')+'</div>';for(const control of row.querySelectorAll('input'))control.removeAttribute('id');rows.append(row);button('Remove',()=>row.remove(),row,true);}
 for(const record of records)add(record);
 button('Add '+title.toLowerCase().replace(/s$/,''),()=>add(),section,true);
 return ()=>Array.from(rows.children).map(row=>({...row.originalRecord,...Object.fromEntries(Array.from(row.querySelectorAll('input')).map(el=>[el.name,el.value]))}));
}
async function editApplication(a){
 const d=JSON.parse(a.details||'{}'),req=await api(`/api/programs/${a.program_id}/requirements`);
 heading(a.program_name||`Application #${a.id}`,'Save an incomplete draft at any time. Complete the fields and upload supporting documents before submitting.');
 const f=document.createElement('form');f.noValidate=true;view.append(f);
 const personal=[['full_name','Full name'],['pronoun','Preferred pronoun (optional)'],['gender','Gender (optional)'],['mailing_address','Mailing address'],['email','Email','email'],['phone','Phone'],['date_of_birth','Date of birth','date'],['citizenship','Citizenship'],['country_of_birth','Country of birth'],['residence','Legal residence country'],['visa','Visa (if applicable)'],['prior_ua','Previous UA affiliation (if applicable)']];
 f.innerHTML='<fieldset><legend>Personal information</legend><div class="fields">'+personal.map(([key,label,type])=>field(key,label,d[key],type||'text')).join('')+select('ethnicity','Ethnicity',['','Caucasian','Hispanic','Black','European','Asian','Indian','American Indian','Arabic/Middle Eastern','Other'],d.ethnicity)+yesNo('military','US military affiliation',d.military)+yesNo('tuition','Resident tuition eligibility',d.tuition)+yesNo('international','International applicant',d.international)+'</div></fieldset>';
 const getEducation=recordEditor(f,'Education records',Array.isArray(d.education)?d.education:[d.degree?d:{}],[['degree','Degree name'],['university','University'],['degree_type','Degree type'],['credits','Total credits','number'],['degree_start','Start date','date'],['degree_received','Graduation / anticipated date','date'],['gpa','GPA','number'],['gpa_scale','GPA scale (default 4)','number']],20);
 const refs=Array.isArray(d.reference_contacts)?d.reference_contacts:[{},{},{}];
 const getReferences=recordEditor(f,'Reference contacts',refs,[['name','Name'],['title','Title'],['affiliation','Affiliation'],['email','Email','email'],['phone','Phone (optional)']],20);
 const supplemental=document.createElement('fieldset');supplemental.innerHTML='<legend>Statement and supplemental information</legend>'+area('statement','Personal statement',d.statement)+yesNo('has_sponsor','Do you have a program sponsor?',d.has_sponsor)+field('sponsor_name','Sponsor name',d.sponsor_name)+field('sponsor_contact','Sponsor contact',d.sponsor_contact)+yesNo('has_ta_ra','TA or RA experience?',d.has_ta_ra)+area('ta_ra_details','TA / RA program, location and experience',d.ta_ra_details)+yesNo('requires_funding','Do you require funding?',d.requires_funding)+yesNo('tuition_scholarship_sufficient','Would a tuition scholarship be sufficient?',d.tuition_scholarship_sufficient)+field('english_test_date','English test month (international applicants)',d.english_test_date,'month')+field('english_score','English test score (international applicants)',d.english_score,'number');f.append(supplemental);
 const questions=document.createElement('fieldset');questions.innerHTML='<legend>Program questions</legend>';f.append(questions);
 const answerControls=[];
 for(const q of req.question_definitions){const box=document.createElement('div'),name='answer_'+q.id,value=d.answers?.[q.id];
 box.innerHTML=q.type==='CHOICE'?select(name,q.label,['',...q.options],value):q.type==='BOOLEAN'?yesNo(name,q.label,value):q.type==='TEXT'?area(name,q.label,value):field(name,q.label,value,'number');
 const control=box.querySelector('input,select,textarea');if(q.type==='NUMBER'){control.step='any';if(q.min!==undefined)control.min=q.min;if(q.max!==undefined)control.max=q.max;}if(q.max_length)control.maxLength=q.max_length;
 questions.append(box);answerControls.push({q,box,control});}
 if(!answerControls.length)questions.append(document.createTextNode('No additional structured questions.'));
 if(a.questions){const note=document.createElement('p');note.textContent=a.questions;questions.append(note);questions.insertAdjacentHTML('beforeend',area('supplemental','Additional answers / notes',d.supplemental));}
 function updateConditions(){for(const {q,box,control} of answerControls){box.hidden=Boolean(q.when)&&inputValue(f.elements.namedItem(q.when.field)?.value)!==q.when.equals;control.disabled=box.hidden;}}
 f.addEventListener('change',updateConditions);updateConditions();
 const errors=document.createElement('div');errors.setAttribute('role','alert');f.append(errors);
 function values(){const result={...d};for(const el of f.querySelectorAll('input,select,textarea')){if(el.closest('[data-record-row]'))continue;if(personal.some(([key])=>key===el.name)||['ethnicity','military','tuition','international','statement','has_sponsor','sponsor_name','sponsor_contact','has_ta_ra','ta_ra_details','requires_funding','tuition_scholarship_sufficient','english_test_date','english_score','supplemental'].includes(el.name))result[el.name]=inputValue(el.value);}
 result.education=getEducation().map(row=>{if(row.gpa_scale==='')delete row.gpa_scale;return row;});result.reference_contacts=getReferences();result.answers={...(d.answers||{})};for(const {q,control} of answerControls){if(control.disabled)continue;result.answers[q.id]=q.type==='NUMBER'&&control.value!==''?Number(control.value):q.type==='BOOLEAN'?inputValue(control.value):control.value;}return result;}
 async function persist(submit){errors.replaceChildren();try{const result=await api(`/api/applications/${a.id}`+(submit?'/submit':''),values(),'POST');if(submit){submissionConfirmation(result);say('Application submitted.');}else say('Draft saved.');}catch(e){const list=document.createElement('ul');for(const message of e.errors||[e.message]){const li=document.createElement('li');li.textContent=message;list.append(li);}errors.append(list);errors.scrollIntoView?.({block:'center'});say(e.message,'error');}}
 const save=document.createElement('button');save.type='submit';save.textContent='Save draft';f.append(save);f.onsubmit=async event=>{event.preventDefault();save.disabled=true;try{await persist(false);}finally{save.disabled=false;}};
 if(['STUDENT','APPLICANT'].includes(me.role)&&a.status==='IN_PROCESS'&&a.decision==='UNDECIDED')button('Submit application',async()=>{if(!await confirmApplicationSubmission(a.program_name||'this program'))return;await persist(true);},f);
 await supportingFiles(a,view);
 button('Back to applications',applications,view,true);
}
async function supportingFiles(a,where){
 const section=document.createElement('section');section.className='card';section.innerHTML='<h2>Supporting documents</h2><p>PDF, DOC or DOCX; maximum 10 MB. Transcript and resume are required; international applicants also need English test evidence.</p>';where.append(section);
 const list=document.createElement('div');section.append(list);
 const editable=['ADMIN','ADVISOR','STUDENT','APPLICANT'].includes(me.role)&&a.decision==='UNDECIDED';
 const upload=document.createElement('form');
 if(editable){upload.innerHTML=select('document_type','Document category',['TRANSCRIPT','RESUME','ESSAY','ENGLISH_TEST'],'TRANSCRIPT')+'<label>File<input name="file" type="file" accept=".pdf,.doc,.docx" required></label><label>Replace existing file (optional)<select name="replace_id"><option value="">Add new file</option></select></label><button>Upload file</button>';section.append(upload);upload.onsubmit=async event=>{event.preventDefault();const b=upload.querySelector('button');b.disabled=true;try{const data=new FormData(upload);if(!data.get('replace_id'))data.delete('replace_id');await apiMultipart(`/api/applications/${a.id}/documents`,'POST',data);upload.reset();await refresh();say('File uploaded.');}catch(e){say(e.message,'error');}finally{b.disabled=false;}};}
 async function refresh(){const files=await api(`/api/applications/${a.id}/documents`);list.replaceChildren();if(editable)upload.elements.namedItem('replace_id').innerHTML='<option value="">Add new file</option>'+files.map(file=>option(String(file.id),file.file_name)).join('');if(!files.length)list.textContent='No files uploaded.';
 for(const file of files){const row=document.createElement('p'),link=document.createElement('a');link.href=`/api/applications/${a.id}/documents/${file.id}`;link.textContent=file.file_name;row.append(link,document.createTextNode(` — ${file.document_type} (${Math.ceil(file.file_size/1024)} KB) `));list.append(row);if(editable)button('Delete',async()=>{if(!globalThis.confirm('Delete this supporting file?'))return;await api(`/api/applications/${a.id}/documents/${file.id}`,undefined,'DELETE');await refresh();say('File deleted.');},row,true);}}
 await refresh();
}
async function programRequirements(p){
 const data=await api(`/api/programs/${p.id}/requirements`);heading('Program requirements',p.name);
 const f=document.createElement('form');f.innerHTML=field('tuition_resident','Resident tuition per unit (USD)',data.tuition_resident??'','number')+field('tuition_nonresident','Nonresident tuition per unit (USD)',data.tuition_nonresident??'','number')+area('other_requirements','Other requirements',data.other_requirements)+'<fieldset><legend>Additional required files</legend>'+['TRANSCRIPT','RESUME','ESSAY','ENGLISH_TEST'].map(type=>`<label><input type="checkbox" name="document" value="${type}" ${data.required_documents.includes(type)?'checked':''}>${type}</label>`).join('')+'</fieldset>';view.append(f);for(const input of f.querySelectorAll('input[type=number]')){input.step='0.01';input.min='0';}
 const columns=[['id','Stable question ID'],['label','Question label']];
 const section=document.createElement('fieldset');section.innerHTML='<legend>Tailored questions</legend>';f.append(section);const rows=document.createElement('div');section.append(rows);
 function add(q={}){const row=document.createElement('fieldset');row.innerHTML=columns.map(([key,label])=>field(key,label,q[key])).join('')+select('type','Answer type',['TEXT','NUMBER','BOOLEAN','CHOICE'],q.type||'TEXT')+yesNo('required','Required?',q.required??false)+area('options','Choice options (one per line)',q.options?.join('\n'))+field('min','Numeric minimum (optional)',q.min,'number')+field('max','Numeric maximum (optional)',q.max,'number')+field('max_length','Text character limit (optional)',q.max_length,'number')+select('condition','Show when (optional)',['','international','has_sponsor','has_ta_ra','requires_funding'],q.when?.field)+yesNo('equals','Condition value',q.when?.equals??true);rows.append(row);button('Remove question',()=>row.remove(),row,true);}
 data.question_definitions.forEach(add);button('Add question',()=>add(),section,true);
 const submit=document.createElement('button');submit.textContent='Save requirements';f.append(submit);f.onsubmit=async event=>{event.preventDefault();submit.disabled=true;try{const values=Object.fromEntries(new FormData(f));const definitions=Array.from(rows.children).map(row=>{const get=name=>row.querySelector(`[name="${name}"]`).value;const q={id:get('id'),label:get('label'),type:get('type'),required:get('required')==='true'};if(q.type==='CHOICE')q.options=get('options').split(/\r?\n/).map(s=>s.trim()).filter(Boolean);for(const key of q.type==='NUMBER'?['min','max']:q.type==='TEXT'?['max_length']:[])if(get(key)!=='')q[key]=Number(get(key));if(get('condition'))q.when={field:get('condition'),equals:get('equals')==='true'};return q;});await api(`/api/programs/${p.id}/requirements`,{tuition_resident:values.tuition_resident||null,tuition_nonresident:values.tuition_nonresident||null,other_requirements:values.other_requirements,required_documents:Array.from(f.querySelectorAll('[name=document]:checked')).map(el=>el.value),question_definitions:definitions},'PUT');say('Requirements saved.');}catch(e){say(e.message,'error');}finally{submit.disabled=false;}};button('Back to programs',catalog,view,true);
}
function changeOwnPassword(){heading('Change password','After saving, sign in again with your new password.');form(field('current_password','Current password','','password',true)+field('password','New password (12+ characters)','','password',true),'Save password',async values=>{await api('/api/me/password',values,'POST');me=null;csrf=null;navigation();login();say('Password changed. Sign in again.');});}

