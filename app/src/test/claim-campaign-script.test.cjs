// Run with: node --test app/src/test/claim-campaign-script.test.cjs
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const source = fs.readFileSync(path.join(__dirname, '../main/java/ai/zcode/remote/ui/remote/event/ClaimCampaignScript.kt'), 'utf8')
  .match(/val js = """([\s\S]*?)"""/)[1];

const delivery = {scope:'fixture-account', serverTime:100, deliveries:[{campaign_id:'fixture-campaign', banner:{
  background:{args:{zcode_plan:{name:'Fixture offer', entitlements:[{show_name:'Test model',grant_units:100000000,unit_type:'token'}]}}},
  buttons:[{action:{type:'claim_zcode_plan',args:{plan_id:'fixture-plan'}}}]
}}]};

function harness({previewOnly=false, success=true, captchaMode='popup', taskSession=false, missingCaptcha=false, officialBanner=false,
  rpcVersion='current', configError=null, marketingError=null, httpStatus=200, httpCode=0, changeAccount=false,
  pageUrl='https://zcode.z.ai/remote/v4?mid=fixture-device&app_version=3.17.2'}={}) {
  const state={queries:0,claims:0,configCalls:[],reports:[],deliveries:[],clicks:[],statuses:[],httpRequests:[],tokenReads:0,now:1000000,
    captchaConfigs:[],popupShows:0,captchaDisposals:0,syntheticClicks:0};
  const nodes=new Map(), timers=new Map();
  let nextTimer=0;
  function element(tag='div') {
    const e={tagName:tag.toUpperCase(),children:[],dataset:{},style:{},hidden:false,disabled:false,textContent:'',
      setAttribute(key,value){this[key]=value;},appendChild(child){this.children.push(child);child.parentElement=this;if(child.id)nodes.set(child.id,child);},
      remove(){if(this.id)nodes.delete(this.id);for(const child of [...this.children])child.remove();
        if(this.parentElement)this.parentElement.children=this.parentElement.children.filter(c=>c!==this);this.parentElement=null;},
      insertAdjacentElement(_,child){this.appendChild(child);},
      click(){if(!this.disabled){state.syntheticClicks++;this.onclick?.({isTrusted:false,stopPropagation(){}});}},
      userClick(){if(!this.disabled)this.onclick?.({isTrusted:true,stopPropagation(){}});}};
    return e;
  }
  const header=element(), parent=element(), heading=element('h1');
  heading.textContent=taskSession?'Task conversation':'当前设备上的工作区和任务';heading.parentElement=parent;parent.parentElement=header;
  const footerBar=element(), footerRow=element(), footer=element('button');
  footer.setAttribute=function(key,value){this[key]=value;if(key==='data-testid'&&value==='login-trigger')nodes.set('login-trigger',this);};
  footer.setAttribute('data-testid','login-trigger');footer.parentElement=footerRow;footerRow.parentElement=footerBar;
  footerBar.appendChild(footerRow);footerRow.appendChild(footer);
  footerBar.insertBefore=function(child,before){if(before!==footerRow)throw Error('unexpected footer insertion');
    this.children.splice(this.children.indexOf(before),0,child);child.parentElement=this;if(child.id)nodes.set(child.id,child);};
  const official=element();
  official.setAttribute('data-testid','manual-claim-plan-banner');
  official.scrollIntoView=()=>{state.officialScrolls=(state.officialScrolls||0)+1;};
  official.click=()=>{state.officialClicks=(state.officialClicks||0)+1;};
  const svc={
    credentialService:{async load(key){assert.equal(key,'zcodejwttoken');state.tokenReads++;
      return changeAccount&&state.tokenReads>1?'fixture-new-account':'fixture-secret-token';}},
    marketingTouchService:{async query(){state.queries++;if(marketingError)throw typeof marketingError==='string'?Error(marketingError):marketingError;if(previewOnly)throw Error('unsupported');return delivery;},async report(x){state.reports.push(x);}},
    codingPlanSubscriptionService:{async getManualClaimPlanPreviews(){return {plans:[{planId:'fixture-plan',name:'Fixture offer'}]};},
      async getRequestVerificationConfig(){if(configError==='timeout')return new Promise(()=>{});if(configError)throw Error(configError);return {enabled:true,sceneId:'fixture-scene',region:'cn'};},
      async claimManualPlan(args){state.claims++;assert.equal(args.captchaVerifyParam,'fixture-verification');return {success,code:3007};}}
  };
  if(rpcVersion==='legacy') {
    svc.codingPlanSubscriptionService.getCaptchaConfig=svc.codingPlanSubscriptionService.getRequestVerificationConfig;
    delete svc.codingPlanSubscriptionService.getRequestVerificationConfig;
  }
  if(missingCaptcha)delete svc.codingPlanSubscriptionService.getRequestVerificationConfig;
  else {
    const implementation=svc.codingPlanSubscriptionService;
    // 模拟真实 RPC：不存在的方法在读取时仍是函数，执行时才返回 Method not found。
    svc.codingPlanSubscriptionService=new Proxy({}, {get(_,method){
      if(method==='then')return undefined;
      return async(...args)=>{
        if(/Config$/.test(method))state.configCalls.push(method);
        if(typeof implementation[method]!=='function')throw Error(`Method not found: ${method}`);
        return implementation[method](...args);
      };
    }});
  }
  const root={memoizedState:{memoizedState:svc}}, fiber={__reactFiberFixture:root};
  const context={console,Set,Promise,URL,TextEncoder,Uint8Array,AbortController,Date:{now:()=>state.now},
    async fetch(url,options){state.httpRequests.push({url,options});return {ok:httpStatus===200,status:httpStatus,
      async json(){return {code:httpCode,data:{server_time:100,deliveries:delivery.deliveries}};}};},
    setTimeout(fn,delay){const id=++nextTimer;timers.set(id,{fn,delay});return id;},clearTimeout(id){timers.delete(id);},setInterval(){},MutationObserver:class{observe(){}},
    document:{createElement:element,body:element(),head:element(),
      getElementById:id=>nodes.get(id),querySelectorAll:selector=>{
        if(selector==='*')return [fiber];if(selector==='h1')return [heading];
        if(selector==='[data-testid="login-trigger"]')return taskSession?[]:[footer];
        if(selector==='#zcode-claim-offers button')return (nodes.get('zcode-claim-offers')?.children||[]).flatMap(c=>c.children).filter(c=>c.tagName==='BUTTON');
        return [];
      },querySelector:selector=>{
        if(selector==='[data-testid="login-trigger"]'&&!taskSession)return footer;
        if(selector==='[data-testid="manual-claim-plan-banner"]')return officialBanner?official:null;
        return null;
      }}};
  context.window={location:{href:pageUrl},crypto:require('node:crypto').webcrypto,addEventListener(){},__zcodeNative:{onClaimCampaigns:body=>state.deliveries.push(JSON.parse(body)),onClaimCampaignClicked:key=>state.clicks.push(key),
    onClaimCampaignStatus:(key,message,finished,successful,dialogOpen)=>state.statuses.push({key,message,finished,successful,dialogOpen})},
    initAliyunCaptcha:cfg=>{
      state.captchaConfigs.push(cfg);
      let trustedClicks=0;
      nodes.get(cfg.button.slice(1)).onclick=event=>{
        if(!event.isTrusted)return;
        trustedClicks++;
        if(captchaMode==='upgrade'&&trustedClicks===1)cfg.fail({success:true,verifyResult:false,verifyCode:'F001'});
        else cfg.success('fixture-verification');
      };
      if(captchaMode==='init-pending')return;
      cfg.getInstance({destroyCaptcha(){state.captchaDisposals++;},show(){
        state.popupShows++;
        if(captchaMode==='manual')throw Error('traceless first verification');
        if(captchaMode==='popup')cfg.success('fixture-verification');
      }});
    }};
  vm.runInNewContext(source,context);
  return {state,context,nodes,footerBar,buttons:()=>context.document.querySelectorAll('#zcode-claim-offers button'),
    captcha:()=>state.captchaConfigs.at(-1),
    fireTimer(delay){const found=[...timers].find(([,timer])=>timer.delay===delay);assert.ok(found);timers.delete(found[0]);found[1].fn();},
    settle:()=>new Promise(resolve=>setImmediate(resolve)),
    async settleHttp(){for(let i=0;i<100&&state.tokenReads<2;i++)await new Promise(resolve=>setTimeout(resolve,2));
      await new Promise(resolve=>setImmediate(resolve));}};
}

test('discovery renders the claim banner in the task-list footer without claiming',async()=>{
  const h=harness();await h.settle();
  assert.equal(h.state.claims,0);assert.deepEqual(h.state.clicks,[]);assert.deepEqual(h.state.reports,[]);
  assert.equal(h.state.deliveries.length,1);assert.equal(h.buttons().length,1);
  assert.equal(h.nodes.has('zcode-claim-offers'),true);
  assert.equal(h.footerBar.children[0],h.nodes.get('zcode-claim-offers'));
  assert.equal(h.footerBar.children[1].children[0].tagName,'BUTTON');
  const offer=h.nodes.get('zcode-claim-offers').children[0];
  assert.equal(offer.children[0].textContent,'Fixture offer');
  assert.equal(offer.children[1].textContent,'1 亿 TOKENS');
  assert.equal(offer.children[2].textContent,'Test model');
  assert.equal(h.state.deliveries[0].deliveries[0].banner.background.args.zcode_plan.entitlements[0].grant_units,100000000);
});
test('banner claim uses the same single verification and reports success',async()=>{
  const h=harness();await h.settle();
  h.buttons()[0].onclick({stopPropagation(){}});await h.settle();
  assert.equal(h.state.claims,1);assert.equal(h.state.clicks.length,1);
  assert.equal(h.state.popupShows,1);assert.equal(h.state.syntheticClicks,0);
  assert.equal(h.state.reports[0].actionType,'confirm');
  assert.equal(h.nodes.has('zcode-claim-offers'),false);
  assert.equal(h.nodes.get('zcode-claim-dialog-title').textContent,'领取成功');
  assert.equal(h.nodes.get('zcode-claim-dialog-primary').textContent,'完成');
  assert.equal(h.state.statuses.at(-1).dialogOpen,true);
  h.nodes.get('zcode-claim-dialog-primary').userClick();
  assert.equal(h.nodes.has('zcode-claim-dialog'),false);
  assert.equal(h.state.statuses.at(-1).dialogOpen,false);
});
test('an outdated official banner cannot redirect the claim back to the removed RPC',async()=>{
  const h=harness({officialBanner:true});await h.settle();
  h.buttons()[0].onclick({stopPropagation(){}});await h.settle();
  assert.equal(h.state.officialClicks,undefined);
  assert.deepEqual(h.state.configCalls,['getRequestVerificationConfig']);
  assert.equal(h.state.claims,1);
});
test('legacy RPC falls back only after the current config method is rejected as missing',async()=>{
  const h=harness({rpcVersion:'legacy',taskSession:true});await h.settle();
  assert.equal(h.context.window.__zcodeClaims.claim('fixture-account|fixture-campaign|fixture-plan'),true);
  await h.settle();
  assert.deepEqual(h.state.configCalls,['getRequestVerificationConfig','getCaptchaConfig']);
  assert.equal(h.state.claims,1);
});
test('config transport failure does not call another method or submit a claim',async()=>{
  const h=harness({configError:'Connection closed'});await h.settle();
  h.buttons()[0].onclick({stopPropagation(){}});await h.settle();
  assert.deepEqual(h.state.configCalls,['getRequestVerificationConfig']);
  assert.equal(h.state.claims,0);
  assert.equal(h.state.reports.length,0);
  assert.match(h.state.statuses.at(-1).message,/Connection closed/);
});
test('polling uses desktop cadence while later server deliveries still reach native',async()=>{
  const h=harness();await h.settle();await h.context.window.__zcodeClaims.refresh(false);
  assert.equal(h.state.queries,1);
  h.state.now+=600001;await h.context.window.__zcodeClaims.refresh(false);
  assert.equal(h.state.queries,2);assert.equal(h.state.deliveries.length,2);assert.equal(h.state.claims,0);
});
test('explicit fixture click verifies once and reports successful confirmation',async()=>{
  const h=harness();await h.settle();const key='fixture-account|fixture-campaign|fixture-plan';
  h.context.window.__zcodeClaims.claim(key);h.context.window.__zcodeClaims.claim(key);await h.settle();
  assert.equal(h.state.claims,1);assert.equal(h.state.clicks.length,1);
  assert.equal(h.state.reports[0].actionType,'confirm');
  assert.match(h.state.statuses.at(-1).message,/领取成功/);
  assert.equal(h.state.statuses.at(-1).finished,true);
});
test('failed fixture claim remains available and never reports success',async()=>{
  const h=harness({success:false});await h.settle();
  const key='fixture-account|fixture-campaign|fixture-plan';
  h.context.window.__zcodeClaims.claim(key);await h.settle();
  assert.equal(h.state.claims,1);assert.equal(h.state.reports.length,0);
  assert.match(h.state.statuses.at(-1).message,/验证码校验失败/);
  assert.equal(h.state.statuses.at(-1).finished,true);
  assert.equal(h.context.window.__zcodeClaims.claim(key),true);await h.settle();assert.equal(h.state.claims,2);
});
test('traceless fallback exposes a real SDK-bound button without synthetic clicks',async()=>{
  const h=harness({captchaMode:'manual',taskSession:true});await h.settle();
  h.context.window.__zcodeClaims.claim('fixture-account|fixture-campaign|fixture-plan');await h.settle();
  assert.equal(h.state.claims,0);assert.equal(h.state.syntheticClicks,0);
  const trigger=h.nodes.get(h.captcha().button.slice(1));
  assert.equal(trigger.hidden,false);assert.equal(trigger.disabled,false);
  assert.equal(trigger['data-zcode-inject'],'1');
  trigger.userClick();await h.settle();
  assert.equal(h.state.claims,1);assert.match(h.state.statuses.at(-1).message,/领取成功/);
});

test('traceless upgrade callback preserves the SDK instance until the user completes further verification',async()=>{
  const h=harness({captchaMode:'upgrade'});await h.settle();h.buttons()[0].userClick();await h.settle();
  const cfg=h.captcha(),trigger=h.nodes.get(cfg.button.slice(1));
  trigger.userClick();await h.settle();
  assert.equal(h.nodes.get('zcode-claim-dialog-title').textContent,'请继续安全验证');
  assert.equal(trigger.textContent,'继续验证');assert.equal(trigger.disabled,false);
  assert.equal(h.state.captchaDisposals,0);assert.equal(h.state.captchaConfigs.length,1);assert.equal(h.state.claims,0);
  assert.equal(h.state.statuses.at(-1).finished,false);assert.equal(h.state.popupShows,2);
  cfg.fail({success:true,verifyResult:false,verifyCode:'F001'});assert.equal(h.state.popupShows,2);
  trigger.userClick();await h.settle();
  assert.equal(h.state.claims,1);assert.equal(h.state.captchaDisposals,1);assert.equal(h.state.syntheticClicks,0);
  assert.equal(h.nodes.get('zcode-claim-dialog-title').textContent,'领取成功');
});

test('incorrect interactive answer F015 leaves the SDK available for its normal refresh and retry',async()=>{
  const h=harness({captchaMode:'hold'});await h.settle();h.buttons()[0].userClick();await h.settle();
  const cfg=h.captcha(),trigger=h.nodes.get(cfg.button.slice(1));
  cfg.fail({Success:true,Result:{VerifyCode:'F015',VerifyResult:false}});await h.settle();
  assert.equal(h.state.captchaDisposals,0);assert.equal(h.state.popupShows,1);assert.equal(h.state.claims,0);
  assert.match(h.nodes.get('zcode-claim-dialog-detail').textContent,/操作未通过/);
  trigger.userClick();await h.settle();assert.equal(h.state.claims,1);
});

test('a terminal verification denial displays its safe code and never submits a claim',async()=>{
  const h=harness({captchaMode:'hold'});await h.settle();h.buttons()[0].userClick();await h.settle();
  h.captcha().fail({success:false,verifyResult:false,verifyCode:'F024',captchaVerifyParam:'secret-fixture'});await h.settle();
  assert.equal(h.state.claims,0);assert.equal(h.state.captchaDisposals,1);
  const message=h.nodes.get('zcode-claim-dialog-detail').textContent;
  assert.match(message,/F024/);assert.doesNotMatch(message,/secret-fixture/);
  assert.equal(h.nodes.get('zcode-claim-dialog-primary').textContent,'重新领取');
});

test('verification failure immediately restores the banner and ignores stale callbacks',async()=>{
  const h=harness({captchaMode:'hold'});await h.settle();
  h.buttons()[0].userClick();await h.settle();
  assert.equal(h.buttons()[0].disabled,true);
  const failed=h.captcha();failed.fail();await h.settle();
  assert.equal(h.buttons()[0].disabled,false);assert.equal(h.buttons()[0].textContent,'领取');
  assert.equal(h.nodes.has(failed.button.slice(1)),false);assert.equal(h.state.captchaDisposals,1);
  assert.equal(h.nodes.get('zcode-claim-dialog-title').textContent,'验证没有通过');
  assert.equal(h.nodes.get('zcode-claim-dialog-primary').textContent,'重新领取');
  assert.equal(h.state.statuses.at(-1).successful,false);
  h.nodes.get('zcode-claim-dialog-primary').userClick();await h.settle();
  assert.notEqual(h.captcha().button,failed.button);
  failed.success('fixture-verification');await h.settle();assert.equal(h.state.claims,0);
  h.captcha().success('fixture-verification');await h.settle();
  assert.equal(h.state.claims,1);assert.equal(h.state.statuses.at(-1).successful,true);
  assert.equal(h.state.captchaDisposals,2);
});

test('verification timeout clears the instance and permits a new attempt',async()=>{
  const h=harness({captchaMode:'hold'});await h.settle();const key='fixture-account|fixture-campaign|fixture-plan';
  assert.equal(h.context.window.__zcodeClaims.claim(key),true);await h.settle();
  assert.equal(h.context.window.__zcodeClaims.claim(key),false);
  h.fireTimer(120000);await h.settle();
  assert.match(h.state.statuses.at(-1).message,/验证未完成/);assert.equal(h.state.claims,0);
  assert.equal(h.nodes.get('zcode-claim-dialog-title').textContent,'验证超时');
  assert.equal(h.nodes.get('zcode-claim-dialog-primary').textContent,'重新领取');
  assert.equal(h.context.window.__zcodeClaims.claim(key),true);await h.settle();
  h.captcha().success('fixture-verification');await h.settle();assert.equal(h.state.claims,1);
});

test('captcha initialization timeout and late SDK callbacks cannot revive an expired attempt',async()=>{
  const h=harness({captchaMode:'init-pending'});await h.settle();const key='fixture-account|fixture-campaign|fixture-plan';
  h.context.window.__zcodeClaims.claim(key);await h.settle();const expired=h.captcha();
  h.fireTimer(15000);await h.settle();
  assert.match(h.state.statuses.at(-1).message,/初始化超时/);
  assert.equal(h.context.window.__zcodeClaims.claim(key),true);await h.settle();
  expired.getInstance({destroyCaptcha(){h.state.captchaDisposals++;},show(){assert.fail('expired captcha shown');}});
  assert.equal(h.nodes.has('zcode-claim-dialog'),true);assert.equal(h.state.captchaDisposals,1);
  h.captcha().onError();await h.settle();
  assert.equal(h.buttons()[0].disabled,false);assert.equal(h.state.claims,0);
});

test('SDK user dismissal and fallback cancellation allow retry, verification-complete close does not cancel success',async()=>{
  const h=harness({captchaMode:'hold',taskSession:true});await h.settle();const key='fixture-account|fixture-campaign|fixture-plan';
  h.context.window.__zcodeClaims.claim(key);await h.settle();h.captcha().onClose('userDismiss');await h.settle();
  assert.match(h.state.statuses.at(-1).message,/已取消验证/);
  assert.equal(h.context.window.__zcodeClaims.claim(key),true);await h.settle();
  h.nodes.get('zcode-claim-dialog-secondary').userClick();await h.settle();
  assert.equal(h.context.window.__zcodeClaims.claim(key),true);await h.settle();
  h.captcha().onClose('verifyComplete');h.captcha().success('fixture-verification');await h.settle();
  assert.equal(h.state.claims,1);assert.equal(h.state.statuses.at(-1).successful,true);
});

test('verification configuration timeout releases the claim button',async()=>{
  const h=harness({configError:'timeout'});await h.settle();h.buttons()[0].userClick();await h.settle();
  h.fireTimer(15000);await h.settle();
  assert.match(h.state.statuses.at(-1).message,/配置加载超时/);assert.equal(h.buttons()[0].disabled,false);
  assert.equal(h.state.claims,0);assert.equal(h.state.captchaConfigs.length,0);
});

test('cancel during configuration and system back release the centered flow without submitting',async()=>{
  const h=harness({configError:'timeout'});await h.settle();
  h.buttons()[0].userClick();await h.settle();
  assert.equal(h.nodes.get('zcode-claim-dialog')['data-phase'],'loading');
  assert.equal(h.context.window.__zcodeClaims.handleBack(),true);await h.settle();
  assert.equal(h.nodes.get('zcode-claim-dialog-title').textContent,'已取消验证');
  assert.equal(h.state.claims,0);
  assert.equal(h.context.window.__zcodeClaims.handleBack(),true);
  assert.equal(h.nodes.has('zcode-claim-dialog'),false);
  assert.equal(h.state.statuses.at(-1).dialogOpen,false);
  assert.equal(h.context.window.__zcodeClaims.handleBack(),false);
  assert.equal(h.buttons()[0].disabled,false);
});

test('failed or timed-out SDK loading removes the old script and can be retried',async()=>{
  const h=harness();await h.settle();const key='fixture-account|fixture-campaign|fixture-plan';
  const sdk=h.context.window.initAliyunCaptcha;delete h.context.window.initAliyunCaptcha;
  h.context.window.__zcodeClaims.claim(key);await h.settle();
  assert.equal(h.context.document.head.children.length,1);
  h.context.document.head.children[0].onerror();await h.settle();
  assert.equal(h.context.document.head.children.length,0);
  assert.equal(h.context.window.__zcodeClaims.claim(key),true);await h.settle();
  h.fireTimer(15000);await h.settle();
  assert.equal(h.context.document.head.children.length,0);
  h.context.window.initAliyunCaptcha=sdk;
  assert.equal(h.context.window.__zcodeClaims.claim(key),true);await h.settle();
  assert.equal(h.state.claims,1);
});
test('older desktop previews keep a claim entry without inventing a server delivery',async()=>{
  const h=harness({previewOnly:true});await h.settle();assert.equal(h.buttons().length,1);
  assert.equal(h.state.deliveries.length,0);assert.equal(h.state.claims,0);
});

test('a task conversation delivers native reminders without a task-list banner or automatic claim',async()=>{
  const h=harness({taskSession:true});await h.settle();
  assert.equal(h.buttons().length,0);assert.equal(h.nodes.has('zcode-claim-offers'),false);
  assert.equal(h.state.deliveries.length,1);
  assert.equal(h.state.claims,0);assert.deepEqual(h.state.clicks,[]);assert.deepEqual(h.state.statuses,[]);
  h.state.now+=600001;await h.context.window.__zcodeClaims.refresh(false);
  assert.equal(h.state.deliveries.length,2);assert.equal(h.state.claims,0);
});

test('native fixture action in a conversation claims once and retains the centered result until dismissed',async()=>{
  const h=harness({taskSession:true});await h.settle();
  const key='fixture-account|fixture-campaign|fixture-plan';
  assert.equal(h.context.window.__zcodeClaims.claim(key),true);
  assert.equal(h.context.window.__zcodeClaims.claim(key),false);
  await h.settle();
  assert.equal(h.state.claims,1);assert.deepEqual(h.state.clicks,[key]);
  const final=h.state.statuses.at(-1);
  assert.equal(final.key,key);assert.equal(final.finished,true);assert.equal(final.dialogOpen,true);assert.match(final.message,/领取成功/);
  assert.equal(h.nodes.get('zcode-claim-dialog-title').textContent,'领取成功');
  h.nodes.get('zcode-claim-dialog-primary').userClick();
  assert.equal(h.state.statuses.at(-1).dialogOpen,false);
});

test('a stale notification cannot claim or acknowledge another offer',async()=>{
  const h=harness({taskSession:true});await h.settle();
  assert.equal(h.context.window.__zcodeClaims.claim('another-account|fixture-campaign|fixture-plan'),false);
  assert.equal(h.state.claims,0);assert.deepEqual(h.state.clicks,[]);assert.deepEqual(h.state.reports,[]);
});
test('an incomplete service object is not treated as the plan service',async()=>{
  const h=harness({missingCaptcha:true});await h.settle();
  assert.equal(h.state.queries,0);assert.equal(h.buttons().length,0);
});

const unavailableMarketing = "Unknown channel: Channel name 'marketing-touch' timed out after 1000ms";

test('missing remote marketing channel uses the authenticated official API and delivers a reminder',async()=>{
  // 真机 RPC 把错误类型放在 name，message 本身不含 Unknown channel 前缀。
  const error=Object.assign(Error("Channel name 'marketing-touch' timed out after 1000ms"),{name:'Unknown channel'});
  const h=harness({marketingError:error});await h.settleHttp();
  assert.equal(h.state.httpRequests.length,1);
  const {url,options}=h.state.httpRequests[0];
  assert.equal(new URL(url).origin,'https://zcode.z.ai');
  assert.equal(new URL(url).pathname,'/api/v1/marketing/touch');
  assert.equal(options.headers.Authorization,'Bearer fixture-secret-token');
  assert.equal(options.headers['X-Device-Mid'],'fixture-device');
  assert.equal(options.headers['X-ZCode-App-Version'],'3.17.2');
  assert.equal(options.credentials,'omit');assert.equal(options.redirect,'error');
  assert.equal(h.state.deliveries.length,1);assert.equal(h.buttons().length,1);
  assert.equal(h.state.deliveries[0].serverTime,100000);
  assert.match(h.state.deliveries[0].scope,/^web-[a-f0-9]{64}$/);
  assert.equal(JSON.stringify(h.state.deliveries).includes('fixture-secret-token'),false);
  assert.equal(h.state.claims,0);assert.deepEqual(h.state.reports,[]);
});

test('fallback delivers in a conversation and reports only after an explicit successful claim',async()=>{
  const h=harness({marketingError:unavailableMarketing,taskSession:true});await h.settleHttp();
  assert.equal(h.state.deliveries.length,1);assert.equal(h.buttons().length,0);
  const key=h.state.deliveries[0].scope+'|fixture-campaign|fixture-plan';
  assert.equal(h.context.window.__zcodeClaims.claim(key),true);await h.settle();await h.settle();
  for(let i=0;i<100&&!h.state.httpRequests.some(r=>r.options.method==='POST');i++) {
    await new Promise(resolve=>setTimeout(resolve,2));
  }
  assert.equal(h.state.claims,1);
  const report=h.state.httpRequests.find(r=>r.options.method==='POST');
  assert.ok(report);assert.equal(new URL(report.url).pathname,'/api/v1/marketing/touch/action');
  assert.deepEqual(JSON.parse(report.options.body),{campaign_id:'fixture-campaign',action_type:'confirm'});
});

test('unsupported sites and missing desktop versions never receive authentication headers',async()=>{
  for(const pageUrl of ['https://untrusted.example/remote?mid=x&app_version=3.17.2',
    'http://zcode.z.ai/remote?mid=x&app_version=3.17.2','https://zcode.z.ai/remote?mid=x']) {
    const h=harness({marketingError:unavailableMarketing,pageUrl});await h.settle();
    assert.equal(h.state.httpRequests.length,0);assert.equal(h.state.tokenReads,0);
    assert.equal(h.state.deliveries.length,0);
  }
});

test('an account change while fetching cannot produce a reminder for the former account',async()=>{
  const h=harness({marketingError:unavailableMarketing,changeAccount:true});await h.settleHttp();
  assert.equal(h.state.deliveries.length,0);
});

test('HTTP and business errors cannot manufacture campaign deliveries',async()=>{
  for(const params of [{httpStatus:401},{httpCode:1001}]) {
    const h=harness({marketingError:unavailableMarketing,...params});
    for(let i=0;i<25;i++)await new Promise(resolve=>setTimeout(resolve,2));
    assert.equal(h.state.httpRequests.length,1);assert.equal(h.state.deliveries.length,0);
    assert.equal(h.state.claims,0);
  }
});

test('ordinary RPC network failures do not trigger an authenticated HTTP request',async()=>{
  const h=harness({marketingError:'network temporarily unavailable'});await h.settle();
  assert.equal(h.state.httpRequests.length,0);
});
