const fs = require('node:fs');
const vm = require('node:vm');
const test = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');

// Small DOM stand-in for UI behavior checks; browser layout remains a manual check.
class Element {
  constructor(tag) {
    this.tag=tag;this.children=[];this.textContent='';this._html='';this.attributes={};this.parent=null;
    this.dataset={};this.className='';this.classList={add:()=>{},toggle:()=>{},remove:()=>{}};
  }
  append(...children) { for(const child of children){child.parent=this;this.children.push(child);} }
  after(...elements) {
    if(!this.parent)return;
    const siblings=this.parent.children;
    let index=siblings.indexOf(this)+1;
    for(const element of elements){element.parent=this.parent;siblings.splice(index++,0,element);}
  }
  prepend(child) { child.parent=this;this.children.unshift(child); }
  replaceChildren(...children) { this.children=[];this.append(...children); }
  set innerHTML(value) { this._html=value;this.children=[]; }
  get innerHTML() { return this._html; }
  insertAdjacentHTML(_, value) { this._html += value; }
  insertAdjacentElement(_, child) { child.parent=this.parent;if(this.parent)this.parent.children.splice(this.parent.children.indexOf(this)+1,0,child); }
  setAttribute(name,value) { this.attributes[name]=String(value); }
  getAttribute(name) { return this.attributes[name]??null; }
  removeAttribute(name) { delete this.attributes[name]; }
  querySelector(selector) {
    return all(this).slice(1).find(node=>selector.startsWith('.')?node.className===selector.slice(1):
      selector==='[aria-invalid="true"]'?node.getAttribute('aria-invalid')==='true':
      selector.startsWith('h')?node.tag===selector: false)||null;
  }
  querySelectorAll(selector) {
    if(selector==='[aria-invalid="true"]')return all(this).filter(node=>node.getAttribute('aria-invalid')==='true');
    return [];
  }
  closest(selector) { return selector==='label'&&this.parent?.tag==='label'?this.parent:null; }
  scrollIntoView() { this.scrolled=true; }
  focus() { this.focused=true; }
}
function all(element) { return [element, ...element.children.flatMap(all)]; }
function text(element) { return all(element).map(e => e.innerHTML + e.textContent).join('\n'); }
function buttons(element) { return all(element).filter(e => e.tag === 'button').map(e => e.textContent); }
const summary = () => ({id:1,program_id:4,program_name:'Engineering',term:'Fall 2027',campus:'Main',
  status:'IN_REVIEW',status_label:'In review',decision:'UNDECIDED',decision_label:'Undecided',
  updated_at:'2026-10-28T12:00:00',program_deadline:'2027-06-01',deadline_state:'UPCOMING',outstanding_count:1,
  requests:[{id:2,body:'Please confirm your address.',status:'OPEN',due_date:'2026-10-27',deadline_state:'OVERDUE',created_at:'2026-10-26T09:00:00'}],
  messages:[{id:3,body:'We received your application.',created_at:'2026-10-25T09:00:00'}]});

async function browser(role='STUDENT', applications=[summary()]) {
  const nodes = Object.fromEntries(['#nav','#view','#notice'].map(k => [k,new Element('div')]));
  const calls = [];
  const context = vm.createContext({
    document:{querySelector:k=>nodes[k],createElement:tag=>new Element(tag)},
    URLSearchParams, FormData:class { constructor(form) { return Object.entries(form.values || {}); } }, confirm:()=>false,
    fetch:async (route, options={}) => {
      calls.push({route,options});
      let body;
      if(route==='/api/csrf') body={token:'csrf',header:'X-CSRF-TOKEN'};
      else if(route==='/api/me') body={role,username:'alice'};
      else if(route==='/api/dashboard') body=applications;
      else if(route==='/api/programs') body=[];
      else if(route==='/api/applications' && options.method==='POST') body={id:10,existing:true};
      else if(route==='/api/applications/10') body={id:10,program_id:4,program_name:'Engineering',status:'IN_PROCESS',
        decision:'UNDECIDED',details:'{}',term:'Fall 2027',campus:'Main',deadline:'2027-06-01',fee:90,
        requirements:'Transcript',questions:'Goals',contact:'grad@example.test'};
      else if(route==='/api/applications/1/summary') body=applications[0];
      else if(route==='/api/applications/1/requests' && options.method==='POST') body=null;
      else if(route==='/api/applications/1/requests/2/resolve' && options.method==='POST') body=null;
      else throw Error('Unexpected or private endpoint: '+route);
      return {ok:true,json:async()=>body,text:async()=>body===null?'':JSON.stringify(body)};
    }
  });
  await vm.runInContext(fs.readFileSync(path.join(__dirname,'../../main/resources/static/app.js'),'utf8'),context);
  assert.equal(nodes['#notice'].textContent,'');
  return {nodes,calls,run:source=>vm.runInContext(source,context)};
}

test('student and legacy applicant land on their dashboard with canonical labels and deadline actions',async()=>{
  for(const role of ['STUDENT','APPLICANT']) {
    const page=await browser(role);
    assert.ok(buttons(page.nodes['#nav']).includes('Dashboard'));
    const output=text(page.nodes['#view']);
    for(const value of ['My application dashboard','In review','Undecided','June 1, 2027','Outstanding actions (1)','Overdue','Please confirm your address.']) assert.ok(output.includes(value),value);
    assert.ok(buttons(page.nodes['#view']).includes('Edit application'));
    assert.ok(!buttons(page.nodes['#view']).includes('Mark resolved'));
    assert.ok(!page.calls.some(c=>/reviews|letters|assignments/.test(c.route)));
  }
});

test('empty dashboard offers program browsing and refresh',async()=>{
  const page=await browser('STUDENT',[]);
  assert.ok(text(page.nodes['#view']).includes('You have no applications yet'));
  assert.ok(buttons(page.nodes['#view']).includes('Browse programs'));
  const refresh=all(page.nodes['#view']).find(e=>e.textContent==='Refresh dashboard');
  await refresh.onclick();
  assert.equal(page.calls.filter(c=>c.route==='/api/dashboard').length,2);
});

test('final decisions show read-only access and status history without resolving controls',async()=>{
  const a=summary();a.decision='ADMIT';a.decision_label='Admitted';a.outstanding_count=0;
  a.requests[0].status='RESOLVED';a.requests[0].deadline_state='RESOLVED';a.requests[0].resolved_at='2026-10-28T10:00:00';
  const page=await browser('STUDENT',[a]);
  assert.ok(buttons(page.nodes['#view']).includes('View application'));
  assert.ok(!buttons(page.nodes['#view']).includes('Edit draft'));
  await page.run('applicationStatus(1)');
  const output=text(page.nodes['#view']);
  assert.ok(output.includes('Admitted'));assert.ok(output.includes('Resolved requests'));
  assert.ok(output.includes('October 28, 2026'));
  assert.ok(output.includes('MST'));
  assert.ok(!output.includes('Overdue'));
  assert.ok(!all(page.nodes['#view']).some(e=>e.tag==='form'));
});

test('message history shows newest first and escapes message and request content',async()=>{
  const a=summary();a.messages.push({id:4,body:'<script>private()</script>',created_at:'2026-10-28T15:00:00'});
  a.requests[0].body='<img src=x onerror=alert(1)>';
  const page=await browser('STUDENT',[a]);
  await page.run('applicationStatus(1)');
  const output=text(page.nodes['#view']);
  assert.ok(output.includes('&lt;script&gt;'));assert.ok(output.includes('&lt;img'));
  assert.ok(!output.includes('<script>'));assert.ok(!output.includes('<img'));
  assert.ok(output.indexOf('&lt;script&gt;')<output.indexOf('We received your application.'));
  assert.ok(page.calls.every(c=>!c.route.includes('/reviews')));
});

test('authorized staff can create and resolve requests from status view',async()=>{
  for(const role of ['ADMIN','ADVISOR']) {
    const page=await browser(role);
    await page.run('applicationStatus(1)');
    const form=all(page.nodes['#view']).find(e=>e.tag==='form');
    assert.ok(form);
    form.values={body:'Confirm contact information',due_date:'2027-01-10'};
    await form.onsubmit({preventDefault(){}});
    const created=page.calls.find(c=>c.route==='/api/applications/1/requests');
    assert.deepEqual(JSON.parse(created.options.body),form.values);
    assert.equal(created.options.headers['X-CSRF-TOKEN'],'csrf');
    const resolve=all(page.nodes['#view']).find(e=>e.textContent==='Mark resolved');
    await resolve.onclick();
    assert.ok(page.calls.some(c=>c.route==='/api/applications/1/requests/2/resolve' && c.options.method==='POST'));
  }
});

test('program details expose the database fields and apply action',async()=>{
  const page=await browser('STUDENT',[]);
  await page.run("programDetails({id:4,name:'Engineering',level:'Masters',college:'Engineering',description:'<img src=x onerror=alert(1)>',campus:'Main',term:'Fall 2027',requirements:'Transcript',deadline:'2027-06-01',fee:90,questions:'Goals',contact:'grad@example.test'})");
  const output=text(page.nodes['#view']);
  for(const value of ['Engineering','Masters','Transcript','June 1, 2027','grad@example.test','&lt;img']) assert.ok(output.includes(value),value);
  assert.ok(!output.includes('<img src=x'));
  assert.ok(buttons(page.nodes['#view']).includes('Apply to this program'));
  assert.ok(buttons(page.nodes['#view']).includes('Back to programs'));
});

test('starting an existing application continues the same draft instead of creating another',async()=>{
  const page=await browser('STUDENT',[]);
  await page.run("editApplication=async a=>{heading(a.program_name,'Draft');button('Save draft',()=>{});};startApplication({id:4,name:'Engineering'})");
  assert.equal(page.calls.filter(call=>call.route==='/api/applications'&&call.options.method==='POST').length,1);
  assert.ok(buttons(page.nodes['#view']).includes('Save draft'));
  assert.ok(page.nodes['#notice'].textContent.includes('Continue your application'));
  assert.ok(text(page.nodes['#view']).includes('Engineering'));
});

test('required indicators and submission validation cover all backend-required fields',async()=>{
  const page=await browser('STUDENT',[]);
  const indicator=page.run("field('full_name','Full name','', 'text', true)");
  assert.ok(indicator.includes('required-marker'));
  assert.ok(indicator.includes('aria-required=\"true\"'));
  const errors=Array.from(page.run("applicationErrors({email:'bad',references:'one reference'})"));
  assert.equal(errors.length,8);
  assert.ok(errors.some(error=>error.field==='email'&&error.message.includes('valid email')));
  assert.ok(errors.some(error=>error.field==='references'&&error.message.includes('three references')));
});

test('email validation handles long malformed values and preserves valid addresses',async()=>{
  const page=await browser('STUDENT',[]);
  const result=page.run(`
    const invalid=applicationErrors({email:'a'.repeat(50000)+'@'+'b'.repeat(50000)});
    const valid=applicationErrors({email:'applicant+test@example.test'});
    ({invalid:invalid.some(error=>error.field==='email'),valid:!valid.some(error=>error.field==='email')});
  `);
  assert.equal(result.invalid,true);
  assert.equal(result.valid,true);
});

test('submission errors are associated with fields and focus the first invalid control',async()=>{
  const page=await browser('STUDENT',[]);
  const result=page.run(`
    const validationForm=document.createElement('form');
    const label=document.createElement('label');
    const control=document.createElement('input');control.name='full_name';label.append(control);validationForm.append(label);
    validationForm.elements={namedItem:()=>control};
    showApplicationErrors(validationForm,[{field:'full_name',message:'Full name is required.'}]);
    ({invalid:control.getAttribute('aria-invalid'),description:control.getAttribute('aria-describedby'),
      focused:control.focused,scrolled:control.scrolled,summary:validationForm.querySelector('.validation-summary')!==null});
  `);
  assert.equal(result.invalid,'true');
  assert.equal(result.description,'error-full_name');
  assert.equal(result.focused,true);
  assert.equal(result.scrolled,true);
  assert.equal(result.summary,true);
});

