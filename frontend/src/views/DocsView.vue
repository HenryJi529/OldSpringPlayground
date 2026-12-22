<template>
  <div class="docs-layout">
    <header class="docs-header">
      <div class="docs-title">
        <a-button type="text" size="small" aria-label="返回 AI 问数" title="返回 AI 问数" @click="onBack">
          <ArrowLeftOutlined />
        </a-button>
        <span class="docs-brand">数据资料</span>
        <span class="docs-subtitle">Bank 示例数据集</span>
      </div>
      <div class="docs-actions">
        <a-button size="small" :href="activeDocument.url" target="_blank" rel="noopener">
          <ExportOutlined /> 新窗口打开
        </a-button>
        <a-button size="small" type="primary" :href="activeDocument.url" :download="activeDocument.filename">
          <DownloadOutlined /> 下载
        </a-button>
      </div>
    </header>

    <div class="docs-toolbar">
      <a-radio-group v-model:value="activeKey" button-style="solid" size="small">
        <a-radio-button v-for="document in documents" :key="document.key" :value="document.key">
          {{ document.title }}
        </a-radio-button>
      </a-radio-group>
      <span class="docs-description">{{ activeDocument.description }}</span>
    </div>

    <main class="docs-content">
      <template v-if="activeDocument.format === 'markdown'">
        <div v-if="loading" class="docs-status" role="status" aria-live="polite">
          <a-spin /> 正在加载文档…
        </div>
        <a-result v-else-if="error" status="error" :title="error">
          <template #extra>
            <a-button type="primary" @click="loadMarkdown">重试</a-button>
          </template>
        </a-result>
        <article v-else class="markdown-document" v-html="markdownHtml" />
      </template>
      <iframe
        v-else
        class="er-preview"
        :src="activeDocument.url"
        :title="activeDocument.title"
        sandbox="allow-scripts allow-popups"
      />
    </main>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowLeftOutlined, DownloadOutlined, ExportOutlined } from '@ant-design/icons-vue'
import DOMPurify from 'dompurify'
import { renderMarkdown } from '../utils/markdown'

type DocumentKey = 'questions' | 'er'

interface DocumentItem {
  key: DocumentKey
  title: string
  description: string
  filename: string
  format: 'markdown' | 'html'
  url: string
}

const documents: DocumentItem[] = [
  {
    key: 'questions',
    title: '问数示例',
    description: '13 道自然语言问数题、推荐 SQL 与实际查询结果',
    filename: 'bank-nl2sql-ten-questions.md',
    format: 'markdown',
    url: '/docs/bank-nl2sql-ten-questions.md',
  },
  {
    key: 'er',
    title: '数据库 ER 图',
    description: '33 张表、40 条外键关系及完整数据字典',
    filename: 'bank-er-diagram.html',
    format: 'html',
    url: '/docs/bank-er-diagram.html',
  },
]

const router = useRouter()
const activeKey = ref<DocumentKey>('questions')
const activeDocument = computed(() => documents.find((document) => document.key === activeKey.value)!)
const markdownHtml = ref('')
const loading = ref(false)
const error = ref('')
let requestSeq = 0

async function loadMarkdown() {
  if (activeDocument.value.format !== 'markdown') return

  const seq = ++requestSeq
  loading.value = true
  error.value = ''
  try {
    const response = await fetch(activeDocument.value.url)
    if (!response.ok) throw new Error(`HTTP ${response.status}`)
    const markdown = await response.text()
    if (seq !== requestSeq) return
    markdownHtml.value = DOMPurify.sanitize(renderMarkdown(markdown))
  } catch {
    if (seq === requestSeq) error.value = '文档加载失败，请重试或下载后查看'
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

watch(activeDocument, loadMarkdown, { immediate: true })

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
  min-height: 58px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 10px 24px;
  background: #fff;
  border-bottom: 1px solid #e8edf2;
}

.docs-title,
.docs-actions,
.docs-toolbar {
  display: flex;
  align-items: center;
}

.docs-title { gap: 8px; min-width: 0; }
.docs-brand { font-size: 18px; font-weight: 600; color: #1d2836; }
.docs-subtitle { font-size: 13px; color: #86909c; }
.docs-actions { gap: 8px; flex-shrink: 0; }

.docs-toolbar {
  gap: 16px;
  padding: 12px 24px;
  background: #fff;
  border-bottom: 1px solid #e8edf2;
}

.docs-description { color: #6b7785; font-size: 13px; }

.docs-content {
  flex: 1;
  min-height: 0;
  overflow: auto;
}

.markdown-document {
  max-width: 960px;
  margin: 24px auto;
  padding: 32px 40px;
  background: #fff;
  border: 1px solid #e8edf2;
  border-radius: 12px;
  color: #273444;
  font-size: 15px;
  line-height: 1.75;
  overflow-wrap: break-word;
}

.docs-status {
  min-height: 240px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  color: #6b7785;
}

.er-preview {
  display: block;
  width: 100%;
  height: 100%;
  border: 0;
  background: #fff;
}

.markdown-document :deep(h1),
.markdown-document :deep(h2),
.markdown-document :deep(h3) {
  line-height: 1.4;
  color: #1d2836;
}

.markdown-document :deep(h1) { margin: 0 0 24px; font-size: 28px; }
.markdown-document :deep(h2) { margin: 36px 0 14px; font-size: 21px; border-bottom: 1px solid #edf0f3; padding-bottom: 10px; }
.markdown-document :deep(h3) { margin: 24px 0 10px; font-size: 17px; }
.markdown-document :deep(p) { margin: 10px 0; }
.markdown-document :deep(a) { color: #1677ff; }
.markdown-document :deep(pre) {
  padding: 14px 16px;
  border-radius: 8px;
  overflow-x: auto;
  background: #f6f8fa;
  border: 1px solid #e8edf2;
}
.markdown-document :deep(code) {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 13px;
}
.markdown-document :deep(:not(pre) > code) {
  padding: 2px 6px;
  border-radius: 4px;
  background: #f2f3f5;
  color: #c7254e;
}
.markdown-document :deep(table) {
  display: block;
  max-width: 100%;
  margin: 14px 0;
  overflow-x: auto;
  border-collapse: collapse;
  font-size: 14px;
}
.markdown-document :deep(th),
.markdown-document :deep(td) {
  padding: 7px 12px;
  border: 1px solid #e1e6eb;
  white-space: nowrap;
}
.markdown-document :deep(th) { background: #f7f9fb; font-weight: 600; }

@media (max-width: 720px) {
  .docs-header { padding: 10px 16px; }
  .docs-subtitle { display: none; }
  .docs-toolbar { align-items: flex-start; flex-direction: column; gap: 8px; padding: 12px 16px; }
  .markdown-document { margin: 12px; padding: 22px 18px; border-radius: 8px; }
  .markdown-document :deep(h1) { font-size: 23px; }
}

@media (max-width: 480px) {
  .docs-actions :deep(.ant-btn span:not(.anticon)) { display: none; }
}
</style>
