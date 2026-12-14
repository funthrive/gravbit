// W-11（令 #027）：静态资产基址运行时可切。
// 页面入口与 API/Cookie 始终在 chatbot.gravbit.invalid；校园内 JS 由 index 内联引导探测 dist.gravbit.invalid，
// 可达时设 window.__GRAVBIT_ASSET_BASE='https://dist.gravbit.invalid/gravbit'，本文件所有绝对引用经 asset() 拼接；
// 默认空串=本地路径（不可达/无 JS 兜底）。构建媒体（字体等）随 JS 所在源解析（publicPath auto）。
export const asset = (path: string): string => `${window.__GRAVBIT_ASSET_BASE ?? ''}${path}`
