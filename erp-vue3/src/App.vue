<script setup lang="ts">
import { computed } from 'vue'
import { MotionConfig } from 'motion-v'
import {
  NConfigProvider,
  NDialogProvider,
  NMessageProvider,
  darkTheme,
  dateZhCN,
  zhCN,
} from 'naive-ui'
import { useLayoutStore } from '@/stores/layout'
import { auraDarkOverrides, auraLightOverrides } from '@/theme/auraLight'

const layoutStore = useLayoutStore()
const isDark = computed(() => layoutStore.theme === 'dark')
</script>

<template>
  <MotionConfig reduced-motion="user">
    <n-config-provider
      :theme="isDark ? darkTheme : null"
      :theme-overrides="isDark ? auraDarkOverrides : auraLightOverrides"
      :locale="zhCN"
      :date-locale="dateZhCN"
    >
      <n-message-provider>
        <n-dialog-provider>
          <RouterView />
        </n-dialog-provider>
      </n-message-provider>
    </n-config-provider>
  </MotionConfig>
</template>
