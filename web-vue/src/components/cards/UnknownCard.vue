<script setup lang="ts">
import type { UiComponent } from '../../lib/genui'

defineProps<{ component: UiComponent }>()
</script>

<template>
  <section class="genui-card unknown-card">
    <span class="unknown-badge">已拦截</span>
    <h3>未知组件类型</h3>
    <p>
      组件 <code>{{ component.type }}</code> 不在前端注册表中，已安全忽略。
    </p>
  </section>
</template>
