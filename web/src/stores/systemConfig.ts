import { defineStore } from 'pinia'
import { ref } from 'vue'
import { api } from '@/ApiInstance'
import type { VersionCheckResponse } from '@/__generated/model/static'

export const useSystemConfigStore = defineStore('systemConfig', () => {
  const starNoticeDismissed = ref<boolean | null>(null)
  const versionCheck = ref<VersionCheckResponse | null>(null)

  async function fetchSystemConfig() {
    const config = await api.systemConfigController.getSystemConfig()
    starNoticeDismissed.value = config.starNoticeDismissed
    return config
  }

  async function dismissStarNotice() {
    starNoticeDismissed.value = true
    await api.systemConfigController.dismissStarNotice()
  }

  async function fetchVersionCheck() {
    try {
      versionCheck.value = await api.systemConfigController.checkVersion()
    } catch (err) {
      console.error('检查版本更新失败', err)
    }
    return versionCheck.value
  }

  async function dismissUpdateNotice() {
    const version = versionCheck.value?.latest
    if (!version) return
    if (versionCheck.value) versionCheck.value = { ...versionCheck.value, noticeDismissed: true }
    await api.systemConfigController.dismissVersionNotice({ body: { version } })
  }

  function reset() {
    starNoticeDismissed.value = null
    versionCheck.value = null
  }

  return {
    starNoticeDismissed,
    versionCheck,
    fetchSystemConfig,
    dismissStarNotice,
    fetchVersionCheck,
    dismissUpdateNotice,
    reset,
  }
})
