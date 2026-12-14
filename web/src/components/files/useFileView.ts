import { useEffect, useState } from 'react'
import {
  canUseServerFileContent,
  getFileViewType,
  isImage,
  serverFileContentUrl,
} from '../../services/attachments.js'
import { loadFile } from '../../services/chat/db.js'

const createViewUrl = (original: Blob, type: string) => {
  const blob = original.slice(0, original.size, type || 'application/octet-stream')
  if (type !== 'image/svg+xml') {
    return URL.createObjectURL(blob)
  }
  // SVG 缩略图用 data: 地址，单独打开图片时也与应用隔离。
  return new Promise<string>((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(reader.result as string)
    reader.onerror = () => reject(reader.error)
    reader.readAsDataURL(blob)
  })
}

/**
 * 草稿传 File，已发送的附件传 IndexedDB 原件 ID。
 * 本机有原件时优先 blob:，换设备/清缓存后回落到同源 content 端点（自动带 Cookie）。
 */
export const useFileView = (source: File | string, name: string, serverId?: string | null) => {
  const type = getFileViewType(name)
  const remoteUrl = serverId && canUseServerFileContent() ? serverFileContentUrl(serverId) : null
  const [state, setState] = useState<{ source: File | string; type: string; url: string | null }>()
  useEffect(() => {
    let active = true
    const loadLocal = async (): Promise<Blob | undefined> => {
      if (typeof source !== 'string') {
        // 服务端拆分 part 没有本地原件（0 字节占位）：直接走同源 content 端点
        return source.size === 0 && serverId ? undefined : source
      }
      const first = await loadFile(source)
      if (first || source.startsWith('file-')) {
        return first
      }
      // 刚发送时消息先渲染、原件事务可能还没提交：短暂重试，避免误走远端重复下载
      for (let attempt = 0; attempt < 2; attempt++) {
        await new Promise((resolve) => setTimeout(resolve, 120))
        const blob = await loadFile(source)
        if (blob) {
          return blob
        }
      }
      return undefined
    }
    const pending = loadLocal()
      .then((blob) => (active && blob ? createViewUrl(blob, type) : null))
      .catch(() => null)
    void pending.then((url) => {
      if (active) {
        setState({ source, type, url })
      }
    })
    return () => {
      active = false
      void pending.then((url) => {
        if (url?.startsWith('blob:')) {
          URL.revokeObjectURL(url)
        }
      })
    }
  }, [source, type, serverId])

  const resolved = state?.source === source && state.type === type
  const localUrl = resolved ? state.url : undefined
  // 本地查完且没有原件才用远端；避免已有 blob 的附件重复下载
  const url = localUrl ?? (resolved ? remoteUrl : undefined)
  const image = isImage(type)
  const openInTab = type === 'application/pdf' || (image && type !== 'image/svg+xml')
  const action = openInTab ? { target: '_blank', rel: 'noreferrer' } : { download: name }
  return { url, image, link: url ? { href: url, ...action } : undefined }
}
