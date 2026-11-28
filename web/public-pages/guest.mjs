// The public Gravbit page templates. Inputs come from the host application.
import { brandFavicon, escapeHtml, acquisitionLink, acquisitionViewScript, jsonForScript } from './shell.mjs';

const displayYuan = (micro) => (micro / 1e6).toFixed(2);

export function guestPricing({ meta, membership, normalTokens, memberTokens }) {
  const { peak } = meta;
  const hasPeak = peak.schedule.windows.length > 0 && peak.schedule.days.length > 0;
  const yuan = (micro) => '￥' + displayYuan(micro).replace(/\.00$/, '');
  const available = membership.enabled && (membership.monthly_micro || membership.annual_micro);
  const tokens = (value) => (value / 1000) + 'k';
  // meta.prices is already in micro-yuan per 1k tokens. Retain micro-yuan precision for low rates.
  const rateCells = (price, factors) => factors.map((factor) =>
    `<td>${price > 0 ? '￥' + (Math.round(price * factor) / 1e6).toFixed(6).replace(/\.?0+$/, '') : '—'}</td>`).join('');
  const normalFactors = hasPeak ? [peak.offpeakMultiplier, peak.multiplier] : [peak.offpeakMultiplier];
  const memberFactors = hasPeak ? [peak.memberOffpeakMultiplier, peak.memberPeakMultiplier] : [peak.memberOffpeakMultiplier];
  const rows = meta.models.map((model) => {
    const price = meta.prices[model.id];
    return `<tr><th scope="row">${escapeHtml(model.name)}${model.vision ? '<small>支持图片</small>' : ''}</th>
${rateCells(price, normalFactors)}${available ? rateCells(price, memberFactors) : ''}</tr>`;
  }).join('');
  const plans = [
    membership.monthly_micro ? yuan(membership.monthly_micro) + ' / 月' : '',
    membership.annual_micro ? yuan(membership.annual_micro) + ' / 年' : '',
  ].filter(Boolean).join(' · ');
  const daily = [normalTokens ? '非会员 ' + tokens(normalTokens) : '', available && memberTokens ? '会员 ' + tokens(memberTokens) : ''].filter(Boolean);
  const schedule = hasPeak ? ' · 高峰 ' + escapeHtml(peak.display) : '';
  const columnNames = hasPeak ? ['闲时', '高峰'] : ['单价'];
  if (available) columnNames.push(...(hasPeak ? ['会员闲时', '会员高峰'] : ['会员单价']));
  return `<details id="pricing" class="pricing">
<summary>价格</summary>
<div class="pricing-content"><p>￥ / k Token${schedule}</p>
${rows ? `<div class="table-scroll" role="region" aria-label="模型对话价格" tabindex="0"><table>
<thead><tr><th scope="col">模型</th>${columnNames.map((name) => `<th scope="col">${name}</th>`).join('')}</tr></thead>
<tbody>${rows}</tbody></table></div>` : '<p>暂无公开模型价格。</p>'}
${available ? `<p><strong>会员价格</strong> ${plans}</p>` : ''}
${daily.length ? `<p><strong>每日 Flash Token</strong> ${daily.join(' · ')}</p>` : ''}
<p>自带 Key 由服务商计费 · <a href="/recharge-terms">其他服务费用</a></p></div>
</details>`;
}

export function guestHome({ nonce = '', source = 'direct', trial = null, questionMax = 2000, pricing, countView = false } = {}) {
  const register = acquisitionLink('/register', source);
  return `<!doctype html>
<html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Gravbit</title>
<meta name="description" content="免登录试用，支持自带 API Key。">
<link rel="canonical" href="https://chatbot.funthrive.cn/">
${brandFavicon}
<style nonce="${escapeHtml(nonce)}">
*{box-sizing:border-box}
:root{color-scheme:light dark;--bg:#f7f9fc;--surface:#fff;--text:#172236;--muted:#52647b;--line:#dbe3ee;--accent:#123c94;--primary:#1653bc;--on-primary:#fff;--soft:#edf4ff;--focus:#367ae7}
@media(prefers-color-scheme:dark){:root{--bg:#121720;--surface:#1a2230;--text:#e6edf7;--muted:#a1b0c5;--line:#344258;--accent:#afccff;--primary:#9dc3ff;--on-primary:#0f2546;--soft:#223755;--focus:#9dc3ff}}
body{margin:0;min-height:100vh;display:flex;flex-direction:column;background:var(--bg);color:var(--text);font:16px/1.6 system-ui,-apple-system,"Microsoft YaHei",sans-serif}
a{color:var(--accent);text-underline-offset:3px}button,input{font:inherit}button{cursor:pointer}
:focus-visible{outline:2px solid var(--focus);outline-offset:3px}[hidden]{display:none!important}
header{width:min(100%,1120px);min-height:64px;margin:0 auto;padding:10px clamp(16px,4vw,36px);display:flex;align-items:center;justify-content:space-between;gap:10px}
.brand{display:block}
.brand img{display:block;width:auto;height:30px}
nav,.foot-links,.chat-meta{display:flex;align-items:baseline;flex-wrap:wrap;gap:8px 16px}
nav a,.foot-links a{color:var(--muted);text-decoration:none}nav a:hover,.foot-links a:hover{text-decoration:underline}
main,footer{width:min(100% - 32px,720px);margin:0 auto}
main{flex:1;padding:clamp(50px,13vh,118px) 0 40px}
.conversation{padding:5px 0 9px}
.question{max-width:90%;width:fit-content;margin:4px 0 11px auto;background:var(--soft);padding:9px 13px;border-radius:12px}
.answer,.question{white-space:pre-wrap;overflow-wrap:anywhere}
.answer{margin:3px 0 14px}
.guest-loading{display:block;width:28px;height:28px;margin:0 0 10px;animation:guest-mark-pulse 1.4s ease-in-out infinite alternate}
@keyframes guest-mark-pulse{from{opacity:.65;transform:scale(.85) rotate(-7deg)}to{opacity:1;transform:scale(1) rotate(0)}}
@media(prefers-reduced-motion:reduce){.guest-loading{animation:none}}
.composer{display:flex;align-items:center;gap:8px;padding:6px;border:1px solid var(--line);border-radius:12px;background:var(--surface)}
.composer input{min-width:0;flex:1;background:transparent;color:var(--text);border:0;padding:7px 9px}.composer input::placeholder{color:var(--muted)}
.composer button{width:42px;height:42px;border:0;border-radius:8px;background:var(--primary);color:var(--on-primary);display:grid;place-items:center}
.composer button:disabled{opacity:.55;cursor:default}
.chat-meta{justify-content:space-between;margin:9px 0 0;font-size:14px}
.hint{color:var(--muted);margin:0;overflow-wrap:anywhere}
.pricing{margin:0 0 12px}
.pricing summary{width:fit-content;cursor:pointer;color:var(--muted)}
.pricing-content{margin-top:8px}
.pricing p{margin:0 0 9px}
table{width:100%;border-collapse:collapse;text-align:left;font-variant-numeric:tabular-nums}
th,td{padding:9px 10px;border-bottom:1px solid var(--line)}td{white-space:nowrap}
th small{display:block;color:var(--muted);font-weight:400}
.table-scroll{overflow-x:auto;margin:0 0 13px}
footer{padding:12px 0 20px;border-top:1px solid var(--line);color:var(--muted);font-size:13px}
.visually-hidden{position:absolute;width:1px;height:1px;padding:0;margin:-1px;overflow:hidden;clip-path:inset(50%);white-space:nowrap}
@media(max-width:490px){header{min-height:56px}.brand img{height:24px}nav{font-size:14px}th,td{padding:8px 5px}}
</style></head><body>
<header><a class="brand" href="/" aria-label="Gravbit 首页"><picture><source srcset="/brand/gravbit-lockup-dark.svg" media="(prefers-color-scheme: dark)"><img src="/brand/gravbit-lockup-light.svg" alt="" width="218" height="55"></picture></a>
<nav aria-label="站点导航"><a href="${acquisitionLink('/login', source)}">登录</a><a href="${register}">注册</a></nav></header>
<main>
<section class="chat" aria-label="访客对话体验">
<div class="conversation" id="guest-transcript" role="log" aria-label="访客对话" hidden></div>
<img id="guest-loading" class="guest-loading" src="/brand/gravbit-mark.svg" width="28" height="28" alt="" hidden>
<div class="composer">
<label for="guest-question" class="visually-hidden">输入问题</label>
<input id="guest-question" type="text" placeholder="输入问题" autocomplete="off" aria-describedby="guest-hint" maxlength="${escapeHtml(questionMax)}"${trial?.exhausted ? ' disabled' : ''}>
<button type="button" id="guest-send" aria-label="发送问题"${trial?.exhausted ? ' disabled' : ''}><svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 19V5m-6 6 6-6 6 6"/></svg></button>
</div>
<div class="chat-meta"><p class="hint" id="guest-hint" role="status">${!trial ? '登录或自带 Key 后可提问'
  : trial.daily_limit ? '今日试用已用完'
  : trial.exhausted ? '试用已用完'
  : '剩余 ' + trial.remaining_tokens.toLocaleString('en-US') + ' Token'}</p><a href="/byok">自带 API Key</a></div>
<noscript><p class="hint">试用需要 JavaScript。</p></noscript>
</section>
</main>
<footer>${pricing ? guestPricing(pricing) : ''}
<div class="foot-links"><a href="/dl/gravbit">安卓下载</a><a href="/terms">用户协议</a><a href="/privacy">隐私政策</a><a href="https://beian.miit.gov.cn" target="_blank" rel="noreferrer">ICP备2025509575号-1</a></div></footer>
<script nonce="${escapeHtml(nonce)}">
const hint = document.getElementById('guest-hint');
const question = document.getElementById('guest-question');
const send = document.getElementById('guest-send');
const transcript = document.getElementById('guest-transcript');
const loading = document.getElementById('guest-loading');
const trial = ${jsonForScript(trial)};
const history = [];
let busy = false;
let exhausted = trial?.exhausted;
function bubble(kind, text) {
  const paragraph = document.createElement('p');
  paragraph.className = kind;
  paragraph.textContent = text;
  transcript.append(paragraph);
  return paragraph;
}
async function continueQuestion() {
  if (busy || exhausted) return;
  const value = question.value.trim();
  if (!value) { question.focus(); return; }
  if (!trial) {
    hint.textContent = '登录或自带 Key 后可提问';
    return;
  }
  const latest = { role: 'user', content: value };
  const messages = [...history.slice(-6), latest];
  const encoder = new TextEncoder();
  while (messages.length > 1 &&
         messages.reduce((size, message) => size + encoder.encode(message.content).length, 0) > trial.max_context_bytes) {
    messages.splice(0, 2);
  }
  busy = true;
  send.disabled = true;
  question.readOnly = true;
  hint.textContent = '回答中…';
  transcript.hidden = false;
  const prompt = bubble('question', value);
  loading.hidden = false;
  try {
    const response = await fetch(${jsonForScript(acquisitionLink('/api/v1/public/guest-chat', source))}, {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ messages }),
    });
    const state = await response.json();
    exhausted = state.exhausted || state.error === 'TRIAL_UNAVAILABLE';
    if (!response.ok) {
      prompt.remove();
      transcript.hidden = !history.length;
      hint.textContent = state.message || state.error?.message || '暂时无法发送，请重试。';
      return;
    }
    bubble('answer', state.answer);
    history.splice(0, history.length, ...messages, { role: 'assistant', content: state.answer });
    question.value = '';
    hint.textContent = state.daily_limit ? '今日试用已用完'
      : exhausted ? '试用已用完'
      : '剩余 ' + state.remaining_tokens.toLocaleString('en-US') + ' Token';
  } catch {
    prompt.remove();
    transcript.hidden = !history.length;
    hint.textContent = '连接中断，请重试。';
  } finally {
    loading.hidden = true;
    busy = false;
    send.disabled = !!exhausted;
    question.readOnly = false;
    question.disabled = !!exhausted;
  }
}
send.addEventListener('click', continueQuestion);
question.addEventListener('keydown', (event) => {
  if (event.key === 'Enter' && !event.isComposing && event.keyCode !== 229) continueQuestion();
});
</script>${countView ? acquisitionViewScript('home', source, nonce) : ''}</body></html>`;
}
