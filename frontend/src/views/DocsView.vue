<template>
  <div class="docs-layout">
    <header class="docs-header">
      <div class="docs-title">
        <a-button type="text" size="small" aria-label="返回智能问数" title="返回智能问数" @click="onBack">
          <ArrowLeftOutlined />
        </a-button>
        <span class="docs-brand">数据资料</span>
        <span class="docs-subtitle">Bank 示例数据集</span>
      </div>

      <nav class="docs-navigation" aria-label="资料切换与下载">
        <a-radio-group :value="activeDocument.key" button-style="solid" size="small" @change="onDocumentChange">
          <a-radio-button v-for="document in documents" :key="document.key" :value="document.key">
            {{ document.title }}
          </a-radio-button>
        </a-radio-group>
        <a-button size="small" type="primary" :href="activeDocument.url" :download="activeDocument.filename">
          <DownloadOutlined /> 下载
        </a-button>
      </nav>
    </header>

    <main class="docs-content">
      <router-view />
    </main>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeftOutlined, DownloadOutlined } from '@ant-design/icons-vue'

type DocumentKey = 'questions' | 'er'

interface DocumentItem {
  key: DocumentKey
  title: string
  filename: string
  url: string
  routeName: 'docs-questions' | 'docs-er'
}

const documents: DocumentItem[] = [
  {
    key: 'questions',
    title: '问数示例',
    filename: 'bank-nl2sql-ten-questions.md',
    url: '/docs/bank-nl2sql-ten-questions.md',
    routeName: 'docs-questions',
  },
  {
    key: 'er',
    title: '数据库 ER 图',
    filename: 'bank-er-diagram.html',
    url: '/docs/bank-er-diagram.html',
    routeName: 'docs-er',
  },
]

const route = useRoute()
const router = useRouter()
const activeDocument = computed(() =>
  documents.find((document) => document.routeName === route.name) ?? documents[0],
)

function onDocumentChange(event: { target: { value: DocumentKey } }) {
  const document = documents.find((item) => item.key === event.target.value)
  if (document) router.push({ name: document.routeName })
}

function onBack() {
  router.push({ name: 'chat' })
}
</script>

<style scoped>
.docs-layout {
  height: 100vh;
  display: flex;
  flex-direction: column;
  background: #f5f7fa;
}

.docs-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px 20px;
  padding: 12px 24px;
  background: #fff;
  border-bottom: 1px solid #e8edf2;
}

.docs-title,
.docs-navigation {
  display: flex;
  align-items: center;
}

.docs-title { gap: 8px; min-width: 0; }
.docs-brand { font-size: 18px; font-weight: 600; color: #1d2836; }
.docs-subtitle { font-size: 13px; color: #86909c; }
.docs-navigation { gap: 12px; }

.docs-content {
  flex: 1;
  min-height: 0;
  overflow: hidden;
}

@media (max-width: 720px) {
  .docs-header { padding: 10px 16px; }
  .docs-subtitle { display: none; }
}

@media (max-width: 520px) {
  .docs-navigation {
    width: 100%;
    justify-content: space-between;
    padding-left: 32px;
  }
}
</style>
