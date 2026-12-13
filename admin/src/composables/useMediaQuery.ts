import { onBeforeUnmount, ref, type Ref } from 'vue'

/** 响应式媒体查询，如 useMediaQuery('(max-width: 1023px)')。 */
export function useMediaQuery(query: string): Ref<boolean> {
  const mql = window.matchMedia(query)
  const matches = ref(mql.matches)
  const update = (e: MediaQueryListEvent) => {
    matches.value = e.matches
  }
  mql.addEventListener('change', update)
  onBeforeUnmount(() => mql.removeEventListener('change', update))
  return matches
}
