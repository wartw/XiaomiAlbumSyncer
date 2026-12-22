<script setup lang="ts">
import { onMounted, ref } from 'vue'
import Button from 'primevue/button'
import InputText from 'primevue/inputtext'
import Message from 'primevue/message'
import Select from 'primevue/select'
import { useToast } from 'primevue/usetoast'
import { useI18n } from 'vue-i18n'
import SettingSection from '@/components/settings/SettingSection.vue'
import { api } from '@/ApiInstance'
import type { BackupConfig, BackupTarget } from '@/__generated/model/static'
import type { BackupHistoryDto } from '@/__generated/model/dto'
import {
  AWS_REGIONS,
  buildR2Endpoint,
  detectProvider,
  isR2AccountId,
  parseR2Endpoint,
  type BackupProvider,
  type R2Jurisdiction,
} from '@/utils/backupProvider'

type History = BackupHistoryDto['BackupController/BACKUP_HISTORY_FETCHER']
// 可变表单类型（生成的 BackupTarget 字段为 readonly，v-model 需要可写）
type EditableTarget = { -readonly [K in keyof BackupTarget]-?: NonNullable<BackupTarget[K]> }
type FormTarget = EditableTarget & {
  provider: BackupProvider
  accountId: string
  jurisdiction: R2Jurisdiction
}

const PROVIDER_NAMES: Record<BackupProvider, string> = {
  aws: 'AWS S3',
  r2: 'Cloudflare R2',
  custom: 'S3',
}

const toast = useToast()
const { t } = useI18n()

const loading = ref(false)
const saving = ref(false)
const runningBackup = ref(false)

const enabled = ref(false)
const cron = ref('')
const timeZone = ref('')
const includeDatabase = ref(true)
const includeMedia = ref(false)
const mediaRoot = ref('./download')
const keepLast = ref(7)
const targets = ref<FormTarget[]>([])
const history = ref<History[]>([])

function uniqueName(base: string) {
  const used = new Set(targets.value.map((x) => x.name.trim()))
  let name = base
  for (let i = 2; used.has(name); i++) name = `${base} ${i}`
  return name
}

function toFormTarget(target: BackupTarget): FormTarget {
  const endpoint = target.endpoint ?? ''
  const provider = detectProvider(endpoint, target.region)
  const r2 = provider === 'r2' ? parseR2Endpoint(endpoint) : null
  return {
    ...target,
    endpoint,
    provider,
    accountId: r2?.accountId ?? '',
    jurisdiction: r2?.jurisdiction ?? 'default',
  }
}

function toBackupTarget(form: FormTarget): BackupTarget {
  const { provider, accountId, jurisdiction, ...target } = form
  if (provider === 'r2') {
    return { ...target, region: 'auto', endpoint: buildR2Endpoint(accountId, jurisdiction) }
  }
  if (provider === 'aws') return { ...target, region: target.region.trim(), endpoint: '' }
  return target
}

// 允许直接粘贴 Cloudflare 控制台显示的完整 S3 API 地址
function normalizeAccountId(target: FormTarget) {
  const parsed = parseR2Endpoint(target.accountId)
  if (parsed) {
    target.accountId = parsed.accountId
    target.jurisdiction = parsed.jurisdiction
  }
}

async function load() {
  loading.value = true
  try {
    const cfg = await api.backupController.getConfig()
    enabled.value = cfg.enabled
    cron.value = cfg.cron ?? ''
    timeZone.value = cfg.timeZone ?? ''
    includeDatabase.value = cfg.includeDatabase
    includeMedia.value = cfg.includeMedia
    mediaRoot.value = cfg.mediaRoot
    keepLast.value = cfg.keepLast
    targets.value = cfg.targets.map(toFormTarget)
    await loadHistory()
  } catch {
    toast.add({ severity: 'error', summary: t('backup.toast.loadFailed'), life: 3000 })
  } finally {
    loading.value = false
  }
}

async function loadHistory() {
  try {
    history.value = [...(await api.backupController.history({ limit: 30 }))]
  } catch {
    /* ignore */
  }
}

function addTarget(provider: BackupProvider) {
  targets.value = [
    ...targets.value,
    {
      name: uniqueName(PROVIDER_NAMES[provider]),
      endpoint: '',
      region: provider === 'aws' ? '' : 'auto',
      bucket: '',
      accessKeyId: '',
      secretAccessKey: '',
      prefix: 'xiaomi-album-syncer',
      enabled: true,
      provider,
      accountId: '',
      jurisdiction: 'default',
    },
  ]
}
function removeTarget(index: number) {
  targets.value = targets.value.filter((_, i) => i !== index)
}

async function save() {
  targets.value.forEach(normalizeAccountId)
  const invalid = targets.value.find((x) => x.provider === 'r2' && !isR2AccountId(x.accountId))
  if (invalid) {
    toast.add({
      severity: 'error',
      summary: t('backup.toast.saveFailed'),
      detail: t('backup.toast.invalidAccountId', { name: invalid.name }),
      life: 8000,
    })
    return
  }
  saving.value = true
  try {
    const config: BackupConfig = {
      enabled: enabled.value,
      cron: cron.value.trim() || undefined,
      timeZone: timeZone.value.trim() || undefined,
      includeDatabase: includeDatabase.value,
      includeMedia: includeMedia.value,
      mediaRoot: mediaRoot.value.trim() || './download',
      keepLast: Number(keepLast.value) || 0,
      targets: targets.value.map(toBackupTarget),
    }
    await api.backupController.updateConfig({ body: config })
    toast.add({ severity: 'success', summary: t('backup.toast.saved'), life: 2500 })
    await load()
  } catch (err) {
    toast.add({
      severity: 'error',
      summary: t('backup.toast.saveFailed'),
      detail: (err as Error)?.message,
      life: 8000,
    })
  } finally {
    saving.value = false
  }
}

async function runNow() {
  runningBackup.value = true
  try {
    await api.backupController.run()
    toast.add({ severity: 'success', summary: t('backup.toast.started'), life: 2500 })
    setTimeout(loadHistory, 1500)
  } catch (err) {
    toast.add({
      severity: 'error',
      summary: t('backup.toast.startFailed'),
      detail: (err as Error)?.message,
      life: 8000,
    })
  } finally {
    runningBackup.value = false
  }
}

function fmt(ts?: string) {
  if (!ts) return '—'
  const d = new Date(ts)
  return Number.isNaN(d.getTime()) ? ts : d.toLocaleString()
}

onMounted(load)
</script>

<template>
  <SettingSection :title="t('backup.title')" :description="t('backup.description')">
    <template #actions>
      <Button
        icon="pi pi-cloud-upload"
        :label="t('backup.runNow')"
        size="small"
        :loading="runningBackup"
        :disabled="targets.length === 0"
        @click="runNow"
      />
    </template>

    <div class="flex flex-col gap-5">
      <!-- 常规选项 -->
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <label class="flex items-center gap-2 text-sm text-slate-700 dark:text-slate-200">
          <input v-model="enabled" type="checkbox" class="size-4" />
          {{ t('backup.enableScheduled') }}
        </label>
        <label class="flex items-center gap-2 text-sm text-slate-700 dark:text-slate-200">
          <input v-model="includeDatabase" type="checkbox" class="size-4" />
          {{ t('backup.includeDatabase') }}
        </label>
        <label class="flex items-center gap-2 text-sm text-slate-700 dark:text-slate-200">
          <input v-model="includeMedia" type="checkbox" class="size-4" />
          {{ t('backup.includeMedia') }}
        </label>
      </div>

      <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <div>
          <label class="mb-1 block text-xs text-slate-500">{{ t('backup.cron') }}</label>
          <InputText v-model="cron" class="w-full" placeholder="0 0 3 * * ?" />
        </div>
        <div>
          <label class="mb-1 block text-xs text-slate-500">{{ t('backup.timeZone') }}</label>
          <InputText v-model="timeZone" class="w-full" placeholder="Asia/Shanghai" />
        </div>
        <div>
          <label class="mb-1 block text-xs text-slate-500">{{ t('backup.mediaRoot') }}</label>
          <InputText v-model="mediaRoot" class="w-full" placeholder="./download" />
        </div>
        <div>
          <label class="mb-1 block text-xs text-slate-500">{{ t('backup.keepLast') }}</label>
          <input
            v-model.number="keepLast"
            type="number"
            min="0"
            class="w-full rounded-md border border-slate-300 px-3 py-2 text-sm dark:border-slate-700 dark:bg-slate-900"
          />
        </div>
      </div>

      <!-- 目标列表 -->
      <div class="flex flex-col gap-3">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <h3 class="text-sm font-medium text-slate-700 dark:text-slate-200">
            {{ t('backup.targets') }}
          </h3>
          <div class="flex flex-wrap gap-2">
            <Button
              icon="pi pi-plus"
              label="AWS S3"
              size="small"
              severity="secondary"
              outlined
              @click="addTarget('aws')"
            />
            <Button
              icon="pi pi-plus"
              label="Cloudflare R2"
              size="small"
              severity="secondary"
              outlined
              @click="addTarget('r2')"
            />
            <Button
              icon="pi pi-plus"
              :label="t('backup.addCustom')"
              size="small"
              severity="secondary"
              outlined
              @click="addTarget('custom')"
            />
          </div>
        </div>

        <Message v-if="targets.length === 0" severity="secondary" :closable="false">
          {{ t('backup.noTargets') }}
        </Message>

        <div
          v-for="(target, index) in targets"
          :key="index"
          class="rounded-lg border border-slate-200/80 p-3 dark:border-slate-800/80"
        >
          <div class="mb-2 flex items-center justify-between">
            <label class="flex items-center gap-2 text-sm text-slate-700 dark:text-slate-200">
              <input v-model="target.enabled" type="checkbox" class="size-4" />
              {{ t('backup.targetEnabled') }}
              <span class="text-xs text-slate-500">
                {{ target.provider === 'custom' ? t('backup.addCustom') : PROVIDER_NAMES[target.provider] }}
              </span>
            </label>
            <Button
              icon="pi pi-trash"
              size="small"
              severity="danger"
              text
              @click="removeTarget(index)"
            />
          </div>
          <div class="grid grid-cols-1 gap-2 sm:grid-cols-2">
            <InputText v-model="target.name" class="w-full" :placeholder="t('backup.field.name')" />
            <InputText v-model="target.bucket" class="w-full" :placeholder="t('backup.field.bucket')" />
            <Select
              v-if="target.provider === 'aws'"
              v-model="target.region"
              :options="AWS_REGIONS"
              option-label="label"
              option-value="value"
              editable
              class="w-full sm:col-span-2"
              :placeholder="t('backup.field.awsRegion')"
            />
            <template v-else-if="target.provider === 'r2'">
              <InputText
                v-model="target.accountId"
                class="w-full"
                :placeholder="t('backup.field.accountId')"
                @blur="normalizeAccountId(target)"
              />
              <Select
                v-model="target.jurisdiction"
                :options="[
                  { value: 'default', label: t('backup.jurisdiction.default') },
                  { value: 'eu', label: t('backup.jurisdiction.eu') },
                  { value: 'fedramp', label: 'FedRAMP' },
                ]"
                option-label="label"
                option-value="value"
                class="w-full"
              />
            </template>
            <template v-else>
              <InputText v-model="target.endpoint" class="w-full" :placeholder="t('backup.field.endpoint')" />
              <InputText v-model="target.region" class="w-full" :placeholder="t('backup.field.region')" />
            </template>
            <InputText v-model="target.accessKeyId" class="w-full" :placeholder="t('backup.field.accessKeyId')" />
            <InputText
              v-model="target.secretAccessKey"
              type="password"
              class="w-full"
              :placeholder="t('backup.field.secretAccessKey')"
            />
            <InputText v-model="target.prefix" class="w-full sm:col-span-2" :placeholder="t('backup.field.prefix')" />
          </div>
        </div>
      </div>

      <div class="flex justify-end">
        <Button :label="t('common.action.save')" :loading="saving" @click="save" />
      </div>

      <!-- 备份历史 -->
      <div v-if="history.length > 0" class="flex flex-col gap-2">
        <h3 class="text-sm font-medium text-slate-700 dark:text-slate-200">
          {{ t('backup.history') }}
        </h3>
        <div class="overflow-x-auto rounded-lg border border-slate-200/80 dark:border-slate-800/80">
          <table class="w-full text-left text-[13px]">
            <thead class="text-slate-400">
              <tr>
                <th class="px-3 py-2 font-medium">{{ t('backup.col.target') }}</th>
                <th class="px-3 py-2 font-medium">{{ t('backup.col.status') }}</th>
                <th class="px-3 py-2 font-medium">{{ t('backup.col.files') }}</th>
                <th class="px-3 py-2 font-medium">{{ t('backup.col.startedAt') }}</th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="row in history"
                :key="row.id"
                class="border-t border-slate-100 dark:border-slate-800/60"
              >
                <td class="px-3 py-2">{{ row.target }}</td>
                <td class="px-3 py-2">
                  <span
                    :class="
                      row.status === 'SUCCESS'
                        ? 'text-emerald-600 dark:text-emerald-400'
                        : row.status === 'FAILED'
                          ? 'text-red-600 dark:text-red-400'
                          : 'text-sky-600 dark:text-sky-400'
                    "
                  >
                    {{ row.status }}
                  </span>
                  <span v-if="row.status === 'FAILED'" class="ml-1 text-slate-400">{{ row.message }}</span>
                </td>
                <td class="px-3 py-2">{{ row.filesUploaded }}</td>
                <td class="px-3 py-2 text-slate-500">{{ fmt(row.startedAt) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </div>
  </SettingSection>
</template>
