<script setup lang="ts">
import { onMounted } from 'vue'
import { useCatalog } from './catalog'
import { views } from './views'

const catalog = useCatalog()
onMounted(() => catalog.load())
</script>

<template>
  <a class="skip" href="#content">Skip to content</a>
  <header class="site-header">
    <div class="shell header-inner">
      <RouterLink class="brand" to="/"><span class="brand-mark" aria-hidden="true">↗</span> Market Research</RouterLink>
      <nav aria-label="Research views">
        <RouterLink v-for="view in views" :key="view.path" :to="view.path">{{ view.title }}</RouterLink>
      </nav>
    </div>
  </header>
  <main id="content" class="shell" tabindex="-1">
    <RouterView />
  </main>
  <footer class="shell">For research purposes only. This platform does not provide investment advice.</footer>
</template>
