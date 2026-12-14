/** node-qrcode 浏览器端声明（仅用到 toDataURL） */
declare module 'qrcode' {
  export function toDataURL(
    text: string,
    options?: { width?: number; margin?: number; color?: { dark?: string; light?: string } }
  ): Promise<string>
}
