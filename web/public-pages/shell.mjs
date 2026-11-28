// The public Gravbit page templates. Inputs come from the host application.
const BRAND = 'Gravbit';
const SHARE_ID_RE = /^[A-Za-z0-9_-]{32}$/;
const validShareId = (id) => typeof id === 'string' && SHARE_ID_RE.test(id);
const jsonForScript = (value) => JSON.stringify(value).replace(/</g, '\\u003c');
const escapeHtml = (s) => String(s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const SITE_FOOTER_CSS = `.site-footer{font-size:12px;text-align:center;padding:16px;color:#6b7280}
.site-footer a{color:inherit;text-decoration:none}.site-footer a:hover{text-decoration:underline}`;
const PAGE_CSS = `*{box-sizing:border-box}body{background:#f4f6fa;font:15px/1.7 system-ui,-apple-system,"Microsoft YaHei",sans-serif;color:#1f2329;margin:0;min-height:100vh;min-height:100dvh;display:flex;flex-direction:column;align-items:center;padding:20px 0 0}
main{background:#fff;margin-block:auto;width:min(380px,calc(100% - 32px));padding:32px clamp(16px,6vw,30px);border:1px solid #e1e5ed;border-radius:20px;text-align:center}
h1{font-size:18px;margin:12px 0 6px}p.tip{color:#81858c;font-size:13px;margin:0 0 18px;text-align:center}
label{display:block;font-size:13px;color:#5b6069;margin:12px 0 4px;text-align:left}input{width:100%;box-sizing:border-box;border:1px solid #d8dbe2;border-radius:10px;padding:10px 12px;font-size:14px}
input[type=radio],input[type=checkbox]{width:auto;padding:0;accent-color:#082e83}
input:focus{outline:none;border-color:#082E83}
button{width:100%;background:#082E83;color:#fff;border:none;border-radius:10px;padding:11px 0;font-size:15px;margin-top:18px;cursor:pointer}
button:hover{background:#0B3E9F}
button:active{background:#061F5C}
.msg{background:#fdecec;color:#c4453c;border-radius:10px;padding:8px 12px;font-size:13px;margin-bottom:6px;text-align:center}
.msg:empty{display:none}
.ok{background:#e8f6ee;color:#2e9e5b}
.msg.info{background:#edf3fe;color:#3f4652}
.small{font-size:12px;color:#81858c;text-align:center;margin-top:16px}.small a{color:#082E83;text-decoration:none}
.logo{height:40px;width:auto;max-width:100%;object-fit:contain;border-radius:8px}
.code-row{display:flex;gap:8px}.code-row input{flex:1;min-width:0}.code-row button{width:auto;padding:0 14px;margin:0;background:#edf3fe;color:#082e83;font-weight:600;white-space:nowrap}
.code-row button:disabled{opacity:.65;cursor:not-allowed}
${SITE_FOOTER_CSS}`;
const brandImg = `<img class="logo" src="/brand/gravbit-lockup-light.svg" alt="${BRAND}">`;
const brandFavicon = '<link rel="icon" href="/brand/gravbit-mark.svg" type="image/svg+xml" sizes="any">';
const SHELL_UI = `<div id="uiToast" style="position:fixed;left:50%;transform:translateX(-50%);bottom:26px;background:#1f2329;color:#fff;border-radius:10px;padding:8px 18px;font-size:13px;opacity:0;transition:opacity .25s;pointer-events:none;z-index:99;max-width:80vw"></div>
<div id="uiModal" style="display:none;position:fixed;inset:0;background:rgba(10,14,24,.45);z-index:98;justify-content:center;align-items:center">
<div style="background:#fff;border-radius:16px;padding:22px 24px;width:min(340px,calc(100vw - 48px));box-shadow:0 16px 48px rgba(29,60,120,.18)">
<div id="uiModalTitle" style="font-size:15px;font-weight:600;margin-bottom:8px"></div>
<div id="uiModalBody" style="font-size:13px;color:#5b6069;margin-bottom:16px;line-height:1.6"></div>
<div style="display:flex;gap:10px;justify-content:flex-end"><button id="uiModalNo" class="btn2" style="background:#fff;border:1px solid #d8dbe2;color:#1f2329;border-radius:10px;padding:7px 16px;font-size:13px;cursor:pointer">取消</button><button id="uiModalYes" style="background:#082E83;border:none;color:#fff;border-radius:10px;padding:7px 16px;font-size:13px;cursor:pointer">确认</button></div>
</div></div>
<script>
function uiToast(m){var t=document.getElementById('uiToast');t.textContent=m;t.style.opacity='.94';clearTimeout(t.__h);t.__h=setTimeout(function(){t.style.opacity='0'},2200)}
function uiConfirm(opt){return new Promise(function(ok){var md=document.getElementById('uiModal');document.getElementById('uiModalTitle').textContent=opt.title||'请确认';document.getElementById('uiModalBody').textContent=opt.body||'';var yes=document.getElementById('uiModalYes');yes.textContent=opt.yes||'确认';yes.style.background=opt.danger?'#c4453c':'#082E83';md.style.display='flex';function close(v){md.style.display='none';document.getElementById('uiModalYes').onclick=null;document.getElementById('uiModalNo').onclick=null;ok(v)}yes.onclick=function(){close(true)};document.getElementById('uiModalNo').onclick=function(){close(false)};md.onclick=function(e){if(e.target===md)close(false)}})}
</script>`;
const SITE_FOOTER = '<footer class="site-footer"><a href="https://beian.miit.gov.cn" target="_blank" rel="noreferrer">ICP备2025509575号-1</a></footer>';
const pageShell = (title, body) => `<!doctype html><html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="robots" content="noindex,nofollow"><title>${title} · ${BRAND}</title>${brandFavicon}<style>${PAGE_CSS}</style></head><body><main>${brandImg}${body}</main>${SITE_FOOTER}${SHELL_UI}</body></html>`;
function acquisitionLink(pathname, source) {
  return !source || source === 'direct' ? pathname : pathname + '?utm_source=' + encodeURIComponent(source);
}
function acquisitionViewScript(stage, source, nonce = '') {
  const route = '/api/v1/public/acquisition/view?stage=' + stage + '&source=' + encodeURIComponent(source || 'direct');
  return `<script${nonce ? ` nonce="${escapeHtml(nonce)}"` : ''}>
fetch(${jsonForScript(route)},{method:'POST',keepalive:true,headers:{'X-Gravbit-View':'1'}}).catch(function(){});
</script>`;
}

export { pageShell, PAGE_CSS, SITE_FOOTER, brandFavicon, brandImg, escapeHtml, validShareId, acquisitionLink, acquisitionViewScript, jsonForScript };
