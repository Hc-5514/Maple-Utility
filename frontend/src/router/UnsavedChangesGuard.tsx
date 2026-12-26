import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useRef,
  useState,
  type ReactNode,
} from 'react'
import { useBeforeUnload, useBlocker, useLocation } from 'react-router-dom'
import ThemedConfirmDialog from '../components/common/ThemedConfirmDialog'

const Context = createContext({
  dirty: false,
  setDirty: (() => {}) as (dirty: boolean) => void,
  requestLeave: (action: () => void) => action(),
})
export function useUnsavedChanges() {
  return useContext(Context)
}
export function UnsavedChangesProvider({ children }: { children: ReactNode }) {
  const [dirty, setDirtyState] = useState(false)
  const dirtyRef = useRef(false)
  const setDirty = useCallback((next: boolean) => {
    dirtyRef.current = next
    setDirtyState(next)
  }, [])
  const [action, setAction] = useState<(() => void) | null>(null)
  const bypass = useRef(false)
  const location = useLocation()
  useEffect(() => {
    bypass.current = false
  }, [location.key])
  const blocker = useBlocker(
    ({ currentLocation, nextLocation }) =>
      dirtyRef.current && !bypass.current && currentLocation.pathname !== nextLocation.pathname
  )
  useBeforeUnload(
    useCallback((event: BeforeUnloadEvent) => {
      if (dirtyRef.current) {
        event.preventDefault()
        event.returnValue = ''
      }
    }, [])
  )
  const requestLeave = useCallback((next: () => void) => {
    if (dirtyRef.current) setAction(() => next)
    else next()
  }, [])
  const cancel = useCallback(() => {
    setAction(null)
    if (blocker.state === 'blocked') blocker.reset()
  }, [blocker])
  const confirm = () => {
    bypass.current = true
    setDirty(false)
    if (action) {
      const next = action
      setAction(null)
      next()
    } else if (blocker.state === 'blocked') blocker.proceed()
  }
  return (
    <Context.Provider value={{ dirty, setDirty, requestLeave }}>
      {children}
      {(action || blocker.state === 'blocked') && (
        <ThemedConfirmDialog title="저장하지 않은 변경사항" onCancel={cancel} onConfirm={confirm}>
          저장하지 않은 변경사항이 사라집니다. 이동하시겠습니까?
        </ThemedConfirmDialog>
      )}
    </Context.Provider>
  )
}
