import { useCallback, useMemo } from 'react'
import { api } from './api'
import { usePolled } from './hooks'

/** The members' ids, and what to call someone: the name FlowMat gives, with the id when two share it, and the id alone without a name. */
export function useNames(projectId: string) {
  const read = useCallback(() => api.members(projectId), [projectId])
  const { data } = usePolled(read, 300)
  return useMemo(() => {
    const names = new Map((data ?? []).map((one) => [one.userId, one.userName]))
    const name = (userId: string) => {
      const name = names.get(userId)
      if (!name) return userId
      return [...names.values()].filter((other) => other === name).length > 1 ? `${name}(${userId})` : name
    }
    return { name, members: [...names.keys()] }
  }, [data])
}
