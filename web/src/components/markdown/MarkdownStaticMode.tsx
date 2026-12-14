import { createContext, useContext } from 'react'

export const MarkdownStaticModeContext = createContext(false)

export const useMarkdownStaticMode = () => useContext(MarkdownStaticModeContext)
