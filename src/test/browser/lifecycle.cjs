// Run against a fresh, preview-only server: GDAS_BROWSER_PASSWORD=... node src/test/browser/lifecycle.cjs
const {chromium}=require(process.env.GDAS_PLAYWRIGHT_MODULE||'playwright');
const assert=require('node:assert/strict');
(async()=>{
 const browser=await chromium.launch({headless:true,executablePath:process.env.GDAS_BROWSER_EXECUTABLE||'/usr/bin/chromium',args:['--no-sandbox']});
 const origin=process.env.GDAS_BROWSER_URL||'http://127.0.0.1:18081';
 const admin=await browser.newContext(),student=await browser.newContext(),reviewer=await browser.newContext();
 const errors=[];
 async function login(context,name,password){const csrf=await (await context.request.get(origin+'/api/csrf')).json();const response=await context.request.post(origin+'/login',{form:{username:name,password},headers:{[csrf.header]:csrf.token}});assert.equal(response.status(),204);}
 async function api(context,path,data,method='POST'){const csrf=await (await context.request.get(origin+'/api/csrf')).json();const r=await context.request.fetch(origin+path,{method,headers:{[csrf.header]:csrf.token},data});assert.ok(r.ok(),`${path}: ${r.status()} ${await r.text()}`);const text=await r.text();return text?JSON.parse(text):null;}
 await login(admin,'admin',process.env.GDAS_BROWSER_PASSWORD||'Browser-test-password');
 for(const [name,role] of [['browserapplicant','STUDENT'],['browseradvisor','ADVISOR'],['browserreviewer','REVIEWER']]){
  await api(admin,'/api/register',{username:name,password:'Browser-fixture-password',first_name:'Browser',last_name:'Tester',email:name+'@example.test',phone:'555-0101',question1:'One?',answer1:'One',question2:'Two?',answer2:'Two'});
  const users=await api(admin,'/api/users',undefined,'GET'),u=users.find(u=>u.username===name);await api(admin,'/api/users/'+u.id,{first_name:u.first_name,last_name:u.last_name,email:u.email,phone:u.phone,role,approved:'true'});
 }
 const users=await api(admin,'/api/users',undefined,'GET'),advisor=users.find(u=>u.role==='ADVISOR'),r=users.find(u=>u.role==='REVIEWER');
 const programs=await api(admin,'/api/programs',undefined,'GET'),program=programs[0];
 await api(admin,`/api/programs/${program.id}/requirements`,{tuition_resident:500,tuition_nonresident:1200},'PUT');
 await login(student,'browserapplicant','Browser-fixture-password');
 const draft=await api(student,'/api/applications',{program_id:String(program.id)}),id=draft.id;
 const fields={full_name:'Browser Applicant',email:'browserapplicant@example.test',phone:'555-0101',mailing_address:'123 Fictional Street',date_of_birth:'2000-01-01',citizenship:'US',country_of_birth:'US',residence:'US',ethnicity:'Other',statement:'Academic goals',military:false,tuition:true,international:false,has_sponsor:false,has_ta_ra:false,requires_funding:false,education:[{degree:'BS',university:'University of Arizona',degree_type:'Bachelors',credits:120,degree_start:'2022-08-01',degree_received:'2026-05-01',gpa:3.8}],reference_contacts:['one','two','three'].map(name=>({name,title:'Professor',affiliation:'University',email:name+'@example.test'}))};
 await api(student,`/api/applications/${id}`,fields);
 await api(admin,'/api/assignments',{type:'ADVISOR',account_id:String(advisor.id),resource_id:String(program.id),assigned:'true'});
 await api(admin,'/api/assignments',{type:'REVIEWER',account_id:String(r.id),resource_id:String(id),assigned:'true'});
 const page=await student.newPage();page.on('pageerror',e=>errors.push(e.message));
 await page.goto(origin+'/#application-'+id);await page.getByRole('button',{name:'Edit application',exact:true}).click();await page.getByLabel('Full name',{exact:true}).fill('Browser Applicant Edited');await page.getByRole('button',{name:'Save draft',exact:true}).click();await page.getByText('Draft saved.',{exact:true}).waitFor();
 for(const type of ['TRANSCRIPT','RESUME']){await page.locator('select[name=document_type]').selectOption(type);await page.locator('input[name=file]').setInputFiles({name:type+'.pdf',mimeType:'application/pdf',buffer:Buffer.from('%PDF-1.7\nfictional\n%%EOF')});await page.getByRole('button',{name:'Upload file',exact:true}).click();await page.getByRole('link',{name:type+'.pdf',exact:true}).waitFor();}
 await page.getByRole('button',{name:'Payment and transcript associations',exact:true}).click();await page.getByRole('button',{name:'Record simulated payment',exact:true}).click();await page.getByText('Simulated fee recorded.',{exact:true}).waitFor();await page.getByRole('button',{name:'Associate transcript',exact:true}).click();await page.getByText('Transcript linked.',{exact:true}).waitFor();
 await api(student,`/api/applications/${id}/submit`,{});
 const staffPage=await admin.newPage();staffPage.on('pageerror',e=>errors.push(e.message));await staffPage.goto(origin+'/#application-'+id);await staffPage.getByRole('button',{name:'Admission and payment',exact:true}).click();
 await staffPage.getByLabel('Review completion deadline').fill('2027-05-01');await staffPage.getByRole('button',{name:'Notify reviewers: ready for review',exact:true}).click();await staffPage.getByText('Reviewer notifications queued.',{exact:true}).waitFor();
 await staffPage.getByRole('button',{name:'Send department decision to College',exact:true}).click();await staffPage.getByText('Department recommendation recorded.',{exact:true}).waitFor();
 await api(admin,`/api/applications/${id}/decision`,{decision:'ADMIT'});
 await page.reload();await page.getByRole('button',{name:'Admission and payment',exact:true}).click();await page.locator('input[name=agreement]').check();await page.getByRole('button',{name:'Accept offer — Intent to Matriculate',exact:true}).click();await page.getByText('Acceptance recorded.',{exact:true}).waitFor();
 await page.getByRole('button',{name:'View and print official letter',exact:true}).click();await page.getByText('We are pleased to offer you admission',{exact:false}).waitFor();
 await staffPage.getByRole('button',{name:'Reports',exact:true}).click();await staffPage.getByRole('button',{name:'Generate report',exact:true}).click();await staffPage.getByRole('link',{name:'Download CSV',exact:true}).waitFor();
 await staffPage.getByRole('button',{name:'Analytics',exact:true}).click();await staffPage.getByRole('heading',{name:'prior ua degree',exact:true}).waitFor();assert.ok(await staffPage.locator('meter').count()>0);
 await staffPage.getByRole('button',{name:'Help and support',exact:true}).click();await staffPage.getByLabel('Describe your support request').fill('Fictional support test');await staffPage.getByRole('button',{name:'Open support ticket',exact:true}).click();await staffPage.getByText('Support ticket opened.',{exact:true}).waitFor();
 for(const width of [390,768,1440]){await page.setViewportSize({width,height:900});await page.getByRole('button',{name:'Back',exact:true}).click();assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+2),`horizontal overflow at ${width}`);await page.getByRole('button',{name:'View and print official letter',exact:true}).click();}
 assert.deepEqual(errors,[]);console.log('PASS Chromium: draft save, uploads, payment, transcript association, review readiness, department recommendation, final letter, acceptance, reports, charts, support and responsive widths 390/768/1440.');
 await browser.close();
})().catch(e=>{console.error(e);process.exit(1);});
