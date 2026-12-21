<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import Button from 'primevue/button'

const { t } = useI18n()

defineProps<{
  latest: string
  releaseUrl: string
}>()

const emit = defineEmits<{
  (e: 'close'): void
}>()
</script>

<template>
  <div
    class="flex flex-wrap items-center gap-3 rounded-lg border border-emerald-200/80 bg-emerald-50/70 px-4 py-3 backdrop-blur-sm dark:border-emerald-800/60 dark:bg-emerald-950/40"
  >
    <i class="pi pi-arrow-circle-up shrink-0 text-emerald-600 dark:text-emerald-400" />
    <span class="min-w-0 flex-1 text-sm text-slate-600 dark:text-slate-300">
      {{ t('schedule.updateNotice.message', { version: latest }) }}
    </span>
    <div class="flex shrink-0 items-center gap-1.5">
      <Button
        as="a"
        :href="releaseUrl"
        target="_blank"
        rel="noopener noreferrer"
        icon="pi pi-external-link"
        :label="t('schedule.updateNotice.goToRelease')"
        size="small"
        severity="success"
      />
      <Button
        icon="pi pi-times"
        text
        rounded
        severity="secondary"
        :aria-label="t('schedule.updateNotice.dismiss')"
        v-tooltip.bottom="t('schedule.updateNotice.dismiss')"
        @click="emit('close')"
      />
    </div>
  </div>
</template>
