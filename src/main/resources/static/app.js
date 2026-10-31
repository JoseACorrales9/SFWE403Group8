let me=null,csrf=null,programs=[],programAccess={};
const view=document.querySelector('#view'),nav=document.querySelector('#nav'),notice=document.querySelector('#notice');
const esc=x=>String(x??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
function say(s){notice.textContent=s;}
async function token(){csrf=await (await fetch('/api/csrf')).json();}
async function api(path,method='GET',data){if(!csrf)await token();const r=await fetch(path,{method,headers:{'Content-Type':'application/json',[csrf.header]:csrf.token},body:data===undefined?undefined:JSON.stringify(data)});if(!r.ok){let e;try{e=await r.json();}catch{}throw Error(e?.message||`Request failed (${r.status}). Check your login and permissions.`);}const t=await r.text();return t?JSON.parse(t):null;}
function button(text,fn,where=view,secondary=false){const b=document.createElement('button');b.type='button';b.textContent=text;if(secondary)b.className='secondary';b.onclick=()=>Promise.resolve().then(fn).catch(e=>say(e.message));where.append(b);return b;}
function field(name,label,value='',type='text',required=false){return `<label>${esc(label)}<input aria-label="${esc(label)}" name="${esc(name)}" type="${type}" value="${esc(value)}" ${required?'required':''} maxlength="${type==='password'?72:4000}"></label>`;}
function select(name,label,options,value){return `<label>${esc(label)}<select aria-label="${esc(label)}" name="${name}">${options.map(x=>`<option ${x===value?'selected':''}>${esc(x)}</option>`).join('')}</select></label>`;}
function area(name,label,value=''){return `<label>${esc(label)}<textarea aria-label="${esc(label)}" name="${name}" maxlength="4000" rows="6">${esc(value)}</textarea></label>`;}
function form(html,submit,action,where=view){const f=document.createElement('form');f.innerHTML=html;const b=document.createElement('button');b.textContent=submit;f.append(b);f.onsubmit=async e=>{e.preventDefault();say('');b.disabled=true;try{await action(Object.fromEntries(new FormData(f)));}catch(e){say(e.message);}finally{b.disabled=false;}};where.append(f);return f;}
function heading(title,subtitle){say('');view.innerHTML=`<h1>${esc(title)}</h1><p class="muted">${esc(subtitle)}</p>`;}
function navigation(){nav.replaceChildren();if(!me){button('Sign in',login,nav);button('Create account',register,nav,true);return;}button('Programs',catalog,nav,true);button('Applications',applications,nav,true);button('Change password',recover,nav,true);if(me.role==='ADMIN')button('Users',users,nav,true);button('Sign out',async()=>{await api('/logout','POST');me=null;await token();navigation();login();},nav);}
function login(){heading('Your next chapter starts here.','Sign in to browse graduate programs and manage your application. New accounts need administrator approval.');form(field('username','Username','','text',true)+field('password','Password','','password',true),'Sign in',async d=>{await token();const r=await fetch('/login',{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded',[csrf.header]:csrf.token},body:new URLSearchParams(d)});if(!r.ok)throw Error('Unable to sign in. Check your credentials, approval, or account lockout.');await token();me=await api('/api/me');say('');navigation();await catalog();});button('Create account',register);button('Recover / change password',recover,view,true);}
function register(){heading('Create your account','Use fictional data for this course prototype. Passwords must have at least 12 characters.');form('<div class="fields">'+[['username','Username'],['password','Password','password'],['first_name','First name'],['last_name','Last name'],['email','Email','email'],['phone','Phone'],['net_id','NetID (if applicable)'],['question1','Security question 1'],['answer1','Answer 1','password'],['question2','Security question 2'],['answer2','Answer 2','password']].map(([n,l,t])=>field(n,l,'',t||'text',n!=='net_id')).join('')+'</div>','Request account',async d=>{await api('/api/register','POST',d);login();say('Account created. Ask the administrator to approve it before signing in.');});}
function recover(){heading('Change password','Enter the answers to the two security questions you chose during registration. Five failed recovery attempts require an administrator unlock.');form(field('username','Username',me?.username||'','text',true)+field('answer1',me?.question1||'Answer to security question 1','','password',true)+field('answer2',me?.question2||'Answer to security question 2','','password',true)+field('password','New password (12+ characters)','','password',true),'Change password',async d=>{await api('/api/recover','POST',d);say('Password changed.');});}
const defaultQuestions = [
  'Do you have a sponsor in this program? If yes, provide their name and contact information.',
  'Do you have TA or RA experience? If yes, describe the institution, location and program.',
  'Do you need funding? If yes, would a tuition scholarship provide sufficient funding?',
  'International applicants: provide the month and year of your English proficiency test.',
  'International applicants: provide proof of your English proficiency score.'
].join('\n');
async function catalog(){
  [programs,programAccess]=await Promise.all([api('/api/programs'),api('/api/program-access')]);
  heading('Find your graduate program','Explore emulated programs, requirements, terms and application deadlines.');
  if(programAccess.can_create)button('Add program',()=>editProgram({}));
  const grid=document.createElement('div');grid.className='grid';view.append(grid);
  for(const p of programs){
    const c=document.createElement('article');c.className='card';
    c.innerHTML=`<span class="tag">${esc(p.level)}</span><h2>${esc(p.name)}</h2><p>${esc(p.description)}</p><p><strong>${esc(p.college)}</strong></p><ul>${p.offerings.map(o=>`<li>${esc(o.campus)} · ${esc(o.term)}</li>`).join('')}</ul><h3>Degree requirements</h3><p class="multiline">${esc(p.requirements)}</p><p>Deadline: ${esc(p.deadline)} · Fee: $${Number(p.fee).toFixed(2)}</p><h3>Supplemental questions</h3><p class="multiline">${esc(p.questions||'None specified.')}</p><h3>Other specific requirements</h3><p class="multiline">${esc(p.other_requirements||'None specified.')}</p><p>${esc(p.contact)}</p>`;
    grid.append(c);
    if(me.role==='APPLICANT')button('Start application',()=>chooseOffering(p),c);
    if(p.can_edit)button('Edit program',()=>editProgram(p),c,true);
  }
}
function chooseOffering(p){
  heading('Start an application',p.name);
  form(`<label>Campus and term<select aria-label="Campus and term" name="offering">${p.offerings.map((o,i)=>`<option value="${i}">${esc(o.campus)} · ${esc(o.term)}</option>`).join('')}</select></label>`, 'Create draft',async d=>{
    const o=p.offerings[Number(d.offering)];
    await api('/api/applications','POST',{program_id:String(p.id),campus:o.campus,term:o.term});
    await applications();say('Application created. Select Edit draft to enter your information.');
  });
  button('Cancel',catalog,view,true);
}
function editProgram(p){
  heading(p.id?'Edit degree program':'Create a degree program','Required fields are marked *. Each offering pairs one campus with one term.');
  const college = me.role==='ADMIN'
    ? field('college','College *',p.college,'text',true)
    : (p.id ? field('college','College *',p.college,'text',true) : select('college','College *',programAccess.colleges,p.college));
  const f=form('<h2>Program details</h2><div class="fields">'+
    field('name','Graduate degree name *',p.name,'text',true)+select('level','Graduate degree level *',['Masters','Doctorate'],p.level)+college+
    field('deadline','Application deadline *',p.deadline,'date',true)+field('fee','Application fee amount ($) *',p.fee??0,'number',true)+
    field('contact','Degree program contact information *',p.contact,'text',true)+'</div>'+
    area('description','Graduate degree description *',p.description)+
    '<h2>Campus and term offerings</h2><p class="muted">Add a row for each supported campus and term. One deadline and fee apply to this program.</p><div id="offerings"></div><div id="offering-actions"></div>'+
    '<h2>Application requirements</h2>'+area('requirements','Graduate degree requirements *',p.requirements)+
    area('questions','Supplemental questions',p.questions??defaultQuestions)+
    area('other_requirements','Other specific requirements (optional)',p.other_requirements),
    p.id?'Save program':'Create program',async d=>{
      const offerings=[...f.querySelectorAll('.offering-row')].map(row=>({campus:row.querySelector('select').value,term:row.querySelector('input').value.trim()}));
      const {id}=await api('/api/programs','POST',{...d,id:p.id??null,offerings});
      await catalog();say(`Program #${id} saved. All fields and offerings were stored.`);
    });
  for(const name of ['description','requirements'])f.elements[name].required=true;
  for(const name of ['name','college','contact'])f.elements[name].maxLength=200;
  f.elements.fee.min='0';f.elements.fee.max='99999999.99';f.elements.fee.step='0.01';
  if(me.role==='ADVISOR'&&p.id)f.elements.college.readOnly=true;
  const rows=f.querySelector('#offerings');
  const addRow=(o={campus:'Main',term:''})=>{
    if(rows.children.length>=24){say('A program can have at most 24 offerings.');return;}
    const row=document.createElement('div');row.className='offering-row';
    row.innerHTML=select('campus','Campus *',['Main','Online','Distance'],o.campus)+field('term','Term offered *',o.term,'text',true);
    row.querySelector('input').maxLength=80;
    button('Remove offering',()=>{if(rows.children.length===1){say('Keep at least one offering.');return;}row.remove();},row,true);
    rows.append(row);
  };
  for(const o of p.offerings||[{campus:'Main',term:''}])addRow(o);
  button('Add offering',()=>addRow(),f.querySelector('#offering-actions'),true);
  button('Cancel',catalog,f,true);
  f.elements.name.focus();
}
async function applications(){programs=await api('/api/programs');const list=await api('/api/applications');heading('Applications',me.role==='ADMIN'?'Administrator view of application records.':'Your saved applications and updates. Draft saving is available; final submission is not yet implemented.');if(!list.length)view.insertAdjacentHTML('beforeend','<p>No applications yet. Browse Programs to get started.</p>');for(const a of list){const c=document.createElement('article');c.className='card';c.innerHTML=`<span class="tag">${esc(a.status)}</span><h2>${esc(programs.find(p=>p.id===a.program_id)?.name||'Program')} · #${a.id}</h2><p>${esc(a.campus)} · ${esc(a.term)}</p><p>Decision: ${esc(a.decision)} · Last saved: ${esc(a.updated_at)}</p>`;view.append(c);button('Edit draft',()=>editApplication(a),c);button('Status messages',async()=>{const messages=await api(`/api/applications/${a.id}/messages`);say(messages.length?messages.map(m=>m.body).join('\n'):'No messages for this application.');},c,true);button('Request recommendation',()=>invitation(a),c,true);}}
function editApplication(a){const d=JSON.parse(a.details);heading('Application #'+a.id,'Save your draft at any time. Document uploads and final submission will be added in the next increment.');const names=[['full_name','Full name'],['pronoun','Preferred pronoun'],['mailing_address','Mailing address'],['email','Email','email'],['phone','Phone'],['date_of_birth','Date of birth','date'],['citizenship','Citizenship'],['country_of_birth','Country of birth'],['residence','Legal residence country'],['visa','Visa (if applicable)'],['military','US military affiliation'],['prior_ua','Previous UA affiliation'],['tuition','Resident tuition eligibility'],['ethnicity','Ethnicity'],['degree','Previous degree'],['university','University'],['degree_type','Degree type'],['credits','Total credits','number'],['degree_start','Degree start','date'],['degree_received','Degree received','date'],['gpa','Cumulative GPA'],['english_test_date','English proficiency test month/year'],['english_score','English proficiency score']];form('<div class="fields">'+names.map(([n,l,t])=>field(n,l,d[n],t||'text')).join('')+'</div>'+area('education_history','Additional education history',d.education_history)+area('statement','Personal statement',d.statement)+area('references','At least three references: names, titles, affiliations and contact information',d.references)+area('supplemental','Supplemental answers: sponsor, TA/RA experience and funding needs',d.supplemental),'Save draft',async data=>{await api(`/api/applications/${a.id}`,'POST',data);say('Draft saved to the database.');});}
function invitation(a){heading('Recommendation invitation','Local delivery simulation. This generates a seven-day credential, but email delivery and the referee submission screen are not implemented yet.');form(field('email','Referee email','','email',true),'Generate invitation',async d=>{const r=await api(`/api/applications/${a.id}/invitations`,'POST',d);say('Simulation credential (shown once): '+r.token+'\nExpires in '+r.expires+'. No email was sent.');});}
async function users(){const list=await api('/api/users');heading('User administration','Approve pending accounts, edit profiles and manage permissions.');for(const u of list){const c=document.createElement('article');c.className='card';c.innerHTML=`<h2>${esc(u.first_name)} ${esc(u.last_name)} <small>(${esc(u.username)})</small></h2><p>${u.approved?'Enabled':'Pending approval'} · ${esc(u.role)} · Failed logins: ${u.failures}</p>`;view.append(c);button('Manage user',()=>editUser(u),c);}}
async function editUser(u){heading('Manage '+u.username,'Only administrators can change roles or approve accounts.');form('<div class="fields">'+field('first_name','First name',u.first_name,'text',true)+field('last_name','Last name',u.last_name,'text',true)+field('email','Email',u.email,'email',true)+field('phone','Phone',u.phone,'text',true)+select('role','Role',['APPLICANT','ADMIN','ADVISOR','REVIEWER','IT','REFERENCE'],u.role)+select('approved','Account approved',['false','true'],String(u.approved))+select('unlock','Reset login/recovery lockout',['false','true'],'false')+field('password','Optional new password','','password')+'</div>','Save user',async d=>{await api('/api/users/'+u.id,'POST',d);await users();say('User updated.');});
  if(u.role==='ADVISOR'){
    const [access,allPrograms]=await Promise.all([api(`/api/users/${u.id}/program-access`),api('/api/programs')]);
    form('<h2>Advisor program permissions</h2><p>College names below allow new program creation. Existing program assignments allow editing. Names must match exactly.</p>'+
      area('colleges','Colleges for new program creation (one per line)',access.colleges.join('\n'))+
      '<fieldset><legend>Existing programs this advisor may edit</legend>'+allPrograms.map(p=>`<label class="check"><input type="checkbox" name="program_${p.id}" ${access.program_ids.includes(p.id)?'checked':''}>${esc(p.name)} · ${esc(p.college)}</label>`).join('')+'</fieldset>',
      'Save program permissions',async d=>{
        await api(`/api/users/${u.id}/program-access`,'POST',{
          colleges:d.colleges.split('\n').map(v=>v.trim()).filter(Boolean),
          program_ids:allPrograms.filter(p=>d[`program_${p.id}`]).map(p=>p.id)
        });say('Advisor program permissions saved.');
      });
  }
}
(async()=>{await token();try{me=await api('/api/me');}catch{}navigation();if(me)await catalog();else login();})().catch(e=>say(e.message));
