import assert from 'node:assert/strict'
import test from 'node:test'
import { en } from '../src/i18n/en.ts'
import { zh } from '../src/i18n/zh.ts'
import { parseLocalePreference, parseLocale, resolveLocale } from '../src/services/locale.ts'

test('System selects Chinese for Chinese tags and English for other languages', () => {
  for (const tag of ['zh', 'zh-CN', 'zh-Hans-SG', 'zh-Hant-TW', 'ZH-hk']) {
    assert.equal(resolveLocale('system', tag), 'zh-CN', tag)
  }
  for (const tag of ['en', 'en-GB', 'ms-MY', 'ar-SA', 'ja-JP', 'es-419', '', 'zho']) {
    assert.equal(resolveLocale('system', tag), 'en-US', tag)
  }
})

test('Explicit selections beat the system and the old account wire rejects unknown values', () => {
  assert.equal(resolveLocale('zh-CN', 'en-US'), 'zh-CN')
  assert.equal(resolveLocale('en-US', 'zh-CN'), 'en-US')
  assert.equal(parseLocalePreference('system'), 'system')
  assert.equal(parseLocalePreference('zh-CN'), 'zh-CN')
  assert.equal(parseLocalePreference('other'), null)
  assert.equal(parseLocale('system'), null)
  assert.equal(parseLocale(undefined), null)
})

test('Both dictionaries contain the same nonempty keys and interpolation arguments', () => {
  assert.deepEqual(Object.keys(en).sort(), Object.keys(zh).sort())
  const params = (value) => [...new Set([...value.matchAll(/\{(\w+)\}/g)].map((x) => x[1]))].sort()
  for (const key of Object.keys(zh)) {
    assert.ok(en[key].trim() && zh[key].trim(), key)
    assert.deepEqual(params(en[key]), params(zh[key]), key)
    assert.ok(!/\p{Script=Han}/u.test(en[key]), key)
  }
})
