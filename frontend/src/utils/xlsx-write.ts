/**
 * 极简 XLSX 生成器：只够「纯文本表格回传后端」用（电器清单的新增/修改走
 * 「前端生成 Excel → upload 接口重建清单」这条路）。
 *
 * 为什么手写而不是引库：产物只有一个 sheet 的全文本单元格，引入 xlsx 这类库
 * 不划算。产物是标准 OOXML：五份 XML + 手写 ZIP（STORE 不压缩），
 * Excel / Apache POI / EasyExcel 都能直接读。
 */

const XML_ESCAPE: Record<string, string> = {
  '&': '&amp;',
  '<': '&lt;',
  '>': '&gt;',
  '"': '&quot;',
  "'": '&apos;',
}

/** XML 1.0 不允许 C0 控制字符（\t \n \r 除外）；逐字符过滤，避免用正则字面量写控制字符 */
function stripControlChars(value: string): string {
  let out = ''
  for (const ch of value) {
    const code = ch.codePointAt(0) ?? 0
    if (code < 0x20 && code !== 0x09 && code !== 0x0a && code !== 0x0d) continue
    out += ch
  }
  return out
}

function escapeXml(value: string): string {
  return stripControlChars(value).replace(/[&<>"']/g, (ch) => XML_ESCAPE[ch] ?? ch)
}

/** 单元格取值：任意值转字符串并剔除非法字符 */
export function toCellText(value: unknown): string {
  return stripControlChars(String(value ?? ''))
}

/** Excel 工作表名限制：非空、≤31 字符、不含 []:*?/\；合法返回 null，否则返回给用户看的原因 */
export function invalidSheetNameReason(name: string): string | null {
  const trimmed = (name ?? '').trim()
  if (!trimmed) return '清单名称为空，无法生成 Excel'
  if (trimmed.length > 31) return '清单名称超过 31 个字符，请先重命名清单再保存'
  if (/[[\]:*?/\\]/.test(trimmed)) {
    return '清单名称含 Excel 不允许的字符（[ ] : * ? / \\），请先重命名清单再保存'
  }
  return null
}

/** 0 → A、25 → Z、26 → AA */
export function columnRef(index: number): string {
  let n = index + 1
  let ref = ''
  while (n > 0) {
    const rem = (n - 1) % 26
    ref = String.fromCharCode(65 + rem) + ref
    n = Math.floor((n - 1) / 26)
  }
  return ref
}

/* ------------------------------ ZIP（STORE） ------------------------------ */

const CRC_TABLE = (() => {
  const table = new Uint32Array(256)
  for (let i = 0; i < 256; i += 1) {
    let c = i
    for (let k = 0; k < 8; k += 1) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1
    table[i] = c >>> 0
  }
  return table
})()

function crc32(bytes: Uint8Array): number {
  let crc = 0xffffffff
  for (let i = 0; i < bytes.length; i += 1) {
    crc = CRC_TABLE[(crc ^ bytes[i]!) & 0xff]! ^ (crc >>> 8)
  }
  return (crc ^ 0xffffffff) >>> 0
}

interface ZipEntry {
  name: string
  data: Uint8Array
}

/** 时间戳固定为 1980-01-01，保证同样的输入产出同样的字节 */
const DOS_TIME = 0
const DOS_DATE = 0x0021

function zipStore(entries: ZipEntry[]): Uint8Array<ArrayBuffer> {
  const encoder = new TextEncoder()
  const parts: Uint8Array[] = []
  const centralParts: Uint8Array[] = []
  let offset = 0

  for (const entry of entries) {
    const nameBytes = encoder.encode(entry.name)
    const crc = crc32(entry.data)
    const size = entry.data.length

    const local = new Uint8Array(30 + nameBytes.length)
    const lv = new DataView(local.buffer)
    lv.setUint32(0, 0x04034b50, true)
    lv.setUint16(4, 20, true)
    lv.setUint16(6, 0, true)
    lv.setUint16(8, 0, true)
    lv.setUint16(10, DOS_TIME, true)
    lv.setUint16(12, DOS_DATE, true)
    lv.setUint32(14, crc, true)
    lv.setUint32(18, size, true)
    lv.setUint32(22, size, true)
    lv.setUint16(26, nameBytes.length, true)
    lv.setUint16(28, 0, true)
    local.set(nameBytes, 30)
    parts.push(local, entry.data)

    const central = new Uint8Array(46 + nameBytes.length)
    const cv = new DataView(central.buffer)
    cv.setUint32(0, 0x02014b50, true)
    cv.setUint16(4, 20, true)
    cv.setUint16(6, 20, true)
    cv.setUint16(8, 0, true)
    cv.setUint16(10, 0, true)
    cv.setUint16(12, DOS_TIME, true)
    cv.setUint16(14, DOS_DATE, true)
    cv.setUint32(16, crc, true)
    cv.setUint32(20, size, true)
    cv.setUint32(24, size, true)
    cv.setUint16(28, nameBytes.length, true)
    cv.setUint16(30, 0, true)
    cv.setUint16(32, 0, true)
    cv.setUint16(34, 0, true)
    cv.setUint16(36, 0, true)
    cv.setUint32(38, 0, true)
    cv.setUint32(42, offset, true)
    central.set(nameBytes, 46)
    centralParts.push(central)

    offset += local.length + size
  }

  const centralSize = centralParts.reduce((sum, part) => sum + part.length, 0)
  const end = new Uint8Array(22)
  const ev = new DataView(end.buffer)
  ev.setUint32(0, 0x06054b50, true)
  ev.setUint16(4, 0, true)
  ev.setUint16(6, 0, true)
  ev.setUint16(8, entries.length, true)
  ev.setUint16(10, entries.length, true)
  ev.setUint32(12, centralSize, true)
  ev.setUint32(16, offset, true)
  ev.setUint16(20, 0, true)

  const all = [...parts, ...centralParts, end]
  const total = all.reduce((sum, part) => sum + part.length, 0)
  const out = new Uint8Array(total)
  let cursor = 0
  for (const part of all) {
    out.set(part, cursor)
    cursor += part.length
  }
  return out
}

/* ------------------------------ OOXML ------------------------------ */

const XML_HEAD = '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
const NS_MAIN = 'http://schemas.openxmlformats.org/spreadsheetml/2006/main'
const NS_REL = 'http://schemas.openxmlformats.org/officeDocument/2006/relationships'
const NS_PKG_REL = 'http://schemas.openxmlformats.org/package/2006/relationships'

/**
 * 最小样式表。POI（以及 EasyExcel）打开工作簿时**必读** `xl/styles.xml`，
 * 缺这个部件会直接抛「文件提前结束」；fills 至少两条（none + gray125）是 Excel 的硬要求。
 */
const STYLES_XML =
  XML_HEAD +
  `<styleSheet xmlns="${NS_MAIN}">` +
  '<fonts count="1"><font><sz val="11"/><name val="Calibri"/></font></fonts>' +
  '<fills count="2"><fill><patternFill patternType="none"/></fill>' +
  '<fill><patternFill patternType="gray125"/></fill></fills>' +
  '<borders count="1"><border/></borders>' +
  '<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>' +
  '<cellXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/></cellXfs>' +
  '</styleSheet>'

/** 共享字符串池：单元格一律走 `t="s"`（EasyExcel 的读取器只认共享字符串与数值，不认 inlineStr） */
interface SharedStrings {
  values: string[]
  indexOf: (text: string) => number
}

function createSharedStrings(): SharedStrings {
  const values: string[] = []
  const index = new Map<string, number>()
  return {
    values,
    indexOf(text: string) {
      const existing = index.get(text)
      if (existing != null) return existing
      const next = values.length
      index.set(text, next)
      values.push(text)
      return next
    },
  }
}

function buildSheetXml(rows: string[][], shared: SharedStrings): string {
  const lines: string[] = [`<worksheet xmlns="${NS_MAIN}"><sheetData>`]
  rows.forEach((row, rowIndex) => {
    const cells = row
      .map((value, colIndex) => {
        const text = toCellText(value)
        if (!text) return ''
        return `<c r="${columnRef(colIndex)}${rowIndex + 1}" t="s"><v>${shared.indexOf(text)}</v></c>`
      })
      .filter(Boolean)
      .join('')
    if (cells) lines.push(`<row r="${rowIndex + 1}">${cells}</row>`)
  })
  lines.push('</sheetData></worksheet>')
  return XML_HEAD + lines.join('')
}

function buildSharedStringsXml(shared: SharedStrings): string {
  const items = shared.values
    .map((text) => `<si><t xml:space="preserve">${escapeXml(text)}</t></si>`)
    .join('')
  return (
    XML_HEAD +
    `<sst xmlns="${NS_MAIN}" count="${shared.values.length}" uniqueCount="${shared.values.length}">` +
    items +
    '</sst>'
  )
}

function buildWorkbookXml(sheetNames: string[]): string {
  const sheets = sheetNames
    .map((name, i) => `<sheet name="${escapeXml(name)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>`)
    .join('')
  return XML_HEAD + `<workbook xmlns="${NS_MAIN}" xmlns:r="${NS_REL}"><sheets>${sheets}</sheets></workbook>`
}

interface XlsxSheetInput {
  name: string
  rows: string[][]
}

/** 生成多 sheet 的 xlsx（共享字符串池全局共用） */
function buildWorkbookBlob(sheets: XlsxSheetInput[]): Blob {
  if (!sheets.length) throw new Error('至少要有一个工作表')
  const shared = createSharedStrings()
  const sheetXmls = sheets.map((sheet) => buildSheetXml(sheet.rows, shared))
  const names = sheets.map((sheet) => sheet.name)
  const styleRelId = `rId${sheets.length + 1}`
  const sharedRelId = `rId${sheets.length + 2}`

  const files: ZipEntry[] = [
    {
      name: '[Content_Types].xml',
      data: new TextEncoder().encode(
        XML_HEAD +
          '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">' +
          '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>' +
          '<Default Extension="xml" ContentType="application/xml"/>' +
          '<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>' +
          sheets
            .map(
              (_sheet, i) =>
                `<Override PartName="/xl/worksheets/sheet${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>`,
            )
            .join('') +
          '<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>' +
          '<Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/>' +
          '</Types>',
      ),
    },
    {
      name: '_rels/.rels',
      data: new TextEncoder().encode(
        XML_HEAD +
          `<Relationships xmlns="${NS_PKG_REL}">` +
          `<Relationship Id="rId1" Type="${NS_REL}/officeDocument" Target="xl/workbook.xml"/>` +
          '</Relationships>',
      ),
    },
    { name: 'xl/workbook.xml', data: new TextEncoder().encode(buildWorkbookXml(names)) },
    {
      name: 'xl/_rels/workbook.xml.rels',
      data: new TextEncoder().encode(
        XML_HEAD +
          `<Relationships xmlns="${NS_PKG_REL}">` +
          sheets
            .map(
              (_sheet, i) =>
                `<Relationship Id="rId${i + 1}" Type="${NS_REL}/worksheet" Target="worksheets/sheet${i + 1}.xml"/>`,
            )
            .join('') +
          `<Relationship Id="${styleRelId}" Type="${NS_REL}/styles" Target="styles.xml"/>` +
          `<Relationship Id="${sharedRelId}" Type="${NS_REL}/sharedStrings" Target="sharedStrings.xml"/>` +
          '</Relationships>',
      ),
    },
    { name: 'xl/styles.xml', data: new TextEncoder().encode(STYLES_XML) },
    { name: 'xl/sharedStrings.xml', data: new TextEncoder().encode(buildSharedStringsXml(shared)) },
    ...sheetXmls.map((xml, i) => ({
      name: `xl/worksheets/sheet${i + 1}.xml`,
      data: new TextEncoder().encode(xml),
    })),
  ]
  return new Blob([zipStore(files)], {
    type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
  })
}

/**
 * 生成单 sheet 的 xlsx。空单元格直接不写（表头按列名匹配，缺列不影响）。
 *
 * @param sheetName 工作表名（同时是导入后的清单名称，调用前用 {@link invalidSheetNameReason} 校验）
 * @param rows 全部行（第一行通常是表头），每行按列顺序给值
 */
export function buildXlsxBlob(sheetName: string, rows: string[][]): Blob {
  return buildWorkbookBlob([{ name: sheetName, rows }])
}
