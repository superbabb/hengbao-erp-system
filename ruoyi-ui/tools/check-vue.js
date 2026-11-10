// 离线校验 .vue：模板编译 + 脚本语法 + 未定义成员引用（this.xxx）
// 用法：node tools/check-vue.js <file.vue> [...]
const fs = require('fs')
const path = require('path')
const compiler = require('vue-template-compiler')
const babel = require('@babel/parser')

const files = process.argv.slice(2)
let failed = 0

function main() {
  files.forEach((file) => {
  const abs = path.resolve(file)
  const src = fs.readFileSync(abs, 'utf8')
  const sfc = compiler.parseComponent(src)
  const errors = []

  // 1) 模板编译
  if (sfc.template && sfc.template.content) {
    const res = compiler.compile(sfc.template.content, { outputSourceRange: true })
    res.errors.forEach((e) => {
      errors.push('template: ' + (typeof e === 'string' ? e : e.msg + ' @' + e.start))
    })
    // 模板里用到的标识符
    var templateUsed = collectTemplateIdentifiers(sfc.template.content)
  }

  // 2) 脚本语法
  const script = sfc.script ? sfc.script.content : ''
  let ast = null
  try {
    ast = babel.parse(script, {
      sourceType: 'module',
      plugins: ['objectRestSpread', 'optionalChaining', 'nullishCoalescingOperator', 'dynamicImport']
    })
  } catch (e) {
    errors.push('script: ' + e.message)
  }

  let defined = null
  if (ast) {
    defined = collectDefined(ast)
    // 3) 未定义 this.xxx：仅 --strict 时启用（data 结构扫描有局限，会误报）
    if (process.env.STRICT_THIS === '1') {
      const used = collectThisMembers(ast)
      const missing = [...used].filter((n) => !defined.has(n) && !GLOBALS.has(n))
      if (missing.length) {
        errors.push('可能未定义: ' + missing.sort().join(', '))
      }
    }
  }

  if (errors.length) {
    failed++
    console.log('\nFAIL ' + path.basename(path.dirname(abs)) + '/' + path.basename(abs))
    errors.forEach((e) => console.log('  - ' + e))
  } else {
    console.log('OK   ' + path.basename(path.dirname(abs)) + '/' + path.basename(abs))
  }
  })

  process.exit(failed ? 1 : 0)
}


// ---- helpers ----

const GLOBALS = new Set([
  // Vue / 框架注入
  '$refs', '$message', '$modal', '$router', '$route', '$store', '$nextTick', '$set', '$delete',
  '$emit', '$props', '$attrs', '$slots', '$scopedSlots', '$parent', '$children', '$el', '$options',
  '$forceUpdate', '$watch', '$destroy', '$mount', '$data', '$root', '$listeners',
  // 全局
  'window', 'document', 'console', 'process', 'JSON', 'Math', 'Date', 'Object', 'Array', 'String',
  'Number', 'Boolean', 'Promise', 'Set', 'Map', 'FormData', 'File', 'Blob', 'setTimeout',
  'clearTimeout', 'setInterval', 'clearInterval', 'parseInt', 'parseFloat', 'isNaN', 'isFinite',
  'encodeURIComponent', 'decodeURIComponent', 'Promise', 'Error', 'RegExp', 'undefined', 'null',
  'vm', 'self', 'top', 'parent', 'event', 'require', 'module', 'exports'
])

function collectTemplateIdentifiers(tpl) {
  const re = /(?:\{\{([\s\S]*?)\}\})|(?:\s(?:v-if|v-else-if|v-for|v-show|v-model|@\w+|:\w+|v-bind:\w+)="([^"]*)")/g
  const out = new Set()
  let m
  while ((m = re.exec(tpl))) {
    const expr = m[1] || m[2] || ''
    const ids = expr.match(/[A-Za-z_$][A-Za-z0-9_$]*/g) || []
    ids.forEach((i) => out.add(i))
  }
  return out
}

function collectDefined(ast) {
  const defined = new Set()
  // export default { ... }
  walk(ast, (node) => {
    if (node.type === 'ExportDefaultDeclaration' && node.declaration) {
      const obj = node.declaration
      if (obj.type !== 'ObjectExpression') return
      obj.properties.forEach((p) => {
        if (p.type !== 'ObjectProperty' && p.type !== 'ObjectMethod') return
        const key = p.key && (p.key.name || p.key.value)
        if (key === 'data' || key === 'mixins' || key === 'name' || key === 'dicts' || key === 'components') return
        if (key === 'computed' || key === 'methods' || key === 'props' || key === 'watch') {
          const body = p.value
          if (body && body.type === 'ObjectExpression') {
            body.properties.forEach((q) => {
              const k = q.key && (q.key.name || q.key.value)
              if (k) defined.add(k)
            })
          } else if (p.type === 'ObjectMethod' && p.body) {
            // computed: { foo() {} } 形式
          }
          if (p.type === 'ObjectMethod' && p.body) {
            p.body.body.forEach((st) => {
              if (st.type === 'ReturnStatement' && st.argument && st.argument.type === 'ObjectExpression') {
                st.argument.properties.forEach((q) => {
                  const k = q.key && (q.key.name || q.key.value)
                  if (k) defined.add(k)
                })
              }
            })
          }
        }
        // data / computed 中的返回对象键
        if (key === 'data') {
          const body = p.value
          const scan = (n) => {
            if (!n || typeof n !== 'object') return
            if (n.type === 'ObjectExpression' && n.parent && n.parent.type === 'ReturnStatement') {
              n.properties.forEach((q) => {
                const k = q.key && (q.key.name || q.key.value)
                if (k) defined.add(k)
              })
            }
            Object.keys(n).forEach((k) => {
              if (k === 'parent') return
              scan(n[k])
            })
          }
          scan(body)
        }
        if (p.type === 'ObjectMethod' && key === 'data') {
          const scan = (n) => {
            if (!n || typeof n !== 'object') return
            if (n.type === 'ObjectExpression' && n.parent && n.parent.type === 'ReturnStatement') {
              n.properties.forEach((q) => {
                const k = q.key && (q.key.name || q.key.value)
                if (k) defined.add(k)
              })
            }
            Object.keys(n).forEach((k) => {
              if (k === 'parent') return
              scan(n[k])
            })
          }
          p.body.body.forEach((st) => scan(st))
        }
      })
    }
  })
  return defined
}

function collectThisMembers(ast) {
  const used = new Set()
  walk(ast, (node) => {
    if (node.type === 'MemberExpression' && node.object.type === 'ThisExpression' && node.property) {
      if (node.property.type === 'Identifier') used.add(node.property.name)
    }
  })
  return used
}

function walk(node, fn) {
  if (!node || typeof node !== 'object') return
  if (Array.isArray(node)) {
    node.forEach((n) => walk(n, fn))
    return
  }
  if (node.type) fn(node)
  for (const k of Object.keys(node)) {
    if (k === 'loc' || k === 'start' || k === 'end' || k === 'parent') continue
    walk(node[k], fn)
  }
}

main()
