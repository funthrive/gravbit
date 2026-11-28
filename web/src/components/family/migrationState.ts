import { create } from 'zustand'

/** 迁移向导开合（BYOK 账户页入口与启动恢复共用） */
export const useMigrationWizard = create<{ open: boolean }>(() => ({ open: false }))

export const openMigrationWizard = () => useMigrationWizard.setState({ open: true })
export const closeMigrationWizard = () => useMigrationWizard.setState({ open: false })
