const fs = require('node:fs');
const vm = require('node:vm');
const test = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');

// Behavior checks only; this DOM stand-in does not verify browser layout.
class Element {
  constructor(tag) { this.tag=tag; this.children=[]; this.textContent=''; this._html=''; }
  append(...children) { this.children.push(...children); }
  replaceChildren(...children) { this.children=children; }
  set innerHTML(value) { this._html=value; this.children=[]; }
  get innerHTML() { return this._html; }
  insertAdjacentHTML(_, value) { this._html+=value; }
}
const all = e => [e,...e.children.flatMap(all)];
const text = e => all(e).map(n=>n.innerHTML+n.textContent).join('\n');
const click = (page,label) => all(page.nodes['#view']).find(n=>n.tag==='button' && n.textContent===label).onclick();
async function submit(page, values) {
  const form=all(page.nodes['#view']).find(n=>n.tag==='form');
  form.values=values;
  await form.onsubmit({preventDefault(){}});
}
async function browser(role='ADVISOR',state='ACTIVE') {
  const nodes=Object.fromEntries(['#view','#nav','#notice'].map(k=>[k,new Element('div')]));
  const calls=[];
  const context=vm.createContext({
    document:{querySelector:k=>nodes[k],createElement:tag=>new Element(tag)},
    location:{hash:'#recommendation'}, URLSearchParams,
    FormData:class { constructor(form) { return Object.entries(form.values||{}); } },
    fetch:async(route,options={})=>{
      calls.push({route,options});
      let body;
      if(route==='/api/csrf') body={token:'csrf',header:'X-CSRF-TOKEN'};
      else if(route==='/api/me') body={role,username:'ref-test',invitation_account:role==='REFERENCE'};
      else if(route==='/api/programs') body=[];
      else if(route==='/api/applications/1/invitations' && !options.body) body=[{
        id:4,email:'reference@example.test',login_name:'ref-test',state,deadline:'2027-01-15',expires_at:'2027-01-10T12:00:00Z',
        instructions:'Discuss <script>skills</script>',deliveries:[{status:'SMTP_ACCEPTED',created_at:'2027-01-03T12:00:00Z'}]
      }];
      else if(route==='/api/applications/1/invitations' || route==='/api/applications/1/invitations/4/resend') body={
        delivery_status:'PREVIEW',email_preview:{to:'reference@example.test',subject:'Request',body:'Authorization code: secret\n<script>unsafe()</script>'}
      };
      else if(route==='/api/reference/invitation') body={first_name:'Alice',last_name:'Student',program_name:'Engineering',
        deadline:'2027-01-15',expires_at:'2027-01-10T12:00:00Z',instructions:'Discuss <img src=x> skills'};
      else if(['/api/reference/letters','/logout','/login'].includes(route)) body=null;
      else throw Error('Unexpected endpoint: '+route);
      return {ok:true,json:async()=>body,text:async()=>body===null?'':JSON.stringify(body)};
    }
  });
  await vm.runInContext(fs.readFileSync(path.join(__dirname,'../../main/resources/static/app.js'),'utf8'),context);
  assert.equal(nodes['#notice'].textContent,'');
  return {nodes,calls,run:source=>vm.runInContext(source,context)};
}

test('staff invitation form sends request and deadline; preview is plain text and explicitly unsent',async()=>{
  for(const role of ['ADMIN','ADVISOR']) {
    const page=await browser(role);
    await page.run('invitation({id:1})');
    assert.ok(text(page.nodes['#view']).includes('Accepted by mail server'));
    assert.ok(text(page.nodes['#view']).includes('&lt;script&gt;'));
    const values={email:'reference@example.test',deadline:'2027-01-15',instructions:'Discuss research'};
    await submit(page,values);
    const request=page.calls.find(c=>c.route==='/api/applications/1/invitations' && c.options.method==='POST');
    assert.deepEqual(JSON.parse(request.options.body),values);
    assert.equal(request.options.headers['X-CSRF-TOKEN'],'csrf');
    assert.equal(page.nodes['#notice'].textContent,'Preview only (email not sent)');
    const preview=all(page.nodes['#view']).find(n=>n.tag==='pre');
    assert.ok(preview.textContent.includes('<script>unsafe()</script>'));
    assert.equal(preview.innerHTML,'');
    await page.run('invitation({id:1})');
    assert.ok(!text(page.nodes['#view']).includes('Authorization code: secret'));
  }
});

test('resend replaces code with updated details, while submitted invitations have no resend control',async()=>{
  const page=await browser();
  await page.run('invitation({id:1})');
  await click(page,'Resend invitation');
  assert.ok(text(page.nodes['#view']).includes('even if the new email cannot be sent'));
  await submit(page,{deadline:'2027-01-20',instructions:'Updated request'});
  assert.ok(page.calls.some(c=>c.route==='/api/applications/1/invitations/4/resend' && c.options.method==='POST'));
  const submitted=await browser('ADVISOR','SUBMITTED');
  await submitted.run('invitation({id:1})');
  assert.ok(!all(submitted.nodes['#view']).some(n=>n.textContent==='Resend invitation'));
  page.run("invitationDelivery({delivery_status:'FAILED'})");
  assert.ok(page.nodes['#notice'].textContent.includes('Check mail configuration, then resend'));
});

test('invitation sign-in asks for its credentials and sends them with CSRF protection',async()=>{
  const page=await browser();
  page.run('login()');
  const output=text(page.nodes['#view']);
  assert.ok(output.includes('Recommendation sign-in'));
  assert.ok(output.includes('Invitation login name'));
  assert.ok(output.includes('Authorization code'));
  await submit(page,{username:'ref-test',password:'new-code'});
  const login=page.calls.find(c=>c.route==='/login');
  assert.equal(login.options.body.get('password'),'new-code');
  assert.equal(login.options.headers['X-CSRF-TOKEN'],'csrf');
});

test('invited reference sees only its request and submits a body without choosing an application',async()=>{
  const page=await browser('REFERENCE');
  const output=text(page.nodes['#view']);
  assert.ok(output.includes('Alice Student'));
  assert.ok(output.includes('January 15, 2027'));
  assert.ok(output.includes('&lt;img'));
  assert.ok(!output.includes('name="token"'));
  assert.ok(!text(page.nodes['#nav']).includes('Change password'));
  await submit(page,{body:'My recommendation'});
  const request=page.calls.find(c=>c.route==='/api/reference/letters');
  assert.deepEqual(JSON.parse(request.options.body),{body:'My recommendation'});
  assert.ok(page.calls.some(c=>c.route==='/logout'));
  assert.ok(page.nodes['#notice'].textContent.includes('This invitation can no longer be used'));
  assert.ok(page.calls.every(c=>!c.route.includes('/api/applications')));
});

