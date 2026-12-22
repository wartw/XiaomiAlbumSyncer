<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import Button from 'primevue/button'
import { api } from '@/ApiInstance'
import type { CrontabRunSummary } from '@/__generated/model/static'
import type { CrontabHistoryLogDto } from '@/__generated/model/dto'

type RunLog = CrontabHistoryLogDto['CrontabController/CRONTAB_HISTORY_LOG_FETCHER']

const { t } = useI18n()

const runs = ref<CrontabRunSummary[]>([])
const selectedId = ref<number | null>(null)
const logs = ref<RunLog[]>([])
const loadingRuns = ref(false)
const loadingLogs = ref(false)

const selectedRun = computed(() => runs.value.find((r) => r.historyId === selectedId.value) ?? null)

let pollTimer: ReturnType<typeof setInterval> | null = null

function fmt(ts?: string) {
  if (!ts) return '—'
  const d = new Date(ts)
  return Number.isNaN(d.getTime()) ? ts : d.toLocaleString()
}

async function fetchRuns() {
  loadingRuns.value = true
  try {
    const page = await api.crontabController.listRunSummaries({ pageIndex: 0, pageSize: 50 })
    runs.value = [...page.rows]
    if (selectedId.value === null && runs.value.length > 0) {
      selectedId.value = runs.value[0].historyId
    }
  } catch (err) {
    console.error('获取执行记录失败', err)
  } finally {
    loadingRuns.value = false
  }
}

async function fetchLogs(historyId: number, incremental: boolean) {
  const afterId = incremental && logs.value.length > 0 ? logs.value[logs.value.length - 1].id : 0
  try {
    const rows = await api.crontabController.listRunLogs({ id: historyId, afterId, limit: 1000 })
    // 请求期间可能已切换到其他执行记录
    if (selectedId.value !== historyId) return
    if (incremental) {
      if (rows.length > 0) logs.value = [...logs.value, ...rows]
    } else {
      logs.value = [...rows]
    }
  } catch (err) {
    console.error('获取任务日志失败', err)
  }
}

async function selectRun(historyId: number) {
  selectedId.value = historyId
}

function stopPoll() {
  if (pollTimer) {
    clearInterval(pollTimer)
    pollTimer = null
  }
}

// 选中某次执行：全量拉一次日志；若仍在运行则开启增量轮询
watch(
  selectedId,
  async (id) => {
    stopPoll()
    logs.value = []
    if (id === null) return
    loadingLogs.value = true
    await fetchLogs(id, false)
    loadingLogs.value = false
    if (selectedRun.value?.running) {
      pollTimer = setInterval(async () => {
        await fetchLogs(id, true)
        // 刷新该次执行的状态，运行结束则停止轮询
        await fetchRuns()
        if (selectedId.value === id && !selectedRun.value?.running) {
          stopPoll()
          await fetchLogs(id, true)
        }
      }, 2500)
    }
  },
  { immediate: false },
)

async function refresh() {
  await fetchRuns()
  if (selectedId.value !== null) await fetchLogs(selectedId.value, false)
}

onMounted(fetchRuns)
onUnmounted(stopPoll)

function levelClass(level: string) {
  switch (level) {
    case 'ERROR':
      return 'text-red-600 dark:text-red-400'
    case 'WARN':
      return 'text-amber-600 dark:text-amber-400'
    default:
      return 'text-slate-500 dark:text-slate-400'
  }
}
</script>

<template>
  <div class="mx-auto max-w-5xl px-4 py-6 sm:px-6">
    <div class="flex items-start justify-between gap-3">
      <div class="min-w-0">
        <h1 class="truncate text-xl font-semibold tracking-tight text-slate-800 dark:text-slate-100">
          {{ t('taskLogs.title') }}
        </h1>
        <p class="mt-1 text-sm text-slate-500 dark:text-slate-400">{{ t('taskLogs.subtitle') }}</p>
      </div>
      <Button
        icon="pi pi-refresh"
        :label="t('taskLogs.refresh')"
        size="small"
        severity="secondary"
        outlined
        :loading="loadingRuns"
        @click="refresh"
      />
    </div>

    <div class="mt-5 grid grid-cols-1 gap-4 md:grid-cols-[18rem_1fr]">
      <!-- 执行记录列表 -->
      <div class="min-w-0">
        <div class="mb-2 text-xs font-medium tracking-wide text-slate-400 uppercase">
          {{ t('taskLogs.runList') }}
        </div>
        <div
          v-if="runs.length === 0"
          class="rounded-lg border border-slate-200/70 px-3 py-6 text-center text-sm text-slate-400 dark:border-slate-800/70"
        >
          {{ t('taskLogs.empty') }}
        </div>
        <ul v-else class="flex flex-col gap-1.5">
          <li v-for="run in runs" :key="run.historyId">
            <button
              type="button"
              class="w-full rounded-lg border px-3 py-2 text-left transition-colors"
              :class="
                run.historyId === selectedId
                  ? 'border-slate-300 bg-slate-100/80 dark:border-slate-700 dark:bg-slate-800/60'
                  : 'border-slate-200/70 hover:bg-slate-50 dark:border-slate-800/70 dark:hover:bg-slate-800/40'
              "
              @click="selectRun(run.historyId)"
            >
              <div class="flex items-center justify-between gap-2">
                <span class="truncate text-sm font-medium text-slate-700 dark:text-slate-200">
                  {{ run.crontabName }}
                </span>
                <span
                  class="shrink-0 rounded-full px-2 py-0.5 text-[11px] font-medium"
                  :class="
                    run.running
                      ? 'bg-sky-100 text-sky-700 dark:bg-sky-900/40 dark:text-sky-300'
                      : run.hasError
                        ? 'bg-red-100 text-red-700 dark:bg-red-900/40 dark:text-red-300'
                        : 'bg-emerald-100 text-emerald-700 dark:bg-emerald-900/40 dark:text-emerald-300'
                  "
                >
                  {{
                    run.running
                      ? t('taskLogs.statusRunning')
                      : run.hasError
                        ? t('taskLogs.statusError')
                        : t('taskLogs.statusDone')
                  }}
                </span>
              </div>
              <div class="mt-1 text-[11px] text-slate-400">
                {{ fmt(run.startTime) }} · {{ run.detailsCount }} {{ t('taskLogs.assets') }}
              </div>
            </button>
          </li>
        </ul>
      </div>

      <!-- 日志详情 -->
      <div class="min-w-0">
        <div
          v-if="selectedRun"
          class="mb-2 flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-slate-400"
        >
          <span>{{ t('taskLogs.startedAt') }}: {{ fmt(selectedRun.startTime) }}</span>
          <span>{{ t('taskLogs.endedAt') }}: {{ fmt(selectedRun.endTime ?? undefined) }}</span>
          <span v-if="selectedRun.running" class="text-sky-500">
            <i class="pi pi-spin pi-spinner text-[11px]" /> {{ t('taskLogs.live') }}
          </span>
        </div>
        <div
          class="h-[60vh] overflow-auto rounded-lg border border-slate-200/70 bg-slate-50/60 p-3 font-mono text-[12px] leading-relaxed dark:border-slate-800/70 dark:bg-slate-900/50"
        >
          <div v-if="selectedId === null" class="py-8 text-center text-slate-400">
            {{ t('taskLogs.selectRun') }}
          </div>
          <div
            v-else-if="!loadingLogs && logs.length === 0"
            class="py-8 text-center text-slate-400"
          >
            {{ t('taskLogs.logEmpty') }}
          </div>
          <div v-for="entry in logs" :key="entry.id" class="flex gap-2">
            <span class="shrink-0 text-slate-400">{{ fmt(entry.createdAt) }}</span>
            <span class="shrink-0 font-semibold" :class="levelClass(entry.level)">
              {{ entry.level }}
            </span>
            <span class="break-all text-slate-700 dark:text-slate-200">{{ entry.message }}</span>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>
