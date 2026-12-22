import { create } from 'zustand'
import { useSettings } from '../../services/settings.js'

/** 设置弹窗的分组：通用设置 / 数据管理；家人版构建另有「账户」（余额/兑换/退出登录） */
export type SettingsSection = 'general' | 'data' | 'account'

/** 设置弹窗：侧边栏底部、没有 API Key 时的操作与 401 提示都可以打开；section 为打开时选中的分组 */
export const useSettingsDialog = create(() => ({
  open: false,
  section: 'general' as SettingsSection,
  /** #203：账户页「用量统计」整窗放大页 */
  statsOpen: false,
}))

export const openSettings = (section: SettingsSection) =>
  useSettingsDialog.setState({ open: true, section, statsOpen: false })

export const closeSettings = () => useSettingsDialog.setState({ open: false, statsOpen: false })

export const openUsageStats = () => useSettingsDialog.setState({ statsOpen: true })
export const closeUsageStats = () => useSettingsDialog.setState({ statsOpen: false })

/** 没有 API Key 时打开设置并选中 API Key 所在的「数据管理」，返回是否已有 Key。
 * Gravbit family：Key 由服务器注入、无配置入口——恒视为已就绪。 */
export const ensureApiKey = () => {
  if (__GRAVBIT_STANDALONE__ && !useSettings.getState().apiKey?.trim()) {
    openSettings('account')
    return false
  }
  if (__JINGLIAO_EDITION__ === 'family') {
    return true
  }
  if (useSettings.getState().apiKey) {
    return true
  }
  openSettings('data')
  return false
}
