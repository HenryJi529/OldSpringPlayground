<template>
  <div class="questions-layout">
    <div v-if="loading" class="questions-status" role="status" aria-live="polite">
      <a-spin /> 正在加载文档…
    </div>
    <a-result v-else-if="error" status="error" :title="error">
      <template #extra>
        <a-button type="primary" @click="loadMarkdown">重试</a-button>
      </template>
    </a-result>
    <article v-else class="markdown-document" v-html="markdownHtml" />
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import DOMPurify from 'dompurify'
import { renderMarkdown } from '../utils/markdown'

const DOCUMENT_URL = '/docs/bank-nl2sql-ten-questions.md'
const markdownHtml = ref('')
const loading = ref(false)
const error = ref('')

async function loadMarkdown() {
  loading.value = true
  error.value = ''
  try {
    const response = await fetch(DOCUMENT_URL)
    if (!response.ok) throw new Error(`HTTP ${response.status}`)
    const markdown = await response.text()
    markdownHtml.value = DOMPurify.sanitize(renderMarkdown(markdown))
  } catch {
    error.value = '文档加载失败，请重试或下载后查看'
  } finally {
    loading.value = false
  }
}

onMounted(loadMarkdown)
</script>

<style scoped>
.questions-layout {
  height: 100%;
  overflow-y: auto;
}

.questions-status {
  min-height: 240px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  color: #6b7785;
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
  .markdown-document { margin: 12px; padding: 22px 18px; border-radius: 8px; }
  .markdown-document :deep(h1) { font-size: 23px; }
}
</style>
