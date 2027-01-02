import { api, type Severity } from './api'
import { FormDialog, textOf } from './FormDialog'

export const SEVERITY: Record<Severity, string> = { minor: '가벼움', major: '큼', critical: '아주 큼' }

export type Problem = { title: string; description?: string; itemId: string | null; jobId: string | null; defectLogIds: string[] }

/** Writes a nonconformity. The title is all that is asked of someone at a machine; the foreman adds the rest. */
export function RaiseNcr({ projectId, problem, onClose, onDone }: { projectId: string; problem: Problem; onClose: () => void; onDone: (ncrNo: string) => void }) {
  return (
    <FormDialog title="문제 알리기" action="알리기" onClose={onClose} onSend={async (form, requestId) => {
      const ncr = await api.raiseNcr({
        requestId, projectId, title: textOf(form, 'title') ?? '', description: textOf(form, 'description'), severity: (textOf(form, 'severity') as Severity | null),
        itemId: problem.itemId, jobId: problem.jobId, defectLogIds: problem.defectLogIds,
      })
      onDone(ncr.ncrNo)
    }}>
      <label>무엇이 잘못됐나요?<input name="title" maxLength={200} defaultValue={problem.title} required autoFocus /></label>
      <label>자세히<input name="description" maxLength={2000} defaultValue={problem.description} /></label>
      <label>심각도
        <select name="severity" defaultValue="">
          <option value="">{problem.defectLogIds.length > 0 ? '불량에서 가장 큰 것' : '가벼움'}</option>
          {Object.entries(SEVERITY).map(([id, label]) => <option key={id} value={id}>{label}</option>)}
        </select>
      </label>
    </FormDialog>
  )
}
