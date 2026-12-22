import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import LoginView from '../views/LoginView.vue'
import ChatView from '../views/ChatView.vue'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', name: 'root', redirect: { name: 'chat' } },
    { path: '/login', name: 'login', component: LoginView },
    { path: '/chat', name: 'chat', component: ChatView, meta: { requiresAuth: true } },
    // G6 体积较大，按需加载，避免拖慢聊天页首屏。
    { path: '/graph', name: 'graph', component: () => import('../views/GraphView.vue'), meta: { requiresAuth: true } },
    {
      path: '/docs',
      name: 'docs',
      component: () => import('../views/DocsView.vue'),
      meta: { requiresAuth: true },
      redirect: { name: 'docs-er' },
      children: [
        { path: 'questions', name: 'docs-questions', component: () => import('../views/DocsQuestionsView.vue') },
        { path: 'er', name: 'docs-er', component: () => import('../views/DocsErView.vue') },
      ],
    },
  ],
})

router.beforeEach((to) => {
  const auth = useAuthStore()
  if (to.meta.requiresAuth && !auth.token) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  if (to.name === 'login' && auth.token) return { name: 'chat' }
})

export default router
