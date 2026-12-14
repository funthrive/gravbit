// The public Gravbit page templates. Inputs come from the host application.
import { brandFavicon, brandImg, PAGE_CSS, SITE_FOOTER, escapeHtml, jsonForScript, validShareId } from './shell.mjs';

export function downloadPage({ hasApk = false, details = '', direct = '', campus = '', probe = '', backup = direct, campusOrigin = '' } = {}) {
  return `<!doctype html>
<html lang="zh-CN"><head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Gravbit 安卓下载</title>
${brandFavicon}
${hasApk ? `<noscript><meta http-equiv="refresh" content="0;url=${escapeHtml(direct)}"></noscript>` : ''}
<style>
${PAGE_CSS}
.logo{max-width:100%;height:42px;object-fit:contain}
.download{display:block;background:#082e83;color:#fff;text-decoration:none;padding:10px 16px;border-radius:10px;margin:16px 0 12px}
.sources{display:flex;justify-content:center;flex-wrap:wrap;gap:4px 18px}
.sources a{color:#082e83;padding:6px 0}
</style></head><body>
<main>
${brandImg}
<h1>安卓下载</h1>
${details ? `<p class="tip">${escapeHtml(details)}</p>` : ''}
<p class="tip" id="download-status" role="status">${hasApk ? '正在选择下载线路…' : '暂时无法下载，请稍后重试。'}</p>
${hasApk ? `<a class="download" href="${escapeHtml(direct)}">下载 Android 安装包</a>
${campus || direct !== backup ? `<div class="sources">${campus ? `<a href="${escapeHtml(campus)}">校园下载</a>` : ''}${direct !== backup ? `<a href="${escapeHtml(backup)}">备用下载</a>` : ''}</div>` : ''}` : ''}
</main>
${SITE_FOOTER}
${hasApk ? `<script>
(function(){
  var direct=${jsonForScript(direct)}, campus=${jsonForScript(campus)}, probe=${jsonForScript(probe)};
  var frame, timer, started=false;
  function finish(url){
    if(started)return;
    started=true;
    clearTimeout(timer);
    window.removeEventListener('message',onProbe);
    if(frame)frame.remove();
    document.getElementById('download-status').textContent='正在启动下载。若未开始，可点下方链接。';
    if(url)location.replace(url);
  }
  function onProbe(event){
    if(!frame||event.origin!==${jsonForScript(campusOrigin)}||event.source!==frame.contentWindow)return;
    if(event.data&&event.data.type==='gravbit-download-check')finish(event.data.ok===true?campus:direct);
  }
  function permissionGranted(name){
    return navigator.permissions.query({name:name}).then(function(p){return p.state==='granted'});
  }
  function canProbe(){
    if(!navigator.permissions||!navigator.permissions.query)return Promise.resolve(true);
    return permissionGranted('local-network')
      .catch(function(){return permissionGranted('local-network-access')})
      .catch(function(){return true});
  }
  function startProbe(){
    frame=document.createElement('iframe');
    frame.hidden=true;
    frame.title='校园下载线路检查';
    frame.setAttribute('sandbox','allow-scripts allow-same-origin');
    frame.setAttribute('allow','local-network ${campusOrigin}; local-network-access ${campusOrigin}');
    frame.src=probe;
    window.addEventListener('message',onProbe);
    document.body.appendChild(frame);
  }
  document.querySelectorAll('main a').forEach(function(link){
    link.addEventListener('click',function(){finish()});
  });
  if(!probe){finish(direct);return}
  timer=setTimeout(function(){finish(direct)},300);
  canProbe().then(function(ok){
    if(started)return;
    if(ok)startProbe();
    else finish(direct);
  });
})();
</script>` : ''}
</body></html>`;
}

export function byokEntryPage() {
  return `<!doctype html>
<html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="robots" content="noindex,nofollow"><title>自带 Key 模式 · Gravbit</title>
${brandFavicon}
<style>
${PAGE_CSS}
body{line-height:1.85}
main{width:min(520px,calc(100% - 32px));padding:34px clamp(16px,6vw,40px);text-align:left;overflow-wrap:anywhere}
h1{font-size:17px;color:#082E83;margin:22px 0 10px}
p{margin:8px 0}
.enter{display:block;text-align:center;margin:22px 0 8px;padding:12px;background:#082E83;color:#fff;border-radius:10px;text-decoration:none;font-weight:600}
.small{margin:0;font-size:13px}
</style></head><body>
<main>
${brandImg}
<h1>自带 Key 模式</h1>
<p>自带 Key 模式下，API Key 只保存在本设备的本地存储中，不上传到 Gravbit 服务器；对话请求由您的设备直接发往 api.deepseek.com，不经过 Gravbit 服务器。</p>
<p>您可以自行验证：电脑浏览器按 F12 打开"网络"面板，发起一次对话，对话请求只会发往 api.deepseek.com。清除浏览器站点数据，或在 App 内退出该模式，即可删除本地保存的 Key。</p>
<p>您发送的内容由 DeepSeek 作为 API 服务提供方接收。</p>
<a class="enter" href="/byok/app" onclick="try{localStorage.setItem('chat-demo:mode','byok')}catch(e){}">进入</a>
<p class="small"><a href="/login">平台账号登录</a></p>
</main>
${SITE_FOOTER}
</body></html>`;
}

export function sharedConversationPage({ id, expiresAt, question, answer }) {
  if (!validShareId(id)) throw new TypeError('Invalid share ID');
  return `<!doctype html><html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="robots" content="noindex,nofollow"><meta name="referrer" content="no-referrer"><title>Gravbit · 分享的对话</title><style>body{font-family:system-ui,sans-serif;margin:0;background:#f5f7fb;color:#202632}main{max-width:760px;margin:auto;padding:24px 16px 60px}section{background:white;border-radius:14px;margin:16px 0;padding:18px;overflow-wrap:anywhere}h1{font-size:22px}h2{font-size:15px;color:#556}p{white-space:pre-wrap;line-height:1.6;margin:0}.note{color:#556;font-size:13px;margin:12px 0}a{display:block;text-align:center;padding:14px;border-radius:10px;background:#345bea;color:white;text-decoration:none}</style></head><body><main><h1>Gravbit · 分享的对话</h1><p class="note">这是用户分享的对话，AI 生成内容仅供参考，请自行核实。有效期至 ${escapeHtml(new Intl.DateTimeFormat("zh-CN", {dateStyle: "medium", timeStyle: "short", timeZone: "Asia/Shanghai"}).format(new Date(expiresAt)))}（北京时间）。</p><section><h2>问题</h2><p>${escapeHtml(question)}</p></section><section><h2>回答</h2><p>${escapeHtml(answer)}</p></section><a href="/?continueShare=${encodeURIComponent(id)}">继续聊</a></main></body></html>`;
}
