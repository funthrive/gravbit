import assert from 'node:assert/strict';
import test from 'node:test';
import vm from 'node:vm';
import { createAuthPages } from './auth.mjs';
import { byokEntryPage, downloadPage, sharedConversationPage } from './entry.mjs';
import { guestHome } from './guest.mjs';

function checkInlineScripts(html) {
  for (const [, script] of html.matchAll(/<script(?:\s[^>]*)?>([\s\S]*?)<\/script>/g)) {
    new vm.Script(script);
  }
}

test('account pages keep the production entry points and escape notices', () => {
  const pages = createAuthPages({
    modes: { phone: 'required', email: 'optional', qq: 'optional' },
    enableQQ: true,
    signupBonus: 1_000_000,
    inviterReward: 10_000_000,
    maxInvites: 4,
  });
  const login = pages.loginPage('<test>', '', 's'.repeat(32), 'github');
  assert.match(login, /手机号或邮箱/);
  assert.match(login, /action="\/login\?utm_source=github"/);
  assert.match(login, /&lt;test&gt;/);
  assert.match(login, /QQ 登录/);
  const register = pages.registerPage(null, false, null, '', 'ref-example', 'github', true);
  assert.match(register, /最多 4 位有效邀请/);
  assert.match(register, /name="phone" type="tel" required/);
  for (const html of [login, register, pages.forgotPage(), pages.appealPage(), pages.resetPage(null, { channel: 'phone' }), pages.byePage]) {
    checkInlineScripts(html);
  }
});

test('guest UI shows the supplied quota and pricing without embedding account data', () => {
  const html = guestHome({
    nonce: 'test-nonce',
    source: 'github',
    trial: { remaining_tokens: 2000, max_context_bytes: 8000 },
    questionMax: 1200,
    countView: true,
    pricing: {
      meta: {
        models: [{ id: 'flash', name: 'Flash' }],
        prices: { flash: 1000 },
        peak: {
          schedule: { windows: [], days: [] },
          offpeakMultiplier: 1,
          memberOffpeakMultiplier: 1,
        },
      },
      membership: { enabled: true, monthly_micro: 9_000_000 },
      normalTokens: 1000,
      memberTokens: 5000,
    },
  });
  assert.match(html, /剩余 2,000 Token/);
  assert.match(html, /非会员 1k · 会员 5k/);
  assert.match(html, /maxlength="1200"/);
  assert.match(html, /\/api\/v1\/public\/guest-chat\?utm_source=github/);
  checkInlineScripts(html);
  assert.match(guestHome({ trial: { exhausted: true } }), /试用已用完/);
});

test('entry pages render safe share text and preserve the Android route chooser', () => {
  assert.match(byokEntryPage(), /href="\/byok\/app"/);
  assert.match(downloadPage(), /暂时无法下载/);
  const download = downloadPage({
    hasApk: true,
    direct: 'https://example.com/direct.apk',
    backup: 'https://example.com/backup.apk',
    campus: 'https://example.org/campus.apk',
    campusOrigin: 'https://example.org',
    probe: 'https://example.org/probe',
  });
  assert.match(download, /正在选择下载线路/);
  assert.match(download, /备用下载/);
  checkInlineScripts(download);
  const id = 's'.repeat(32);
  const share = sharedConversationPage({
    id,
    question: '<example>',
    answer: '示例答案',
    expiresAt: '2030-01-01T12:00:00Z',
  });
  assert.match(share, /&lt;example&gt;/);
  assert.match(share, new RegExp('continueShare=' + id));
});
