/**
 * Markdown / LaTeX 渲染前预处理工具。
 *
 * <p>解决两类教研与 AI 命题场景中的常见边角渲染瑕疵，同时严格保护代码块与普通正文不被误伤：
 * 1. 修复 CommonMark 规范在中文/全角标点紧邻 `**...**`（如 `但在**“关键环节”**这一步`）时无法识别加粗定界符的问题；
 * 2. 在 `$...$` / `$$...$$` 数学公式内部，兜底修复上游工具 JSON 漏转义导致的控制字符（`\f`/`\t`/`\r`/`\b`）与裸 LaTeX 命令（如 `mathrm{Ca^{2+}}`）。
 */

const CJK_OR_FULLWIDTH_PUNCT_EDGE = /^[“”‘’「」『』（）()《》〈〉【】[\]、，。；：！？—…·]|[“”‘’「」『』（）()《》〈〉【】[\]、，。；：！？—…·]$/

const BARE_LATEX_COMMAND_REGEX =
  /(?<![\\a-zA-Z])(mathrm|mathbf|mathit|mathsf|mathtt|mathbb|mathcal|operatorname|textbf|textit|text|ce|frac|dfrac|tfrac|sqrt|times|cdot|div|pm|mp|rightarrow|leftarrow|leftrightarrow|Rightarrow|Leftarrow|Leftrightarrow|xrightarrow|xleftarrow|alpha|beta|gamma|delta|Delta|epsilon|theta|lambda|mu|nu|pi|rho|sigma|tau|omega|Omega|approx|equiv|neq|leq|geq|le|ge|infty|partial|nabla|sum|prod|int|lim|sin|cos|tan|lg|ln|log|triangle|angle|perp|parallel|degree)(?=\s*[{^_(\d\s\\]|$)/g

/**
 * 修复单个数学公式体内部（不含外层 `$` / `$$` 定界符）的损坏 LaTeX 命令
 */
export function repairLatexFormulaBody(formula: string): string {
  if (!formula) return formula
  let repaired = formula
  // 1. 还原 JSON 单反斜杠被解析为 ASCII 控制字符的常见 LaTeX 命令
  repaired = repaired
    .replace(/\f(rac|orall|lat)/g, '\\f$1')
    .replace(/\t(extbf|extit|ext|imes|heta|riangle|frac|au|o\b|an\b|op\b)/g, '\\t$1')
    .replace(/\r(ightarrow|ight|ho|m\b)/g, '\\r$1')
    .replace(/\x08(eta|egin|ar|oxed|ig|inom)/g, '\\b$1')
  // 2. 还原 JSON 容错解析吞掉反斜杠后的裸 LaTeX 命令（如 mathrm{Ca^{2+}} -> \mathrm{Ca^{2+}}）
  repaired = repaired.replace(BARE_LATEX_COMMAND_REGEX, '\\$1')
  return repaired
}

/**
 * 修复普通正文片段中因中文/全角标点紧邻 `**` 导致 CommonMark 无法识别加粗的问题
 */
function repairCjkPunctuationBold(text: string): string {
  if (!text.includes('**')) return text
  return text.replace(/(?<!\*)\*\*([^*\n]+?)\*\*(?!\*)/g, (fullMatch, inner: string) => {
    // 排除首尾空白（不符合加粗语义）
    if (!inner || /^\s|\s$/.test(inner)) {
      return fullMatch
    }
    // 仅对首字符或尾字符为标点符号的场景做 <strong> 转换，其余保持标准 markdown-it 行为
    if (CJK_OR_FULLWIDTH_PUNCT_EDGE.test(inner)) {
      return `<strong>${inner}</strong>`
    }
    return fullMatch
  })
}

/**
 * 在非代码块片段中先保护并修复 `$$...$$` / `$...$` 数学公式，再对整段正文做中文标点加粗修复，最后还原公式
 * （确保形如 `**“含 $\mathrm{Ca^{2+}}$ 的溶液”**` 嵌套公式的中文引号加粗也能正确生效，同时绝不误伤公式内 `*`）
 */
function processNonCodeSegment(segment: string): string {
  if (!segment) return segment

  const placeholders: string[] = []
  let masked = ''
  let i = 0
  const len = segment.length

  while (i < len) {
    // 跳过反斜杠转义字符（例如 \$100 不视为公式起点）
    if (segment[i] === '\\' && i + 1 < len) {
      masked += segment.slice(i, i + 2)
      i += 2
      continue
    }

    // 1. 块级公式 $$...$$
    if (segment[i] === '$' && segment[i + 1] === '$') {
      const closeIdx = findClosingDoubleDollar(segment, i + 2)
      if (closeIdx !== -1) {
        const body = segment.slice(i + 2, closeIdx)
        const token = `\uE000QF_MATH_${placeholders.length}\uE001`
        placeholders.push(`$$${repairLatexFormulaBody(body)}$$`)
        masked += token
        i = closeIdx + 2
        continue
      }
    }

    // 2. 行内公式 $...$（不可为空，开头不可紧邻普通空格/换行，但允许被误转义为 \f/\t/\r 的 LaTeX 命令如 $\frac）
    if (
      segment[i] === '$' &&
      segment[i + 1] !== '$' &&
      segment[i + 1] !== undefined &&
      segment[i + 1] !== ' ' &&
      segment[i + 1] !== '\n'
    ) {
      const closeIdx = findClosingSingleDollar(segment, i + 1)
      if (closeIdx !== -1) {
        const body = segment.slice(i + 1, closeIdx)
        const token = `\uE000QF_MATH_${placeholders.length}\uE001`
        placeholders.push(`$${repairLatexFormulaBody(body)}$`)
        masked += token
        i = closeIdx + 1
        continue
      }
    }

    masked += segment[i]
    i += 1
  }

  const boldFixed = repairCjkPunctuationBold(masked)
  if (placeholders.length === 0) {
    return boldFixed
  }
  return boldFixed.replace(/\uE000QF_MATH_(\d+)\uE001/g, (_, idx: string) => placeholders[Number(idx)] ?? '')
}

function findClosingDoubleDollar(text: string, start: number): number {
  let i = start
  while (i < text.length - 1) {
    if (text[i] === '\\') {
      i += 2
      continue
    }
    if (text[i] === '$' && text[i + 1] === '$') {
      return i
    }
    i += 1
  }
  return -1
}

function findClosingSingleDollar(text: string, start: number): number {
  let i = start
  while (i < text.length) {
    const ch = text[i]
    if (ch === '\\') {
      i += 2
      continue
    }
    // 行内公式不跨空行
    if (ch === '\n' && text[i + 1] === '\n') {
      return -1
    }
    if (ch === '$') {
      const prev = text[i - 1]
      const next = text[i + 1]
      // 闭合 $ 前不能为空格或换行，且后不能紧跟数字（避免 $100 和 $200 误判）
      if (prev && prev !== ' ' && prev !== '\n' && (!next || !/\d/.test(next))) {
        return i
      }
      return -1
    }
    i += 1
  }
  return -1
}

/**
 * 预处理待渲染的 Markdown 文本：严格保护围栏代码块与行内代码，对正文与数学公式做安全修复
 */
export function preprocessMarkdownForRender(content: string): string {
  if (!content) return ''

  // 保护围栏代码块（``` 或 ~~~）和行内代码（`...`），绝不触碰其中内容
  const codePattern = /(^|\n)(`{3,}|~{3,})[^\n]*\n[\s\S]*?\n\2[ \t]*(?=\n|$)|(`+)[^`\n]*?\3/g
  let result = ''
  let lastIndex = 0
  let match: RegExpExecArray | null

  while ((match = codePattern.exec(content)) !== null) {
    const matchStart = match.index
    if (matchStart > lastIndex) {
      result += processNonCodeSegment(content.slice(lastIndex, matchStart))
    }
    result += match[0]
    lastIndex = matchStart + match[0].length
  }

  if (lastIndex < content.length) {
    result += processNonCodeSegment(content.slice(lastIndex))
  }

  return result
}
