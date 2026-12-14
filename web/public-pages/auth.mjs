// The public Gravbit page templates. Inputs come from the host application.
import { pageShell, escapeHtml, validShareId, acquisitionLink, acquisitionViewScript } from './shell.mjs';

export function createAuthPages({
  modes = { phone: 'required', email: 'optional', qq: 'off' },
  enableQQ = false,
  signupBonus = 0,
  inviterReward = 0,
  maxInvites = 0,
} = {}) {
  const authModes = () => modes;
  const qqReady = () => enableQQ;
  const signupBonusMicro = () => signupBonus;
  const referralInviterRewardMicro = () => inviterReward;
  const referralMaxInvites = () => maxInvites;
  const displayYuan = (micro) => (micro / 1e6).toFixed(2);
  const qqLoginHtml = (continueShare) => (qqReady() && authModes().qq !== 'off') ? '<a ' + (validShareId(continueShare) ? 'target="_blank" rel="noopener noreferrer" ' : '') + 'href="/oauth/qq/start?mode=login' + (validShareId(continueShare) ? '&amp;continueShare=' + continueShare : '') + '" style="display:block;text-align:center;padding:10px;border:1px solid #dce3f0;border-radius:10px;text-decoration:none;color:#1f2329;margin-top:12px;background:#fff">QQ 登录</a>' : '';
  const loginPage = (msg, okMsg, continueShare, source = 'direct') => pageShell('登录', `${msg ? `<div class="msg">${escapeHtml(msg)}</div>` : ''}${okMsg ? `<div class="msg ok">${escapeHtml(okMsg)}</div>` : ''}
<form method="post" action="${acquisitionLink('/login', source)}">${validShareId(continueShare) ? `<input type="hidden" name="continueShare" value="${continueShare}">` : ''}<label>账号</label><input name="identifier" required autocomplete="username" placeholder="手机号或邮箱">
<label>密码</label><input name="password" type="password" required autocomplete="current-password"><button>登录</button></form>
${qqLoginHtml(continueShare)}
<div class="small"><a href="${acquisitionLink('/register', source)}"${validShareId(continueShare) ? ' target="_blank" rel="noopener noreferrer"' : ''}>注册新账号</a> · <a href="/forgot"${validShareId(continueShare) ? ' target="_blank" rel="noopener noreferrer"' : ''}>忘记密码</a></div>
<div class="small" style="margin-top:10px"><a href="/byok">自带 Key 进入</a></div>`);
  const registerPage = (msg, requireInvite, linkInfo, qqTicket, refToken, source = '', countView = false) => {
  const am = authModes();
  const qqOn = qqReady() && am.qq !== 'off';
  const emailOn = am.email !== 'off';
  const phoneOn = am.phone !== 'off';
  const emailReq = am.email === 'required';
  const phoneReq = am.phone === 'required';
  const qqReq = am.qq === 'required';
  const ticket = String(qqTicket || '');
  const signupOffer = signupBonusMicro() > 0 ? `注册即得 ￥${displayYuan(signupBonusMicro()).replace(/\.00$/, '')} 体验金。` : '';
  const inviterReward = referralInviterRewardMicro();
  const inviterOffer = inviterReward > 0
    ? `受邀人完成首次有效对话后，邀请人获得 ￥${displayYuan(inviterReward).replace(/\.00$/, '')} 赠送额度。`
    : '';
  return pageShell('注册', `${msg ? `<div class="msg">${escapeHtml(msg)}</div>` : ''}
<p class="tip">${signupOffer ? `新用户${signupOffer}` : ''}${inviterOffer}每位邀请人最多 ${referralMaxInvites()} 位有效邀请，未使用或虚假邀请可撤销。赠送额度可用于消费，不可提现。</p>
<form method="post" action="/register" id="reg">
${source ? `<input type="hidden" name="acquisition_source" value="${escapeHtml(source)}">` : ''}
${linkInfo && linkInfo.ok
    ? `<div class="msg ok">邀请链接有效（剩余 ${escapeHtml(linkInfo.remaining)} 次）</div>${linkInfo.inviteToken ? `<input type="hidden" name="invite_token" value="${escapeHtml(linkInfo.inviteToken)}">` : `<input type="hidden" name="invite_code" value="${escapeHtml(linkInfo.inviteCode)}">`}`
    : `${linkInfo && linkInfo.invalid ? '<div class="msg">邀请链接无效、过期或已用完</div>' : ''}${requireInvite ? `<label>邀请码（必填，向管理员获取）</label><input name="invite_code" required placeholder="INV-XXXX-XXXX">` : ''}`}
${refToken ? `<div style="text-align:left;background:#f6f8fc;border:1px solid #e4e9f2;border-radius:12px;padding:12px 14px;margin:8px 0 4px;font-size:13px;color:#3f4652;line-height:1.7">
<div style="font-weight:600;color:#082E83;margin-bottom:4px">你的好友邀请你使用 Gravbit</div>
${signupOffer || inviterOffer ? `<p style="margin:4px 0">${signupOffer}${inviterOffer}赠送额度可用于消费，<strong>不可提现、不可转让</strong>。</p>` : ''}
<input type="hidden" name="ref_token" value="${escapeHtml(refToken)}"></div>` : ''}
${emailOn ? `<label for="email">邮箱${emailReq ? '（必填）' : '（可选）'}</label><input name="email" type="email" ${emailReq ? 'required ' : ''}id="email">
<label for="email-code">邮箱验证码${emailReq ? '（必填）' : '（填了邮箱则必填）'}</label><div class="code-row"><input id="email-code" name="email_code" ${emailReq ? 'required ' : ''}maxlength="6" inputmode="numeric"><button type="button" id="sendEmailBtn">获取验证码</button></div>` : ''}
${phoneOn ? `<label for="phone">手机号${phoneReq ? '（必填）' : '（可选）'}</label><input name="phone" type="tel" ${phoneReq ? 'required ' : ''}id="phone" placeholder="中国大陆 11 位" pattern="1[3-9][0-9]{9}" maxlength="11" inputmode="numeric">
<label for="phone-code">手机验证码${phoneReq ? '（必填）' : '（填了手机则必填）'}</label><div class="code-row"><input id="phone-code" name="phone_code" ${phoneReq ? 'required ' : ''}maxlength="6" inputmode="numeric"><button type="button" id="sendPhoneBtn">获取验证码</button></div>` : ''}
${qqOn ? `<div class="msg ${ticket ? 'ok' : 'info'}">${ticket ? 'QQ 已授权，完成注册后将绑定' : `QQ ${qqReq ? '（必填）' : '（可选）'}：先授权再回来完成注册`}</div>${ticket ? `<input type="hidden" name="qq_ticket" value="${escapeHtml(ticket)}">` : `<a href="/oauth/qq/start?mode=register" style="display:block;text-align:center;padding:10px;border:1px solid #dce3f0;border-radius:10px;text-decoration:none;color:#1f2329;margin-top:8px;background:#fff">QQ 授权</a>`}` : ''}
<label>设置密码（至少 8 位）</label><input name="password" type="password" required minlength="8">
<label style="display:flex;gap:8px;align-items:flex-start;font-size:12px;color:#5b6069;margin-top:14px"><input type="checkbox" name="age14" value="1" required style="width:auto;margin-top:2px"><span>我已阅读并同意《<a href="/terms" target="_blank" rel="noreferrer">用户协议</a>》《<a href="/privacy" target="_blank" rel="noreferrer">隐私政策</a>》与《<a href="/recharge-terms" target="_blank" rel="noreferrer">充值服务协议</a>》，且<strong>我已年满 14 周岁</strong></span></label>
<button>注册</button></form>
${qqLoginHtml()}
<div class="small" style="margin-top:10px"><a href="/login">已有账号，去登录</a></div>
<div class="small" style="margin-top:6px">违法/不良内容举报：<a href="mailto:support@gravbit.invalid">support@gravbit.invalid</a></div>
<script>
function emailValid(v){
  var at=v.indexOf('@');
  if(at<1||at!==v.lastIndexOf('@'))return false;
  var domain=v.slice(at+1);
  if(domain.indexOf('.')<1||domain.charAt(domain.length-1)==='.')return false;
  for(var i=0;i<v.length;i++){var c=v.charCodeAt(i);if(c<=32||c===127)return false}
  return true;
}
function phoneValid(v){
  v=String(v||'').replace(/[\\s\\-()]/g,'');
  if(v.charAt(0)==='+')v=v.slice(1);
  if(v.indexOf('86')===0&&v.length===13)v=v.slice(2);
  return /^1[3-9]\\d{9}$/.test(v);
}
function bindSend(btn,codeInput,getValue,channel,okMsg){
  var t=0,iv=null;
  function idle(){if(iv){clearInterval(iv);iv=null}t=0;btn.disabled=false;btn.textContent='获取验证码'}
  function tick(){btn.textContent=t+'s';if(t<=0){idle();return}t--}
  function start(){if(iv){clearInterval(iv)}t=60;btn.disabled=true;btn.textContent=t+'s';t--;iv=setInterval(tick,1000)}
  btn.onclick=function(){
    var v=getValue();
    if(!v){uiToast(channel==='email'?'请先填邮箱':'请先填手机号');return}
    if(channel==='email'&&!emailValid(v)){uiToast('邮箱格式不正确');return}
    if(channel==='phone'&&!phoneValid(v)){uiToast('手机号格式不正确');return}
    btn.disabled=true;start();
    var body={channel:channel,purpose:'register',invite_code:document.forms.reg.invite_code?document.forms.reg.invite_code.value:'',invite_token:document.forms.reg.invite_token?document.forms.reg.invite_token.value:''};
    body[channel]=v;
    fetch('/api/v1/auth/send-code',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)})
    .then(function(r){return r.json().then(function(j){return{ok:r.ok,j:j}})}).then(function(r){
      if(!r.ok){idle();uiToast((r.j.error&&r.j.error.message)||'发送失败')}
      else{okMsg&&uiToast(okMsg);btn.disabled=true;t=60;setTimeout(function(){btn.disabled=false;btn.textContent='获取验证码'},60000)}
    }).catch(function(){idle();uiToast('网络错误')});
  };
  return { idle:idle };
}
var eb=document.getElementById('sendEmailBtn');
if(eb)bindSend(eb,document.querySelector('input[name="email_code"]'),function(){return document.getElementById('email').value.trim()},'email','验证码已发送，请查收邮箱');
var pb=document.getElementById('sendPhoneBtn');
if(pb)bindSend(pb,document.querySelector('input[name="phone_code"]'),function(){return document.getElementById('phone').value.trim()},'phone','验证码已发送，请查收短信');
var regForm=document.getElementById('reg');
if(regForm)regForm.addEventListener('submit',function(e){
  var em=document.getElementById('email'),ec=document.querySelector('input[name="email_code"]');
  if(em&&ec&&em.value.trim()&&!ec.value.trim()){e.preventDefault();uiToast('请填写邮箱验证码')}
});
</script>${countView ? acquisitionViewScript('register', source) : ''}`);
  };
  const forgotPage = (msg, okMsg) => pageShell('找回密码', `${msg ? `<div class="msg" role="alert">${escapeHtml(msg)}</div>` : ''}${okMsg ? `<div class="msg ok" role="status">${escapeHtml(okMsg)}</div>` : ''}
<form method="post" action="/forgot"><label for="forgot-email">邮箱</label><input id="forgot-email" name="email" type="email" autocomplete="email" required><button>发送重置码</button></form>
<div class="small"><a href="/reset">输入重置码</a> · <a href="/appeal">手机号申诉找回</a> · <a href="/login">返回登录</a></div>`);
  const appealPage = () => pageShell('申诉找回密码', `
<p class="tip">仅支持有过充值记录的账号；没有充值记录请使用邮箱找回或联系管理员。</p>
<style>
#nextBtn:disabled{opacity:.45;cursor:not-allowed}
.phone-mask{--phone-mask-outline:#d8dbe2;--phone-mask-outline-variant:#e5e7eb;--phone-mask-on-surface:#1f2329;--phone-mask-card:#fff;--phone-mask-surface-container:#f6f8fc;--phone-mask-muted:#81858c;--phone-mask-primary:#082E83;--phone-mask-error:#c4453c;position:relative;display:grid;grid-template-columns:auto minmax(0,1fr) auto;align-items:center;gap:4px;margin:8px -16px 4px;padding:10px 4px;border-radius:14px;background:var(--phone-mask-surface-container);user-select:none}
.phone-mask-prefix,.phone-mask-suffix{font-size:21px;font-weight:700;letter-spacing:.5px;color:var(--phone-mask-on-surface)}
.phone-mask-boxes{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:4px;min-width:0}
.phone-mask-box{width:100%;max-width:52px;height:56px;justify-self:center;display:flex;align-items:center;justify-content:center;border:1.5px solid var(--phone-mask-outline-variant);border-radius:10px;background:var(--phone-mask-card);color:var(--phone-mask-on-surface);font-size:27px;font-weight:700;line-height:1}
.phone-mask-box.active{border-color:var(--phone-mask-primary);box-shadow:0 0 0 3px color-mix(in srgb,var(--phone-mask-primary) 10%,transparent)}
.phone-mask.error .phone-mask-box{border-color:var(--phone-mask-error);background:color-mix(in srgb,var(--phone-mask-error) 6%,var(--phone-mask-card))}
.phone-mask.error .phone-mask-box.active{box-shadow:0 0 0 3px color-mix(in srgb,var(--phone-mask-error) 10%,transparent)}
.phone-mask-input{position:absolute;inset:0;width:100%;height:100%;margin:0;padding:0;border:0;border-radius:14px;opacity:0;color:transparent;background:transparent;cursor:text;font-size:16px}
.phone-mask-hint{font-size:12px;color:var(--phone-mask-muted);text-align:left;margin:0 0 4px}
.phone-mask-error{font-size:12px;color:var(--phone-mask-error);text-align:left;margin:0 0 4px}
@media(prefers-color-scheme:dark){.phone-mask{--phone-mask-outline:#8c9099;--phone-mask-outline-variant:#494c53;--phone-mask-on-surface:#e7e9ee;--phone-mask-card:#2b2d32;--phone-mask-surface-container:#202227;--phone-mask-muted:#a8adb8;--phone-mask-primary:#aec7ff;--phone-mask-error:#ffb4ab}}
@media(max-width:360px){.phone-mask{margin-left:-18px;margin-right:-18px}.phone-mask-prefix,.phone-mask-suffix{font-size:19px}}
</style>
<div id="s1">
<label for="curPhone">1. 当前可用手机号（接收验证码）</label><input id="curPhone" type="tel" maxlength="11" inputmode="numeric" autocomplete="tel-national" placeholder="中国大陆 11 位">
<label for="smsCode">短信验证码</label><div style="display:flex;gap:8px"><input id="smsCode" maxlength="6" inputmode="numeric" autocomplete="one-time-code" style="flex:1;min-width:0"><button type="button" id="sendBtn" style="flex:none;width:auto;padding:0 14px;margin:0;background:#edf3fe;color:#082E83;font-weight:600">获取验证码</button></div>
<label for="tradeNo">2. 支付宝订单号（账单详情里的“订单号”，16-40 位数字）</label><input id="tradeNo" name="alipay_trade_no" inputmode="numeric" autocomplete="off" maxlength="40" placeholder="不是商家订单号">
<div id="oldPhoneSection" style="display:none">
<label>3. 确认之前使用的完整手机号</label>
<div id="oldPhoneMask" class="phone-mask">
<span class="phone-mask-prefix" aria-hidden="true"></span>
<span class="phone-mask-boxes" aria-hidden="true"><span class="phone-mask-box"></span><span class="phone-mask-box"></span><span class="phone-mask-box"></span><span class="phone-mask-box"></span></span>
<span class="phone-mask-suffix" aria-hidden="true"></span>
<input id="oldPhone" class="phone-mask-input" type="text" inputmode="numeric" maxlength="4" autocomplete="off" pattern="[0-9]{4}" aria-label="之前手机号中间四位" aria-describedby="oldPhoneHint oldPhoneError" disabled>
</div>
<div id="oldPhoneHint" class="phone-mask-hint">连续输入中间 4 位</div><div id="oldPhoneError" class="phone-mask-error" role="alert" hidden></div>
</div>
<button id="nextBtn" type="button" disabled>验证订单并继续</button><div id="msg1" class="msg" role="status"></div>
</div>
<div id="s2" style="display:none">
<label>4. 日常登录地（5 选 1）</label><div id="choices"></div>
<label for="newPass">新密码（至少 8 位）</label><input id="newPass" type="password" minlength="8" autocomplete="new-password">
<button id="submitBtn">提交申诉并改密</button><div id="msg2" class="msg" role="status"></div>
</div>
<script>
(function(){
  var ticket='',prepared=false;
  function $(id){return document.getElementById(id)}
  function show(el,text,ok){el.textContent=text;el.className='msg'+(ok?' ok':'')}
  function post(url,body){return fetch(url,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)}).then(function(r){return r.json().catch(function(){return {}}).then(function(j){if(!r.ok){var e=new Error((j.error&&j.error.message)||'操作失败');e.code=(j.error&&j.error.code)||'';throw e}return j})})}
  var curPhone=$('curPhone'),smsCode=$('smsCode'),tradeNo=$('tradeNo');
  var oldPhoneInput=$('oldPhone'),oldPhoneMask=$('oldPhoneMask'),oldPhoneError=$('oldPhoneError');
  var oldPhoneBoxes=Array.prototype.slice.call(document.querySelectorAll('.phone-mask-box'));
  function prepareReady(){return /^1[3-9]\\d{9}$/.test(curPhone.value.trim())&&/^\\d{6}$/.test(smsCode.value.trim())&&/^\\d{16,40}$/.test(tradeNo.value.trim())}
  function syncNextBtn(){$('nextBtn').disabled=prepared?oldPhoneInput.value.length!==4:!prepareReady()}
  function renderOldPhone(){
    var value=oldPhoneInput.value.replace(/\\D/g,'').slice(0,4);
    oldPhoneInput.value=value;
    oldPhoneInput.setSelectionRange(value.length,value.length);
    var active=Math.min(value.length,3);
    oldPhoneBoxes.forEach(function(box,i){
      box.textContent=value.charAt(i)||'';
      box.classList.toggle('active',document.activeElement===oldPhoneInput&&i===active);
    });
    syncNextBtn();
  }
  function clearOldPhoneError(){oldPhoneMask.classList.remove('error');oldPhoneError.hidden=true;oldPhoneError.textContent=''}
  function setOldPhoneError(text){oldPhoneMask.classList.add('error');oldPhoneError.hidden=false;oldPhoneError.textContent=text}
  function resetPrepare(message){
    prepared=false;ticket='';
    $('oldPhoneSection').style.display='none';
    document.querySelector('.phone-mask-prefix').textContent='';
    document.querySelector('.phone-mask-suffix').textContent='';
    oldPhoneInput.value='';oldPhoneInput.disabled=true;
    $('nextBtn').textContent='验证订单并继续';
    clearOldPhoneError();renderOldPhone();
    if(message)show($('msg1'),message);
  }
  [curPhone,smsCode,tradeNo].forEach(function(input){input.addEventListener('input',function(){show($('msg1'),'');syncNextBtn()})});
  oldPhoneInput.addEventListener('focus',function(){oldPhoneInput.setSelectionRange(oldPhoneInput.value.length,oldPhoneInput.value.length);renderOldPhone()});
  oldPhoneInput.addEventListener('input',function(){renderOldPhone();clearOldPhoneError()});
  oldPhoneInput.addEventListener('blur',function(){renderOldPhone();if(oldPhoneInput.value.length>0&&oldPhoneInput.value.length<4)setOldPhoneError('请填满之前手机号的中间 4 位')});
  oldPhoneInput.addEventListener('keydown',function(e){if(['ArrowLeft','ArrowRight','Home','End'].indexOf(e.key)>=0){e.preventDefault();oldPhoneInput.setSelectionRange(oldPhoneInput.value.length,oldPhoneInput.value.length)}});
  oldPhoneInput.addEventListener('paste',function(e){
    var cd=e.clipboardData||window.clipboardData;
    var digits=String(cd?cd.getData('text'):'').replace(/\\D/g,'').slice(0,4);
    e.preventDefault();
    if(digits){oldPhoneInput.value=digits;renderOldPhone();clearOldPhoneError()}
  });
  renderOldPhone();
  var sendBtn=$('sendBtn'),cooldown=0,iv=null;
  sendBtn.onclick=function(){
    if(cooldown>0)return;
    var phone=curPhone.value.trim();
    if(!/^1[3-9]\\d{9}$/.test(phone)){show($('msg1'),'请先填写正确的手机号');return}
    sendBtn.disabled=true;cooldown=60;sendBtn.textContent=cooldown+'s';
    iv=setInterval(function(){cooldown--;if(cooldown<=0){clearInterval(iv);iv=null;sendBtn.disabled=false;sendBtn.textContent='获取验证码'}else{sendBtn.textContent=cooldown+'s'}},1000);
    post('/api/v1/auth/appeal/send-code',{phone:phone}).then(function(){show($('msg1'),'验证码已发送',true)}).catch(function(e){show($('msg1'),e.message);cooldown=0;clearInterval(iv);iv=null;sendBtn.disabled=false;sendBtn.textContent='获取验证码'});
  };
  $('nextBtn').onclick=function(){
    show($('msg1'),'');
    if(!prepared){
      if(!prepareReady()){show($('msg1'),'请完整填写当前手机号、验证码和支付宝订单号');return}
      $('nextBtn').disabled=true;
      post('/api/v1/auth/appeal/prepare',{current_phone:curPhone.value.trim(),sms_code:smsCode.value.trim(),trade_no:tradeNo.value.trim()}).then(function(j){
        ticket=j.ticket;prepared=true;
        document.querySelector('.phone-mask-prefix').textContent=j.prefix||'';
        document.querySelector('.phone-mask-suffix').textContent=j.suffix||'';
        $('oldPhoneSection').style.display='block';
        oldPhoneInput.value='';oldPhoneInput.disabled=false;
        $('nextBtn').textContent='下一步';
        renderOldPhone();oldPhoneInput.focus();
      }).catch(function(e){show($('msg1'),e.message)}).finally(function(){syncNextBtn()});
      return;
    }
    var mid=oldPhoneInput.value.replace(/\\D/g,'').slice(0,4);
    if(mid.length!==4){setOldPhoneError('请填满之前手机号的中间 4 位');oldPhoneInput.focus();return}
    $('nextBtn').disabled=true;
    post('/api/v1/auth/appeal/start',{prepare_ticket:ticket,old_middle:mid}).then(function(j){
      ticket=j.ticket||ticket;
      var box=$('choices');box.textContent='';
      j.choices.forEach(function(c){
        var lab=document.createElement('label');lab.style='display:flex;gap:8px;align-items:center;font-size:14px;margin:8px 0;font-weight:400';
        var r=document.createElement('input');r.type='radio';r.name='ip';r.value=c;r.style='width:auto;margin:0';
        lab.appendChild(r);lab.appendChild(document.createTextNode(c));box.appendChild(lab);
      });
      $('s1').style.display='none';$('s2').style.display='block';
    }).catch(function(e){
      if(e.code==='APPEAL_MIDDLE_INVALID')setOldPhoneError(e.message);else show($('msg1'),e.message);
      if(e.code==='APPEAL_EXPIRED')resetPrepare(e.message);
    }).finally(function(){syncNextBtn()});
  };
  $('submitBtn').onclick=function(){
    show($('msg2'),'');
    var picked=document.querySelector('input[name=ip]:checked');
    if(!picked){show($('msg2'),'请选择日常登录地');return}
    var pass=$('newPass').value;
    if(pass.length<8){show($('msg2'),'新密码至少 8 位');return}
    $('submitBtn').disabled=true;
    post('/api/v1/auth/appeal/submit',{ticket:ticket,ip_choice:picked.value,new_password:pass}).then(function(){
      show($('msg2'),'申诉通过，请用新密码登录。',true);$('submitBtn').disabled=true;
      var a=document.createElement('a');a.href='/login';a.textContent='去登录';a.style='display:block;margin-top:12px';$('s2').appendChild(a);
    }).catch(function(e){show($('msg2'),e.message);$('submitBtn').disabled=false});
  };
})();
</script>
<div class="small"><a href="/login">返回登录</a> · <a href="/forgot">邮箱找回</a></div>`);
  const resetPage = (msg, { email = '', phone = '', channel = 'email' } = {}) => {
  const byPhone = channel === 'phone';
  return pageShell('重置密码', `${msg ? `<div class="msg" role="alert">${escapeHtml(msg)}</div>` : ''}
<style>
.reset-channel{display:flex;flex-wrap:wrap;justify-content:center;gap:4px 16px;margin:12px 0 4px}
.reset-channel label{margin:0;display:flex;align-items:center;gap:5px;cursor:pointer}
.reset-channel input{margin:0}.reset-section{border:0;padding:0;margin:0;min-width:0}
</style>
<form method="post" action="/reset" id="reset-form">
<div class="reset-channel" role="group" aria-label="找回方式"><label><input type="radio" name="channel" value="email"${byPhone ? '' : ' checked'}> 邮箱找回</label><label><input type="radio" name="channel" value="phone"${byPhone ? ' checked' : ''}> 手机号找回</label></div>
<fieldset class="reset-section" id="sec-email"${byPhone ? ' hidden disabled' : ''}><label for="reset-email">邮箱</label><input id="reset-email" name="email" type="email" value="${escapeHtml(email)}" autocomplete="email" required>
<label for="reset-code">重置码（邮件中的 6 位数字）</label><input id="reset-code" name="code" required maxlength="6" inputmode="numeric" autocomplete="one-time-code"></fieldset>
<fieldset class="reset-section" id="sec-phone"${byPhone ? '' : ' hidden disabled'}><label for="reset-phone">手机号</label><input id="reset-phone" name="phone" type="tel" value="${escapeHtml(phone)}" maxlength="13" placeholder="注册时使用的手机号" autocomplete="tel" required>
<label for="reset-smscode">短信重置码（6 位数字）</label><div class="code-row"><input id="reset-smscode" name="smscode" maxlength="6" inputmode="numeric" autocomplete="one-time-code" required><button type="button" id="sendPhoneBtn">获取短信码</button></div></fieldset>
<label for="reset-password">新密码（至少 8 位）</label><input id="reset-password" name="password" type="password" required minlength="8" autocomplete="new-password"><button>重置密码</button></form>
<script>
(function(){
var form=document.getElementById('reset-form');
var emailFields=document.getElementById('sec-email');
var phoneFields=document.getElementById('sec-phone');
function sync(){
  var byPhone=form.elements.channel.value==='phone';
  emailFields.hidden=emailFields.disabled=byPhone;
  phoneFields.hidden=phoneFields.disabled=!byPhone;
}
form.querySelectorAll('input[name=channel]').forEach(function(radio){radio.addEventListener('change',sync)});
sync();
document.getElementById('sendPhoneBtn').addEventListener('click',function(){
  var btn=this;
  var phone=form.elements.phone.value.trim();
  if(!phone){uiToast('请先填写手机号');return}
  function idle(){btn.disabled=false;btn.textContent='获取短信码'}
  btn.disabled=true;btn.textContent='发送中…';
  fetch('/api/v1/auth/reset/phone/code',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({phone:phone})})
    .then(function(r){return r.json().then(function(j){return{ok:r.ok,j:j}})})
    .then(function(r){
      if(!r.ok){idle();uiToast((r.j.error&&r.j.error.message)||'发送失败');return}
      uiToast('若手机号已注册，重置码将发送至该号码');
      var t=r.j.cooldown||60;
      btn.textContent=t+'s';
      var timer=setInterval(function(){
        if(--t<=0){clearInterval(timer);idle();return}
        btn.textContent=t+'s';
      },1000);
    }).catch(function(){idle();uiToast('网络错误')});
});
})();
</script>
<div class="small"><a href="/login">返回登录</a></div>`);
  };
  const byePage = pageShell('已退出', '<h1>已退出</h1><p class="tip">本设备的登录已删除。</p><div class="small"><a href="/login">重新登录</a></div>');
  const passwordResetPage = pageShell('密码已重置', '<p class="msg ok" role="status">密码已重置，请使用新密码登录。</p><div class="small"><a href="/login">返回登录</a></div>');
  return { loginPage, registerPage, forgotPage, appealPage, resetPage, passwordResetPage, byePage };
}
