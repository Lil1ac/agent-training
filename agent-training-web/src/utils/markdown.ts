import { marked } from 'marked'
import DOMPurify from 'dompurify'

marked.setOptions({
  gfm: true,
  breaks: true
})

const ALLOWED_HTML_TAGS = [
  'div', 'span', 'p', 'br', 'h1', 'h2', 'h3', 'h4',
  'ul', 'ol', 'li', 'pre', 'code', 'strong', 'em', 'a',
  'blockquote', 'hr', 'table', 'thead', 'tbody', 'tr', 'th', 'td',
  'img'
]

const ALLOWED_HTML_ATTR = ['style', 'class', 'id', 'href', 'target', 'rel', 'src', 'alt', 'title']

/**
 * Render markdown to safe HTML for output display.
 */
export function renderMarkdown(text: string): string {
  if (!text || typeof text !== 'string') return ''
  const rawHtml = marked.parse(text.trim()) as string
  return DOMPurify.sanitize(rawHtml, {
    ALLOWED_TAGS: ALLOWED_HTML_TAGS,
    ALLOWED_ATTR: ALLOWED_HTML_ATTR,
    FORBID_TAGS: ['script', 'iframe', 'object', 'embed', 'link', 'meta']
  })
}

function looksLikeHtml(text: string): boolean {
  const t = text.trim()
  if (!t) return false
  return /<([a-z][a-z0-9-]*)\b[^>]*>/i.test(t) && /<\/([a-z][a-z0-9-]*)>/i.test(t)
}

/**
 * Render result text:
 * - if it's HTML, sanitize and render as HTML;
 * - otherwise treat as markdown.
 */
export function renderResultContent(text: string): string {
  if (!text || typeof text !== 'string') return ''
  const source = text.trim()
  if (looksLikeHtml(source)) {
    return DOMPurify.sanitize(source, {
      ALLOWED_TAGS: ALLOWED_HTML_TAGS,
      ALLOWED_ATTR: ALLOWED_HTML_ATTR,
      FORBID_TAGS: ['script', 'iframe', 'object', 'embed', 'link', 'meta']
    })
  }
  return renderMarkdown(source)
}

export interface MarkdownSection {
  title: string
  content: string
}

/**
 * Split markdown by ATX headings (## / ###) only.
 * Content under a heading (including numbered lists like "1. 2. 3.") stays in that section.
 */
export function splitMarkdownByHeadings(md: string): MarkdownSection[] {
  if (!md || typeof md !== 'string') return []
  const trimmed = md.trim()
  if (!trimmed) return []

  const sections: MarkdownSection[] = []
  const lines = trimmed.split('\n')
  let currentContent: string[] = []
  let currentTitle = ''

  for (let i = 0; i < lines.length; i++) {
    const line = lines[i]
    const isAtx = /^#{2,3}\s+/.test(line)
    if (isAtx) {
      if (currentTitle) {
        sections.push({
          title: currentTitle,
          content: currentContent.join('\n').trim()
        })
      }
      currentTitle = line.replace(/^#{2,3}\s+/, '').trim()
      currentContent = []
    } else {
      if (!currentTitle && line.trim() === '') continue
      if (!currentTitle) currentTitle = '任务说明'
      currentContent.push(line)
    }
  }

  if (currentTitle) {
    sections.push({
      title: currentTitle,
      content: currentContent.join('\n').trim()
    })
  }

  if (sections.length === 0 && trimmed) {
    sections.push({ title: '任务说明', content: trimmed })
  }
  return sections
}
