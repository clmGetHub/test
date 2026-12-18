<script setup lang="ts">
import { RouterLink } from 'vue-router'
</script>

<template>
  <section class="not-found">
    <h1>404</h1>
    <p>你访问的页面不存在。</p>
    <RouterLink class="btn btn-primary" to="/">返回首页</RouterLink>
  </section>
</template>

<style scoped>
.not-found {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  padding: 96px 0;
  text-align: center;
}

.not-found h1 {
  font-size: 64px;
  color: var(--color-text-secondary);
}

.not-found p {
  color: var(--color-text-secondary);
}

.not-found .btn {
  margin-top: 8px;
}
</style>
