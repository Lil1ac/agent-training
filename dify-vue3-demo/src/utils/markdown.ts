import { marked } from 'marked'
import DOMPurify from 'dompurify'

marked.setOptions({
  gfm: true,
  breaks: true
})

/**
 * Render markdown to safe HTML for output display.
 */
export function renderMarkdown(text: string): string {
  if (!text || typeof text !== 'string') return ''
  const rawHtml = marked.parse(text.trim()) as string
  return DOMPurify.sanitize(rawHtml, { ALLOWED_TAGS: ['p', 'br', 'h1', 'h2', 'h3', 'h4', 'ul', 'ol', 'li', 'pre', 'code', 'strong', 'em', 'a', 'blockquote', 'hr'] })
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
