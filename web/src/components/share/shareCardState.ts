import { create } from 'zustand'
import type { ShareDocument } from './shareTypes.js'

type ShareState = {
  document: ShareDocument | null
  open: (document: ShareDocument) => void
  close: () => void
}

export const useShareStore = create<ShareState>((set) => ({
  document: null,
  open: (document) => set({ document }),
  close: () => set({ document: null }),
}))
