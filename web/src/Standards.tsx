import { useCallback, useState } from 'react'
import { api, type Standard, type StandardContent } from './api'
import { FormDialog, textOf } from './FormDialog'
import { messageOf, usePolled } from './hooks'
import { limits } from './Records'
import { parseMeasured } from './work'

const STAGE: Record<Standard['stage'], string> = { production: '생산', receipt: '입고', any: '언제나' }

/** The checks each item gets, with their limits. */
export function Standards({ projectId }: { projectId: string }) {
  const read = useCallback(async () => {
    const [standards, items] = await Promise.all([api.standards(projectId), api.items(projectId)])
    return { standards, items: items.filter((one) => one.active) }
  }, [projectId])
  const { data, error, reload } = usePolled(read, 60)
  const [editing, setEditing] = useState<Standard | 'new' | null>(null)
  const [refusal, setRefusal] = useState<string | null>(null)
  const old = editing === 'new' ? null : editing

  const number = (form: FormData, field: string) => {
    const text = textOf(form, field)
    const value = text === null ? null : parseMeasured(text)
    if (text !== null && value === null) throw new Error('한계는 숫자로 적으세요.')
    return value
  }
  const remove = (one: Standard) => api.removeStandard(one.standardId).then(() => { setRefusal(null); void reload() }, (problem: unknown) => setRefusal(messageOf(problem)))

  return (
    <>
      <div className="row"><button className="primary" onClick={() => setEditing('new')}>기준 더하기</button></div>
      {(refusal ?? error) && <p role="alert" className="error">{refusal ?? error}</p>}
      {data?.standards.length === 0 && <p className="empty">검사 기준이 없습니다. 품목마다 무엇을 어떤 한계로 검사할지 정합니다.</p>}
      <ul className="jobs">
        {data?.standards.map((one) => (
          <li key={one.standardId} className="panel head">
            <div>
              <strong>{one.itemCode} {one.inspectionType}</strong> {limits(one)} {one.required && <span className="badge running">필수</span>} {!one.active && <span className="badge retired">안 씀</span>}
              <p className="muted">{one.itemName} · {STAGE[one.stage]}{one.note && ` · ${one.note}`}</p>
            </div>
            <div className="row">
              <button aria-label={`${one.itemCode} ${one.inspectionType} 고치기`} onClick={() => setEditing(one)}>고치기</button>
              <button className="danger" aria-label={`${one.itemCode} ${one.inspectionType} 지우기`} onClick={() => void remove(one)}>지우기</button>
            </div>
          </li>
        ))}
      </ul>
      {editing && (
        <FormDialog title={old ? '검사 기준 고치기' : '검사 기준 더하기'} action="저장" onClose={() => { setEditing(null); void reload() }} onSend={async (form) => {
          const content: StandardContent = {
            inspectionType: textOf(form, 'type') ?? '', stage: textOf(form, 'stage') as Standard['stage'], standardMin: number(form, 'min'), standardMax: number(form, 'max'),
            unit: textOf(form, 'unit'), required: form.get('required') !== null, active: old ? form.get('active') !== null : true, note: textOf(form, 'note'),
          }
          await (old ? api.changeStandard(old.standardId, content) : api.addStandard({ ...content, projectId, itemId: textOf(form, 'item') ?? '' }))
        }}>
          {old ? <p>{old.itemCode} {old.itemName}</p> : <label>품목<select name="item" required>{data?.items.map((one) => <option key={one.itemId} value={one.itemId}>{one.itemCode} {one.itemName}</option>)}</select></label>}
          <label>무엇을 검사하나요?<input name="type" maxLength={50} defaultValue={old?.inspectionType} required autoFocus /></label>
          <label>언제<select name="stage" defaultValue={old?.stage}>{Object.entries(STAGE).map(([id, label]) => <option key={id} value={id}>{label}</option>)}</select></label>
          <label>아래 한계<input name="min" defaultValue={old?.standardMin ?? ''} /></label>
          <label>위 한계<input name="max" defaultValue={old?.standardMax ?? ''} /></label>
          <label>단위<input name="unit" maxLength={20} defaultValue={old?.unit ?? ''} /></label>
          <label className="check"><input name="required" type="checkbox" defaultChecked={old?.required ?? true} /> 작업마다 꼭 검사</label>
          {old && <label className="check"><input name="active" type="checkbox" defaultChecked={old.active} /> 쓰는 기준</label>}
          <label>메모<input name="note" maxLength={500} defaultValue={old?.note ?? ''} /></label>
        </FormDialog>
      )}
    </>
  )
}
