import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { createRouter, createWebHistory } from 'vue-router'
import App from './App.vue'
import ResearchView from './ResearchView.vue'
import { views } from './views'
import './style.css'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    ...views.map(view => ({
      path: view.path,
      component: ResearchView,
      props: { title: view.title, message: view.message },
    })),
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
})

createApp(App).use(createPinia()).use(router).mount('#app')
