/** Browser decoders apply EXIF. Only re-encode a small JPEG when its raw pixels are not upright. */
export function jpegOrientation(view: DataView): number {
  if (view.byteLength < 4 || view.getUint16(0) !== 0xffd8) return 1
  let cursor = 2
  while (cursor + 4 <= view.byteLength && view.getUint8(cursor) === 255) {
    while (cursor < view.byteLength && view.getUint8(cursor) === 255) cursor++
    if (cursor + 3 > view.byteLength) break
    const marker = view.getUint8(cursor++)
    if (marker === 0xda || marker === 0xd9) break
    const length = view.getUint16(cursor)
    const end = cursor + length
    if (length < 2 || end > view.byteLength) break
    const base = cursor + 8
    if (marker === 0xe1 && length >= 16 &&
        view.getUint32(cursor + 2) === 0x45786966 && view.getUint16(cursor + 6) === 0) {
      const order = view.getUint16(base)
      const le = order === 0x4949
      if ((!le && order !== 0x4d4d) || view.getUint16(base + 2, le) !== 42) return 1
      const table = base + view.getUint32(base + 4, le)
      if (table < base + 8 || table + 2 > end) return 1
      const entries = view.getUint16(table, le)
      for (let i = 0; i < entries; i++) {
        const pos = table + 2 + 12 * i
        if (pos + 12 > end) return 1
        if (view.getUint16(pos, le) === 0x112 &&
            view.getUint16(pos + 2, le) === 3 && view.getUint32(pos + 4, le) === 1) {
          const tag = view.getUint16(pos + 8, le)
          return tag >= 1 && tag <= 8 ? tag : 1
        }
      }
    }
    cursor = end
  }
  return 1
}

export async function needsUprightEncoding(file: Blob): Promise<boolean> {
  if (!/^image\/jpe?g$/i.test(file.type)) return false
  const header = await file.slice(0, 192 * 1024).arrayBuffer()
  return jpegOrientation(new DataView(header)) !== 1
}
