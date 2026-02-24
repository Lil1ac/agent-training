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
