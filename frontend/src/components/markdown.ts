import MarkdownIt from 'markdown-it'

// Only render the parser's own markup. Never load remote images from model output.
const md = new MarkdownIt({ html: false, breaks: true })
md.renderer.rules.image = (tokens, index) => md.utils.escapeHtml(tokens[index].content)
md.validateLink = (url) => /^https?:\/\//i.test(url)
md.renderer.rules.link_open = (tokens, index, options, _env, renderer) => {
  tokens[index].attrSet('target', '_blank')
  tokens[index].attrSet('rel', 'noopener noreferrer')
  return renderer.renderToken(tokens, index, options)
}
md.renderer.rules.table_open = () => '<div class="table-scroll"><table>'
md.renderer.rules.table_close = () => '</table></div>'

export function renderReply(source: string) {
  return md.render(source)
}
