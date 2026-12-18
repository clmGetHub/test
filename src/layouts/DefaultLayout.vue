<script setup lang="ts">
import { RouterView } from 'vue-router'
</script>

<template>
  <main class="main">
    <div class="container">
      <RouterView />
    </div>
  </main>
</template>

<style scoped>
.main {
  flex: 1;
  padding: 32px 0;
}

@media (max-width: 480px) {
  .main {
    padding: 20px 0;
  }
}
</style>
