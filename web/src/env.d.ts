declare module '*.module.css' {
  const classes: Record<string, string>
  export default classes
}

declare module '*.css' {}

/** 公开 API 的地址，见 rspack.config.ts 的 createConfig */
declare const __API_ORIGIN__: string

/** Public self-host build never enters hosted Gravbit account mode. */
declare const __GRAVBIT_STANDALONE__: boolean

/** 构建变体（见 rspack.config.ts DefinePlugin）：main=自用线；family=家人版（账户/充值/壳挂钩，CONTRACT.md v1） */
declare const __JINGLIAO_EDITION__: 'main' | 'family'

/** Prism 语言包通过副作用注册到全局 Prism */
declare module 'prismjs/components/*' {}

/** KaTeX 化学公式扩展通过副作用注册到 KaTeX */
declare module 'katex/contrib/mhchem' {}

/** W-11（令 #027）：index 内联引导写入的静态资源基址（默认空=本地） */
interface Window {
  __GRAVBIT_ASSET_BASE?: string
}
